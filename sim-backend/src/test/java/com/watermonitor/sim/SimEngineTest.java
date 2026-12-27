package com.watermonitor.sim;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SimEngineTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void dryRunScenariosAndAnomalyPresetsGenerateSpecCompliantPayloads() throws Exception {
        SimConfig cfg = new SimConfig();
        cfg.setTransportMode(SimConfig.TransportMode.DRY_RUN);
        SimEngine engine = new SimEngine(cfg);
        engine.loadDefaultStations();

        assertEquals(4, engine.listStations().size());

        PacketLogEntry normal = engine.publishOnce("ST-RV-001");
        assertTrue(normal.delivered());
        assertEquals("water/ST-RV-001/quality", normal.topic());
        assertEquals("DEV-RV-001-01", normal.deviceCode());
        JsonNode root = mapper.readTree(normal.payload());
        assertEquals("ST-RV-001", root.get("stationCode").asText());
        assertEquals("SIM", root.get("source").asText());
        assertEquals("1.0", root.get("version").asText());
        assertTrue(root.get("data").has("ph"));
        assertTrue(root.get("data").has("ammoniaNitrogen"));

        engine.setScenario("ST-RV-001", SimScenario.OUT_OF_RANGE);
        PacketLogEntry e04 = engine.publishOnce("ST-RV-001");
        assertEquals(16.2, mapper.readTree(e04.payload()).get("data").get("ph").asDouble(), 0.001);

        PacketLogEntry broken = engine.publishPreset("E01_BROKEN_JSON", "ST-RV-001");
        assertEquals("PRESET:E01", broken.tag());
        assertThrows(Exception.class, () -> mapper.readTree(broken.payload()));

        PacketLogEntry legacy = engine.publishPreset("W03_LEGACY_DEMO_SOURCE", "ST-LK-002");
        assertEquals("DEMO", mapper.readTree(legacy.payload()).get("source").asText());

        List<PacketLogEntry> logs = engine.listRecentLogs();
        assertEquals(4, logs.size());
        assertEquals(4, engine.getTotalSent());
        assertEquals(0, engine.getTotalFailed());
    }

    @Test
    void setReportIntervalAppliesToAllStationsAndValidatesBounds() {
        SimConfig cfg = new SimConfig();
        cfg.setTransportMode(SimConfig.TransportMode.DRY_RUN);
        SimEngine engine = new SimEngine(cfg);
        engine.loadDefaultStations();

        assertEquals(15, engine.setReportIntervalSeconds(15));
        assertEquals(15, cfg.getDefaultIntervalSeconds());
        assertTrue(engine.listStations().stream().allMatch(s -> s.getReportIntervalSeconds() == 15));

        engine.setReportIntervalSeconds(25);
        engine.loadDefaultStations();
        assertTrue(engine.listStations().stream().allMatch(s -> s.getReportIntervalSeconds() == 25));

        assertThrows(IllegalArgumentException.class, () -> engine.setReportIntervalSeconds(0));
        assertThrows(IllegalArgumentException.class, () -> engine.setReportIntervalSeconds(3601));
        assertEquals(25, cfg.getDefaultIntervalSeconds());
    }

    @Test
    void adminServerStartsAndUpdatesIntervalViaApi() throws Exception {
        SimConfig cfg = new SimConfig();
        cfg.setPort(0);
        cfg.setTransportMode(SimConfig.TransportMode.DRY_RUN);
        SimEngine engine = new SimEngine(cfg);
        engine.loadDefaultStations();

        SimAdminServer server = new SimAdminServer(engine, Path.of("sim-backend/web"));
        server.start();
        try {
            assertTrue(server.getPort() > 0);
            java.net.http.HttpClient client = java.net.http.HttpClient.newHttpClient();
            String base = "http://127.0.0.1:" + server.getPort();

            java.net.http.HttpResponse<String> ok = client.send(
                    java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/sim/interval"))
                            .header("Content-Type", "application/json")
                            .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"reportIntervalSeconds\":25}"))
                            .build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, ok.statusCode());
            assertEquals(25, mapper.readTree(ok.body()).get("reportIntervalSeconds").asInt());
            assertTrue(engine.listStations().stream().allMatch(s -> s.getReportIntervalSeconds() == 25));

            java.net.http.HttpResponse<String> bad = client.send(
                    java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/sim/interval"))
                            .header("Content-Type", "application/json")
                            .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"reportIntervalSeconds\":0}"))
                            .build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(400, bad.statusCode());

            java.net.http.HttpResponse<String> status = client.send(
                    java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/sim/status")).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, status.statusCode());
            assertEquals(25, mapper.readTree(status.body()).get("reportIntervalSeconds").asInt());

            java.net.http.HttpResponse<String> created = client.send(
                    java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/sim/stations"))
                            .header("Content-Type", "application/json")
                            .POST(java.net.http.HttpRequest.BodyPublishers.ofString(
                                    "{\"stationCode\":\"ST-UI-009\",\"stationName\":\"界面多设备站\","
                                            + "\"deviceCodes\":[\"DEV-UI-009-01\",\"DEV-UI-009-02\"],"
                                            + "\"waterBodyHint\":\"湖泊\",\"reportIntervalSeconds\":12,\"scenario\":\"NORMAL\"}"))
                            .build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, created.statusCode());
            JsonNode createdStation = null;
            for (JsonNode n : mapper.readTree(created.body())) {
                if ("ST-UI-009".equals(n.get("stationCode").asText())) {
                    createdStation = n;
                }
            }
            assertNotNull(createdStation);
            assertEquals(2, createdStation.get("deviceCodes").size());
            assertEquals("DEV-UI-009-01", createdStation.get("deviceCodes").get(0).asText());

            java.net.http.HttpResponse<String> dup = client.send(
                    java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/sim/stations"))
                            .header("Content-Type", "application/json")
                            .POST(java.net.http.HttpRequest.BodyPublishers.ofString(
                                    "{\"stationCode\":\"ST-BAD-001\",\"stationName\":\"重复设备\","
                                            + "\"deviceCodes\":[\"DEV-X\",\"DEV-X\"],\"waterBodyHint\":\"河道\","
                                            + "\"reportIntervalSeconds\":10,\"scenario\":\"NORMAL\"}"))
                            .build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(400, dup.statusCode());

            java.net.http.HttpResponse<String> round = client.send(
                    java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/sim/publish-once"))
                            .header("Content-Type", "application/json")
                            .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"stationCode\":\"ST-UI-009\"}"))
                            .build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, round.statusCode());
            assertEquals(2, mapper.readTree(round.body()).size());
        } finally {
            server.stop();
        }
    }

    @Test
    void stationSupportsMultipleDevicesAndEmitsOnePacketPerDevice() throws Exception {
        SimConfig cfg = new SimConfig();
        cfg.setTransportMode(SimConfig.TransportMode.DRY_RUN);
        SimEngine engine = new SimEngine(cfg);
        engine.loadDefaultStations();

        SimStation rv = engine.listStations().stream()
                .filter(s -> "ST-RV-001".equals(s.getStationCode()))
                .findFirst()
                .orElseThrow();
        assertEquals(List.of("DEV-RV-001-01", "DEV-RV-001-02"), rv.getDeviceCodes());

        engine.upsertStation(new SimStation("ST-MULTI-001", "多设备站",
                List.of("DEV-M-001-01", "DEV-M-001-02", "DEV-M-001-03"), "河道", 10, SimScenario.NORMAL));
        List<PacketLogEntry> round = engine.publishStationRound("ST-MULTI-001");
        assertEquals(3, round.size());
        assertEquals(List.of("DEV-M-001-01", "DEV-M-001-02", "DEV-M-001-03"),
                round.stream().map(PacketLogEntry::deviceCode).toList());

        Set<String> times = new HashSet<>();
        for (PacketLogEntry entry : round) {
            JsonNode root = mapper.readTree(entry.payload());
            assertEquals("ST-MULTI-001", root.get("stationCode").asText());
            assertTrue(root.get("deviceCode").asText().startsWith("DEV-M-001-"));
            times.add(root.get("collectTime").asText());
        }
        assertEquals(3, times.size(), "同站多设备同一轮的时间戳应互不相同，避免去重键冲突");

        PacketLogEntry preset = engine.publishPreset("E02_MISSING_FIELD", "ST-MULTI-001", "DEV-M-001-02");
        assertEquals("PRESET:E02", preset.tag());
        assertEquals("DEV-M-001-02", preset.deviceCode());
    }
}

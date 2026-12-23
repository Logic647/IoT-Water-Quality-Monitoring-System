package com.watermonitor.sim;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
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
        } finally {
            server.stop();
        }
    }
}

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
    void adminServerStartsAndServesStatus() throws Exception {
        SimConfig cfg = new SimConfig();
        cfg.setPort(0);
        cfg.setTransportMode(SimConfig.TransportMode.DRY_RUN);
        SimEngine engine = new SimEngine(cfg);
        engine.loadDefaultStations();

        SimAdminServer server = new SimAdminServer(engine, Path.of("sim-backend/web"));
        server.start();
        try {
            assertTrue(server.getPort() > 0);
        } finally {
            server.stop();
        }
    }
}

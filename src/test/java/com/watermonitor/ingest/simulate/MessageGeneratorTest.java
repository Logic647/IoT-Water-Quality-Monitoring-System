package com.watermonitor.ingest.simulate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 仿真报文生成器单测（成员 A），验证各场景生成的 JSON 与《报文格式规范》§3 一致。
 */
class MessageGeneratorTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final LocalDateTime TIME = LocalDateTime.of(2026, 11, 28, 14, 0, 0);

    private MessageGenerator generator;

    @BeforeEach
    void setUp() {
        generator = new MessageGenerator(new Random(42));
    }

    @Test
    void normalScenarioAllValuesInRange() throws Exception {
        JsonNode data = generateData("ST-RV-001", "DEV-1", SimulationScenario.NORMAL);
        assertTrue(data.get("ph").asDouble() >= 6.5 && data.get("ph").asDouble() <= 8.5);
        assertTrue(data.get("dissolvedOxygen").asDouble() >= 5.5);
        assertTrue(data.get("ammoniaNitrogen").asDouble() <= 0.9);
    }

    @Test
    void singleFactorExceedOnlyAmmoniaNitrogenExceeds() throws Exception {
        JsonNode data = generateData("ST-RV-001", "DEV-1", SimulationScenario.SINGLE_FACTOR_EXCEED);
        assertTrue(data.get("ammoniaNitrogen").asDouble() > 1.0);
        assertTrue(data.get("ph").asDouble() <= 8.5);
        assertTrue(data.get("dissolvedOxygen").asDouble() >= 5.5);
    }

    @Test
    void multiFactorExceedExceedsMultipleIndicators() throws Exception {
        JsonNode data = generateData("ST-RV-001", "DEV-1", SimulationScenario.MULTI_FACTOR_EXCEED);
        assertTrue(data.get("ph").asDouble() > 9.0);
        assertTrue(data.get("dissolvedOxygen").asDouble() < 5.0);
        assertTrue(data.get("turbidity").asDouble() > 100.0);
        assertTrue(data.get("ammoniaNitrogen").asDouble() > 1.0);
    }

    @Test
    void outOfRangeProducesIllegalPh() throws Exception {
        JsonNode data = generateData("ST-RV-001", "DEV-1", SimulationScenario.OUT_OF_RANGE);
        assertTrue(data.get("ph").asDouble() > 14.0);
    }

    @Test
    void continuousExceedFollowsNormalExceedExceedExceedNormalPattern() throws Exception {
        double[] ammonia = new double[5];
        for (int i = 0; i < 5; i++) {
            ammonia[i] = generateData("ST-RV-001", "DEV-1",
                    SimulationScenario.CONTINUOUS_EXCEED).get("ammoniaNitrogen").asDouble();
        }
        assertTrue(ammonia[0] <= 0.9, "第 0 条应为正常");
        assertTrue(ammonia[1] > 1.0, "第 1 条应超标");
        assertTrue(ammonia[2] > 1.0, "第 2 条应超标");
        assertTrue(ammonia[3] > 1.0, "第 3 条应超标");
        assertTrue(ammonia[4] <= 0.9, "第 4 条应恢复正常");
    }

    @Test
    void payloadContainsTopLevelContractFields() throws Exception {
        String payload = generator.generate("ST-RV-001", "DEV-RV-001-01",
                SimulationScenario.NORMAL, TIME);
        JsonNode root = MAPPER.readTree(payload);
        assertEquals("1.0", root.get("version").asText());
        assertEquals("ST-RV-001", root.get("stationCode").asText());
        assertEquals("DEV-RV-001-01", root.get("deviceCode").asText());
        assertEquals("SIM", root.get("source").asText());
        assertEquals("2026-11-28 14:00:00", root.get("collectTime").asText());
        assertEquals(5, root.get("data").size());
    }

    private JsonNode generateData(String stationCode, String deviceCode,
                                  SimulationScenario scenario) throws Exception {
        String payload = generator.generate(stationCode, deviceCode, scenario, TIME);
        return MAPPER.readTree(payload).get("data");
    }
}

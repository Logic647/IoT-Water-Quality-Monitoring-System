package com.watermonitor.ingest.parse;

import com.watermonitor.common.model.DataSource;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.common.parse.ParseStatus;
import com.watermonitor.common.parse.StationValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 报文解析器校验规则单测（成员 A），覆盖《报文格式规范》§4 的 E01–E07 / W01 / W02 / D01。
 */
class MessageParserTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-11-28T14:00:00Z"), ZONE);

    private MessageParserImpl parser;

    @BeforeEach
    void setUp() {
        parser = new MessageParserImpl();
        parser.setClock(CLOCK);
    }

    @Test
    void normalMessageIsAccepted() {
        ParseResult result = parser.parse("water/ST-RV-001/quality",
                validPayload("ST-RV-001", "2026-11-28 21:30:00", normalData()));

        assertTrue(result.isAccepted(), () -> "issues=" + result.getIssues());
        assertEquals(ParseStatus.ACCEPTED, result.getStatus());
        assertNotNull(result.getRecord());
        assertEquals("ST-RV-001", result.getRecord().getStationCode());
        assertEquals(7.2, result.getRecord().getPh(), 1e-9);
        assertEquals(6.5, result.getRecord().getDissolvedOxygen(), 1e-9);
        assertEquals(DataSource.SIM, result.getRecord().getSource());
        assertEquals("m1", result.getRecord().getMsgId());
    }

    @Test
    void missingSourceDefaultsToDevice() {
        String payload = "{\"stationCode\":\"ST-RV-001\",\"collectTime\":\"2026-11-28 21:30:00\","
                + "\"data\":{" + normalData() + "}}";
        ParseResult result = parser.parse("water/ST-RV-001/quality", payload);
        assertTrue(result.isAccepted());
        assertEquals(DataSource.DEVICE, result.getRecord().getSource());
    }

    @Test
    void invalidJsonIsE01() {
        ParseResult result = parser.parse("water/ST-RV-001/quality", "{not-json");
        assertEquals(ParseStatus.REJECTED, result.getStatus());
        assertNull(result.getRecord());
        assertTrue(hasIssue(result, "E01"));
    }

    @Test
    void missingDataIsE02() {
        String payload = "{\"stationCode\":\"ST-RV-001\",\"collectTime\":\"2026-11-28 21:30:00\"}";
        ParseResult result = parser.parse("water/ST-RV-001/quality", payload);
        assertEquals(ParseStatus.REJECTED, result.getStatus());
        assertTrue(hasIssue(result, "E02"));
    }

    @Test
    void missingIndicatorIsE02() {
        String data = "\"ph\":7.2,\"dissolvedOxygen\":6.5,\"turbidity\":12.0,\"waterTemperature\":18.0";
        ParseResult result = parser.parse("water/ST-RV-001/quality",
                validPayload("ST-RV-001", "2026-11-28 21:30:00", data));
        assertEquals(ParseStatus.REJECTED, result.getStatus());
        assertTrue(hasIssue(result, "E02"));
    }

    @Test
    void nonNumericValueIsE03() {
        String data = "\"ph\":\"7.2\",\"dissolvedOxygen\":6.5,\"turbidity\":12.0,"
                + "\"ammoniaNitrogen\":0.4,\"waterTemperature\":18.0";
        ParseResult result = parser.parse("water/ST-RV-001/quality",
                validPayload("ST-RV-001", "2026-11-28 21:30:00", data));
        assertEquals(ParseStatus.REJECTED, result.getStatus());
        assertTrue(hasIssue(result, "E03"));
    }

    @Test
    void outOfRangePhIsE04() {
        String data = "\"ph\":16.2,\"dissolvedOxygen\":6.5,\"turbidity\":12.0,"
                + "\"ammoniaNitrogen\":0.4,\"waterTemperature\":18.0";
        ParseResult result = parser.parse("water/ST-RV-001/quality",
                validPayload("ST-RV-001", "2026-11-28 21:30:00", data));
        assertEquals(ParseStatus.REJECTED, result.getStatus());
        assertTrue(hasIssue(result, "E04"));
    }

    @Test
    void topicMismatchIsE05() {
        ParseResult result = parser.parse("water/ST-RV-002/quality",
                validPayload("ST-RV-001", "2026-11-28 21:30:00", normalData()));
        assertEquals(ParseStatus.REJECTED, result.getStatus());
        assertTrue(hasIssue(result, "E05"));
    }

    @Test
    void badTimeFormatIsE06() {
        ParseResult result = parser.parse("water/ST-RV-001/quality",
                validPayload("ST-RV-001", "2026/11/28 21:30:00", normalData()));
        assertEquals(ParseStatus.REJECTED, result.getStatus());
        assertTrue(hasIssue(result, "E06"));
    }

    @Test
    void unknownStationIsE07() {
        parser.setStationValidator(code -> false);
        ParseResult result = parser.parse("water/ST-RV-001/quality",
                validPayload("ST-RV-001", "2026-11-28 21:30:00", normalData()));
        assertEquals(ParseStatus.REJECTED, result.getStatus());
        assertTrue(hasIssue(result, "E07"));
    }

    @Test
    void knownStationPassesE07() {
        parser.setStationValidator(code -> code.equals("ST-RV-001"));
        ParseResult result = parser.parse("water/ST-RV-001/quality",
                validPayload("ST-RV-001", "2026-11-28 21:30:00", normalData()));
        assertTrue(result.isAccepted());
    }

    @Test
    void futureTimeIsW01() {
        ParseResult result = parser.parse("water/ST-RV-001/quality",
                validPayload("ST-RV-001", "2026-11-28 23:00:00", normalData()));
        assertEquals(ParseStatus.ACCEPTED_WITH_WARNING, result.getStatus());
        assertTrue(hasIssue(result, "W01"));
    }

    @Test
    void staleTimeIsW02() {
        ParseResult result = parser.parse("water/ST-RV-001/quality",
                validPayload("ST-RV-001", "2026-11-01 10:00:00", normalData()));
        assertEquals(ParseStatus.ACCEPTED_WITH_WARNING, result.getStatus());
        assertTrue(hasIssue(result, "W02"));
    }

    @Test
    void duplicateIsD01() {
        String topic = "water/ST-RV-001/quality";
        String payload = validPayload("ST-RV-001", "2026-11-28 21:30:00", normalData());
        ParseResult first = parser.parse(topic, payload);
        ParseResult second = parser.parse(topic, payload);

        assertTrue(first.isAccepted());
        assertEquals(ParseStatus.DUPLICATE, second.getStatus());
        assertTrue(hasIssue(second, "D01"));
        assertNotNull(second.getRecord());
    }

    @Test
    void unknownFieldIsW03ButAccepted() {
        String payload = "{\"stationCode\":\"ST-RV-001\",\"collectTime\":\"2026-11-28 21:30:00\","
                + "\"source\":\"SIM\",\"data\":{" + normalData() + "},\"extra\":1}";
        ParseResult result = parser.parse("water/ST-RV-001/quality", payload);
        assertEquals(ParseStatus.ACCEPTED_WITH_WARNING, result.getStatus());
        assertTrue(hasIssue(result, "W03"));
        assertNotNull(result.getRecord());
    }

    private static boolean hasIssue(ParseResult result, String code) {
        return result.getIssues().stream().anyMatch(i -> i.getCode().equals(code));
    }

    private static String validPayload(String stationCode, String collectTime, String data) {
        return "{\"msgId\":\"m1\",\"version\":\"1.0\",\"stationCode\":\"" + stationCode + "\","
                + "\"deviceCode\":\"DEV-1\",\"collectTime\":\"" + collectTime + "\","
                + "\"source\":\"SIM\",\"data\":{" + data + "}}";
    }

    private static String normalData() {
        return "\"ph\":7.2,\"dissolvedOxygen\":6.5,\"turbidity\":12.0,"
                + "\"ammoniaNitrogen\":0.4,\"waterTemperature\":18.0";
    }
}

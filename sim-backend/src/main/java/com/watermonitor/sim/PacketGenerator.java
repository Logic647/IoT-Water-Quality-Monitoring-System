package com.watermonitor.sim;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 严格按《报文格式规范 v1.0》（docs/报文格式规范.md）生成标准水质遥测报文及 E01–E07 / D01 / W01–W03 测试报文。
 */
public final class PacketGenerator {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ObjectMapper mapper = new ObjectMapper();
    private final Map<String, LocalDateTime> lastTimestampByStation = new ConcurrentHashMap<>();

    public record GeneratedPacket(String topic, String payload, String tag) {
    }

    public GeneratedPacket generateForScenario(SimStation station, SimScenario scenario, int step) {
        return generateForScenario(station, station.getDeviceCode(), scenario, step);
    }

    /**
     * 为指定设备生成一条场景报文；collectTime 仍按站点维度单调递增，
     * 保证同站多设备在同一轮发数中不会因 (stationCode, collectTime) 去重键冲突被业务端丢弃。
     */
    public GeneratedPacket generateForScenario(SimStation station, String deviceCode, SimScenario scenario, int step) {
        LocalDateTime ts = nextMonotonicTimestamp(station.getStationCode());
        Map<String, Object> data = buildData(station.getStationCode(), scenario, step);
        String resolvedDevice = (deviceCode == null || deviceCode.isBlank()) ? station.getDeviceCode() : deviceCode.trim();
        String payload = buildStandardJson(
                UUID.randomUUID().toString(),
                station.getStationCode(),
                resolvedDevice,
                TIME_FMT.format(ts),
                "SIM",
                data);
        return new GeneratedPacket("water/" + station.getStationCode() + "/quality", payload, scenario.name());
    }

    public GeneratedPacket generateCustom(String stationCode,
                                          String deviceCode,
                                          String source,
                                          double ph,
                                          double dissolvedOxygen,
                                          double turbidity,
                                          double ammoniaNitrogen,
                                          double waterTemperature) {
        LocalDateTime ts = nextMonotonicTimestamp(stationCode);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ph", round2(ph));
        data.put("dissolvedOxygen", round2(dissolvedOxygen));
        data.put("turbidity", round1(turbidity));
        data.put("ammoniaNitrogen", round3(ammoniaNitrogen));
        data.put("waterTemperature", round1(waterTemperature));
        String safeSource = (source == null || source.isBlank()) ? "SIM" : source.trim().toUpperCase();
        String payload = buildStandardJson(
                UUID.randomUUID().toString(),
                stationCode,
                deviceCode,
                TIME_FMT.format(ts),
                safeSource,
                data);
        return new GeneratedPacket("water/" + stationCode + "/quality", payload, "CUSTOM");
    }

    /**
     * 生成严格对应《报文格式规范 v1.0》E01–E07 / D01 / W01–W03 的异常与兼容测试报文。
     */
    public GeneratedPacket generatePreset(String presetCode, SimStation station) {
        return generatePreset(presetCode, station, station.getDeviceCode());
    }

    /** 指定设备编号生成异常/兼容测试报文（deviceCode 为空时回退站点首台设备）。 */
    public GeneratedPacket generatePreset(String presetCode, SimStation station, String deviceCode) {
        String code = station.getStationCode();
        String dev = (deviceCode == null || deviceCode.isBlank()) ? station.getDeviceCode() : deviceCode.trim();
        LocalDateTime now = nextMonotonicTimestamp(code);
        String topic = "water/" + code + "/quality";

        return switch (presetCode) {
            case "E01_BROKEN_JSON" -> new GeneratedPacket(
                    topic,
                    "{\"stationCode\":\"" + code + "\",\"data\":{\"ph\":7.2",
                    "PRESET:E01");
            case "E02_MISSING_FIELD" -> {
                Map<String, Object> data = normalDataFor(code);
                data.remove("ammoniaNitrogen");
                yield new GeneratedPacket(
                        topic,
                        buildStandardJson(UUID.randomUUID().toString(), code, dev, TIME_FMT.format(now), "SIM", data),
                        "PRESET:E02");
            }
            case "E03_NON_NUMERIC" -> {
                Map<String, Object> data = normalDataFor(code);
                data.put("ph", "7.25");
                yield new GeneratedPacket(
                        topic,
                        buildStandardJson(UUID.randomUUID().toString(), code, dev, TIME_FMT.format(now), "SIM", data),
                        "PRESET:E03");
            }
            case "E04_PH_OUT_OF_RANGE" -> {
                Map<String, Object> data = normalDataFor(code);
                data.put("ph", 16.2);
                yield new GeneratedPacket(
                        topic,
                        buildStandardJson(UUID.randomUUID().toString(), code, dev, TIME_FMT.format(now), "SIM", data),
                        "PRESET:E04");
            }
            case "E05_TOPIC_MISMATCH" -> {
                Map<String, Object> data = normalDataFor(code);
                yield new GeneratedPacket(
                        "water/ST-OTHER-999/quality",
                        buildStandardJson(UUID.randomUUID().toString(), code, dev, TIME_FMT.format(now), "SIM", data),
                        "PRESET:E05");
            }
            case "E06_BAD_TIME" -> {
                Map<String, Object> data = normalDataFor(code);
                yield new GeneratedPacket(
                        topic,
                        buildStandardJson(UUID.randomUUID().toString(), code, dev, "2026/11/28 14:09", "SIM", data),
                        "PRESET:E06");
            }
            case "E07_UNKNOWN_STATION" -> {
                String unknown = "ST-XX-999";
                Map<String, Object> data = normalDataFor(unknown);
                yield new GeneratedPacket(
                        "water/" + unknown + "/quality",
                        buildStandardJson(UUID.randomUUID().toString(), unknown, "DEV-XX-999-01", TIME_FMT.format(now), "SIM", data),
                        "PRESET:E07");
            }
            case "D01_DUPLICATE_KEY" -> {
                LocalDateTime lastTs = lastTimestampByStation.getOrDefault(code, now);
                Map<String, Object> data = normalDataFor(code);
                yield new GeneratedPacket(
                        topic,
                        buildStandardJson(UUID.randomUUID().toString(), code, dev, TIME_FMT.format(lastTs), "SIM", data),
                        "PRESET:D01");
            }
            case "W01_FUTURE_TIME" -> {
                LocalDateTime future = LocalDateTime.now(SHANGHAI).plusMinutes(15).withNano(0);
                Map<String, Object> data = normalDataFor(code);
                yield new GeneratedPacket(
                        topic,
                        buildStandardJson(UUID.randomUUID().toString(), code, dev, TIME_FMT.format(future), "SIM", data),
                        "PRESET:W01");
            }
            case "W03_LEGACY_DEMO_SOURCE" -> {
                Map<String, Object> data = normalDataFor(code);
                Map<String, Object> root = new LinkedHashMap<>();
                root.put("msgId", UUID.randomUUID().toString());
                root.put("version", "1.0");
                root.put("stationCode", code);
                root.put("deviceCode", dev);
                root.put("collectTime", TIME_FMT.format(now));
                root.put("source", "DEMO");
                root.put("battery", 96);
                root.put("data", data);
                yield new GeneratedPacket(topic, toJson(root), "PRESET:W03");
            }
            default -> throw new IllegalArgumentException("未知的异常测试预设：" + presetCode);
        };
    }

    private Map<String, Object> buildData(String stationCode, SimScenario scenario, int step) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        return switch (scenario) {
            case NORMAL -> normalDataFor(stationCode);
            case SINGLE_FACTOR_EXCEED -> {
                Map<String, Object> m = normalDataFor(stationCode);
                if (step % 2 == 0) {
                    m.put("ph", round2(9.35 + rng.nextDouble(0.0, 0.45)));
                } else {
                    m.put("ammoniaNitrogen", round3(1.65 + rng.nextDouble(0.0, 0.65)));
                }
                yield m;
            }
            case MULTI_FACTOR_EXCEED -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("ph", round2(9.55 + rng.nextDouble(0.0, 0.45)));
                m.put("dissolvedOxygen", round2(2.10 + rng.nextDouble(-0.4, 0.4)));
                m.put("turbidity", round1(24.0 + rng.nextDouble(0.0, 12.0)));
                m.put("ammoniaNitrogen", round3(2.35 + rng.nextDouble(0.0, 0.85)));
                m.put("waterTemperature", round1(27.5 + rng.nextDouble(-1.0, 1.5)));
                yield m;
            }
            case CONTINUOUS_EXCEED -> {
                if (step % 4 < 3) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("ph", round2(9.45 + rng.nextDouble(0.0, 0.35)));
                    m.put("dissolvedOxygen", round2(2.35 + rng.nextDouble(-0.3, 0.3)));
                    m.put("turbidity", round1(19.5 + rng.nextDouble(0.0, 6.0)));
                    m.put("ammoniaNitrogen", round3(1.95 + rng.nextDouble(0.0, 0.5)));
                    m.put("waterTemperature", round1(24.0 + rng.nextDouble(-1.0, 1.0)));
                    yield m;
                }
                yield normalDataFor(stationCode);
            }
            case OUT_OF_RANGE -> {
                Map<String, Object> m = normalDataFor(stationCode);
                m.put("ph", 16.2);
                yield m;
            }
            case STOP_REPORTING -> normalDataFor(stationCode);
        };
    }

    private Map<String, Object> normalDataFor(String stationCode) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double baseDo = stationCode.contains("-DW-") ? 8.8 : stationCode.contains("-RS-") ? 8.1 : 7.5;
        double baseTurb = stationCode.contains("-DW-") ? 1.8 : stationCode.contains("-LK-") ? 4.6 : 5.2;
        double baseNh3 = stationCode.contains("-DW-") ? 0.14 : stationCode.contains("-RS-") ? 0.22 : 0.36;
        double baseTemp = stationCode.contains("-DW-") ? 17.5 : 20.5;

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ph", round2(7.25 + rng.nextDouble(-0.35, 0.45)));
        m.put("dissolvedOxygen", round2(baseDo + rng.nextDouble(-0.6, 0.6)));
        m.put("turbidity", round1(Math.max(0.5, baseTurb + rng.nextDouble(-1.2, 2.2))));
        m.put("ammoniaNitrogen", round3(Math.max(0.04, baseNh3 + rng.nextDouble(-0.08, 0.16))));
        m.put("waterTemperature", round1(baseTemp + rng.nextDouble(-1.5, 1.8)));
        return m;
    }

    private String buildStandardJson(String msgId,
                                     String stationCode,
                                     String deviceCode,
                                     String collectTime,
                                     String source,
                                     Map<String, Object> data) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("msgId", msgId);
        root.put("version", "1.0");
        root.put("stationCode", stationCode);
        root.put("deviceCode", deviceCode);
        root.put("collectTime", collectTime);
        root.put("source", source);
        root.put("data", data);
        return toJson(root);
    }

    private String toJson(Object obj) {
        try {
            return mapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("序列化模拟报文失败", e);
        }
    }

    private LocalDateTime nextMonotonicTimestamp(String stationCode) {
        LocalDateTime now = LocalDateTime.now(SHANGHAI).withNano(0);
        return lastTimestampByStation.compute(stationCode, (k, prev) -> {
            if (prev != null && !now.isAfter(prev)) {
                return prev.plusSeconds(1);
            }
            return now;
        });
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}

package com.watermonitor.ingest.parse;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.watermonitor.common.model.DataSource;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.parse.ParseIssue;
import com.watermonitor.common.parse.ParseIssueLevel;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.common.parse.StationValidator;
import com.watermonitor.presentation.storage.StorageLayout;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@link MessageParser} 默认实现，严格遵循《报文格式规范》v1.0 §4 与 §8.2。
 *
 * <p>执行顺序：JSON 解析(E01) → 必填字段(E02) → Topic 与报文站号一致(E05) →
 * 数值类型(E03) → 物理量程(E04) → 采集时间(E06) → 站点存在性(E07) →
 * 时钟/未知字段警告(W01/W02/W03) → 幂等去重(D01)。</p>
 *
 * <p>本类<b>不计算水质类别、不判超标、不生成告警</b>，只产出合法且唯一的
 * {@link WaterQualityRecord}。</p>
 */
public final class MessageParserImpl implements MessageParser {

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Set<String> KNOWN_TOP_FIELDS = Set.of(
            "msgId", "version", "stationCode", "deviceCode", "collectTime", "source", "data");
    private static final Set<String> KNOWN_DATA_FIELDS = Set.of(
            Indicator.PH.getJsonField(),
            Indicator.DISSOLVED_OXYGEN.getJsonField(),
            Indicator.TURBIDITY.getJsonField(),
            Indicator.AMMONIA_NITROGEN.getJsonField(),
            Indicator.WATER_TEMPERATURE.getJsonField());

    private final ObjectMapper mapper = new ObjectMapper();
    private final Set<String> dedupKeys = ConcurrentHashMap.newKeySet();

    private volatile StationValidator stationValidator;
    private volatile Clock clock = Clock.system(DEFAULT_ZONE);

    @Override
    public ParseResult parse(String topic, String payload) {
        List<ParseIssue> issues = new ArrayList<>();

        // 1. E01: 空载荷或非法 JSON
        if (payload == null || payload.isBlank()) {
            issues.add(error("E01", "载荷为空", topic, payload));
            return ParseResult.rejected(issues);
        }

        JsonNode root;
        try {
            root = mapper.readTree(payload);
        } catch (JsonProcessingException e) {
            issues.add(error("E01", "载荷不是合法 JSON：" + e.getOriginalMessage(), topic, payload));
            return ParseResult.rejected(issues);
        }
        if (root == null || !root.isObject()) {
            issues.add(error("E01", "JSON 根节点必须是对象", topic, payload));
            return ParseResult.rejected(issues);
        }

        // 检查顶层未知字段 (W03)
        collectUnknownFields(root, KNOWN_TOP_FIELDS, "顶层", topic, payload, issues);

        // 2. E02: 必填顶层字段 stationCode / collectTime / data
        String stationCode = readNonBlankText(root, "stationCode");
        if (stationCode == null) {
            issues.add(error("E02", "缺少必填字段 stationCode", topic, payload));
            return ParseResult.rejected(issues);
        }

        // 3. E05: Topic 第二段与报文 stationCode 必须一致
        String topicStation = extractTopicStation(topic);
        if (topicStation != null && !topicStation.equals(stationCode)) {
            issues.add(error("E05",
                    "Topic 站点编号(" + topicStation + ")与报文体(" + stationCode + ")不一致",
                    topic, payload));
            return ParseResult.rejected(issues);
        }

        JsonNode dataNode = root.get("data");
        if (dataNode == null || !dataNode.isObject()) {
            issues.add(error("E02", "缺少必填对象字段 data", topic, payload));
            return ParseResult.rejected(issues);
        }
        collectUnknownFields(dataNode, KNOWN_DATA_FIELDS, "data", topic, payload, issues);

        // 4. E02 + E03 + E04: 五项指标必填、数值类型、物理量程
        double[] values = new double[Indicator.values().length];
        for (Indicator indicator : Indicator.values()) {
            String field = indicator.getJsonField();
            JsonNode node = dataNode.get(field);
            if (node == null || node.isMissingNode()) {
                issues.add(error("E02", "data 缺少必填指标：" + field, topic, payload));
                return ParseResult.rejected(issues);
            }
            if (!node.isNumber()) {
                issues.add(error("E03", "指标 " + field + " 不是合法数值：" + node.asText(), topic, payload));
                return ParseResult.rejected(issues);
            }
            double val = node.asDouble();
            if (!Double.isFinite(val)) {
                issues.add(error("E03", "指标 " + field + " 为非有限数值", topic, payload));
                return ParseResult.rejected(issues);
            }
            if (!indicator.inPhysicalRange(val)) {
                issues.add(error("E04",
                        String.format(Locale.ROOT, "指标 %s(%.3f) 超出物理量程 [%.1f, %.1f]",
                                indicator.getDisplayName(), val,
                                indicator.getPhysicalMin(), indicator.getPhysicalMax()),
                        topic, payload));
                return ParseResult.rejected(issues);
            }
            values[indicator.ordinal()] = val;
        }

        // 5. E06: collectTime 格式解析
        JsonNode timeNode = root.get("collectTime");
        if (timeNode == null || timeNode.isNull() || !timeNode.isTextual() || timeNode.asText().isBlank()) {
            issues.add(error("E02", "缺少必填字段 collectTime", topic, payload));
            return ParseResult.rejected(issues);
        }
        LocalDateTime collectTime;
        try {
            collectTime = LocalDateTime.parse(timeNode.asText().trim(), StorageLayout.DATE_TIME_FORMATTER);
        } catch (DateTimeParseException e) {
            issues.add(error("E06",
                    "collectTime 格式错误（应为 yyyy-MM-dd HH:mm:ss）：" + timeNode.asText(),
                    topic, payload));
            return ParseResult.rejected(issues);
        }

        // 6. E07: 站点存在性校验（若已注入校验器）
        StationValidator validator = this.stationValidator;
        if (validator != null && !validator.exists(stationCode)) {
            issues.add(error("E07", "站点编号未在档案中登记：" + stationCode, topic, payload));
            return ParseResult.rejected(issues);
        }

        // 7. W01 / W02: 时钟超前 (>5 min) 或历史积压 (>7 days)
        LocalDateTime now = LocalDateTime.now(clock);
        if (collectTime.isAfter(now.plusMinutes(5))) {
            issues.add(warn("W01", "collectTime 晚于当前系统时间超过 5 分钟：" + collectTime, topic, payload));
        } else if (collectTime.isBefore(now.minusDays(7))) {
            issues.add(warn("W02", "collectTime 距当前已超过 7 天（补传/积压数据）：" + collectTime, topic, payload));
        }

        // 解析可选字段
        String msgId = readNonBlankText(root, "msgId");
        String deviceCode = readNonBlankText(root, "deviceCode");
        DataSource source = parseSource(root.get("source"), topic, payload, issues);

        WaterQualityRecord record = new WaterQualityRecord(
                stationCode,
                deviceCode,
                collectTime,
                source,
                values[Indicator.PH.ordinal()],
                values[Indicator.DISSOLVED_OXYGEN.ordinal()],
                values[Indicator.TURBIDITY.ordinal()],
                values[Indicator.AMMONIA_NITROGEN.ordinal()],
                values[Indicator.WATER_TEMPERATURE.ordinal()]);
        record.setMsgId(msgId);

        // 8. D01: 去重 (stationCode, collectTime)
        if (!dedupKeys.add(record.dedupKey())) {
            issues.add(info("D01", "重复报文已忽略：" + record.dedupKey(), topic, payload));
            return ParseResult.duplicate(record, issues);
        }

        return ParseResult.accepted(record, issues);
    }

    @Override
    public void setStationValidator(StationValidator validator) {
        this.stationValidator = validator;
    }

    @Override
    public boolean isDuplicate(String stationCode, LocalDateTime collectTime) {
        if (stationCode == null || collectTime == null) {
            return false;
        }
        return dedupKeys.contains(stationCode + "|" + collectTime);
    }

    @Override
    public void clearDedupCache() {
        dedupKeys.clear();
    }

    /** 启动加载历史记录后预热去重集合，防止重启后重复入库同一时刻记录。 */
    public void seedDedupKeys(Collection<WaterQualityRecord> records) {
        if (records == null) {
            return;
        }
        for (WaterQualityRecord record : records) {
            if (record != null && record.getStationCode() != null && record.getCollectTime() != null) {
                dedupKeys.add(record.dedupKey());
            }
        }
    }

    @Override
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.system(DEFAULT_ZONE) : clock;
    }

    private void collectUnknownFields(JsonNode objectNode, Set<String> known, String scope,
                                      String topic, String payload, List<ParseIssue> issues) {
        Iterator<String> fieldNames = objectNode.fieldNames();
        while (fieldNames.hasNext()) {
            String field = fieldNames.next();
            if (!known.contains(field)) {
                issues.add(warn("W03", "忽略未知" + scope + "字段：" + field, topic, payload));
            }
        }
    }

    private DataSource parseSource(JsonNode node, String topic, String payload, List<ParseIssue> issues) {
        if (node == null || node.isNull() || !node.isTextual() || node.asText().isBlank()) {
            return DataSource.DEVICE;
        }
        String raw = node.asText().trim().toUpperCase(Locale.ROOT);
        if ("SIM".equals(raw)) {
            return DataSource.SIM;
        }
        if ("DEVICE".equals(raw)) {
            return DataSource.DEVICE;
        }
        if ("DEMO".equals(raw)) {
            issues.add(warn("W03", "兼容旧版演示来源 source=DEMO，已映射为 SIM", topic, payload));
            return DataSource.SIM;
        }
        issues.add(warn("W03", "未知数据来源 source=" + raw + "，按 DEVICE 处理", topic, payload));
        return DataSource.DEVICE;
    }

    private static String extractTopicStation(String topic) {
        if (topic == null || topic.isBlank()) {
            return null;
        }
        String[] parts = topic.split("/");
        if (parts.length == 3 && "water".equals(parts[0]) && "quality".equals(parts[2]) && !parts[1].isBlank()) {
            return parts[1];
        }
        return null;
    }

    private static String readNonBlankText(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull() || !node.isTextual()) {
            return null;
        }
        String text = node.asText().trim();
        return text.isEmpty() ? null : text;
    }

    private static ParseIssue error(String code, String message, String topic, String payload) {
        return new ParseIssue(code, ParseIssueLevel.ERROR, message, topic, payload);
    }

    private static ParseIssue warn(String code, String message, String topic, String payload) {
        return new ParseIssue(code, ParseIssueLevel.WARN, message, topic, payload);
    }

    private static ParseIssue info(String code, String message, String topic, String payload) {
        return new ParseIssue(code, ParseIssueLevel.INFO, message, topic, payload);
    }
}

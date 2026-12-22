package com.watermonitor.ingest.parse;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.watermonitor.common.model.DataSource;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.parse.ParseIssue;
import com.watermonitor.common.parse.ParseIssueLevel;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.common.parse.StationValidator;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 报文解析器实现（成员 A）。
 *
 * <p>严格按《报文格式规范》§8.2 的顺序执行校验：
 * JSON 解析(E01) → Topic/报文站号一致(E05) → 必填(E02) → 数值/量程(E03/E04)
 * → 时间(E06, W01/W02) → 站点存在性(E07) → 去重(D01)。</p>
 *
 * <p>解析器<b>不计算类别、不判超标、不生成告警</b>，只保证交给业务层的记录合法且唯一。</p>
 *
 * @since 1.0
 */
public class MessageParserImpl implements MessageParser {

    private static final Logger LOGGER = Logger.getLogger(MessageParserImpl.class.getName());

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 时钟异常阈值：报文时间晚于服务器 5 分钟。 */
    private static final Duration FUTURE_TOLERANCE = Duration.ofMinutes(5);
    /** 补传数据阈值：报文时间距现在超过 7 天。 */
    private static final Duration STALE_TOLERANCE = Duration.ofDays(7);

    /** 允许读取非标准数值（NaN/Infinity），以便归入 E03 而不是当成非法 JSON。 */
    private final ObjectMapper mapper;
    private final Set<String> dedupCache = ConcurrentHashMap.newKeySet();

    private volatile StationValidator stationValidator;
    private volatile Clock clock = Clock.systemDefaultZone();

    public MessageParserImpl() {
        JsonFactory factory = JsonFactory.builder()
                .enable(JsonReadFeature.ALLOW_NON_NUMERIC_NUMBERS)
                .build();
        this.mapper = new ObjectMapper(factory);
    }

    @Override
    public ParseResult parse(String topic, String payload) {
        List<ParseIssue> issues = new ArrayList<>();

        // 1) JSON 解析（E01）
        JsonNode root;
        try {
            root = mapper.readTree(payload);
        } catch (Exception ex) {
            issues.add(issue("E01", ParseIssueLevel.ERROR,
                    "载荷非合法 JSON 或为空：" + ex.getMessage(), topic, payload));
            logIssue(issues.get(issues.size() - 1));
            return ParseResult.rejected(issues);
        }
        if (root == null || !root.isObject()) {
            issues.add(issue("E01", ParseIssueLevel.ERROR, "载荷不是 JSON 对象", topic, payload));
            logIssue(issues.get(issues.size() - 1));
            return ParseResult.rejected(issues);
        }

        String topicStationCode = topicStationCodeOf(topic);

        // 2) stationCode 必填（E02）与 Topic 一致（E05）
        String stationCode = stringField(root, "stationCode");
        if (stationCode == null || stationCode.isBlank()) {
            issues.add(issue("E02", ParseIssueLevel.ERROR, "缺少必填字段 stationCode", topic, payload));
        } else if (topicStationCode != null && !topicStationCode.equals(stationCode)) {
            issues.add(issue("E05", ParseIssueLevel.ERROR,
                    "Topic 站号 " + topicStationCode + " 与报文体站号 " + stationCode + " 不一致", topic, payload));
        }

        // 3) data 对象与五项指标（E02 / E03 / E04）
        double[] values = new double[Indicator.values().length];
        boolean dataOk = true;
        JsonNode data = root.get("data");
        if (data == null || !data.isObject()) {
            issues.add(issue("E02", ParseIssueLevel.ERROR, "缺少必填字段 data（指标对象）", topic, payload));
            dataOk = false;
        } else {
            for (Indicator indicator : Indicator.values()) {
                JsonNode node = data.get(indicator.getJsonField());
                if (node == null) {
                    issues.add(issue("E02", ParseIssueLevel.ERROR,
                            "缺少必填指标 " + indicator.getJsonField(), topic, payload));
                    dataOk = false;
                    continue;
                }
                if (!node.isNumber()) {
                    issues.add(issue("E03", ParseIssueLevel.ERROR,
                            "指标 " + indicator.getJsonField() + " 不是数值", topic, payload));
                    dataOk = false;
                    continue;
                }
                double value = node.doubleValue();
                if (Double.isNaN(value) || Double.isInfinite(value)) {
                    issues.add(issue("E03", ParseIssueLevel.ERROR,
                            "指标 " + indicator.getJsonField() + " 为 NaN/Infinity", topic, payload));
                    dataOk = false;
                    continue;
                }
                if (!indicator.inPhysicalRange(value)) {
                    issues.add(issue("E04", ParseIssueLevel.ERROR,
                            "指标 " + indicator.getJsonField() + " 超出物理量程 " + value
                                    + "（[" + indicator.getPhysicalMin() + ", "
                                    + indicator.getPhysicalMax() + "]）", topic, payload));
                    dataOk = false;
                    continue;
                }
                values[indicator.ordinal()] = value;
            }
        }

        // 4) collectTime 必填与格式（E02 / E06 / W01 / W02）
        LocalDateTime collectTime = null;
        String collectTimeText = stringField(root, "collectTime");
        if (collectTimeText == null || collectTimeText.isBlank()) {
            issues.add(issue("E02", ParseIssueLevel.ERROR, "缺少必填字段 collectTime", topic, payload));
        } else {
            try {
                collectTime = LocalDateTime.parse(collectTimeText, TIME_FORMAT);
                LocalDateTime now = LocalDateTime.now(clock);
                if (collectTime.isAfter(now.plus(FUTURE_TOLERANCE))) {
                    issues.add(issue("W01", ParseIssueLevel.WARN,
                            "报文时间 " + collectTimeText + " 晚于服务器 5 分钟以上（时钟异常）", topic, payload));
                } else if (now.minus(STALE_TOLERANCE).isAfter(collectTime)) {
                    issues.add(issue("W02", ParseIssueLevel.WARN,
                            "报文时间 " + collectTimeText + " 距现在超过 7 天（补传/积压数据）", topic, payload));
                }
            } catch (DateTimeParseException ex) {
                issues.add(issue("E06", ParseIssueLevel.ERROR,
                        "collectTime 格式无法解析：" + collectTimeText, topic, payload));
            }
        }

        // 5) 站点存在性（E07）
        if (stationValidator != null && stationCode != null && !stationCode.isBlank()
                && !stationValidator.exists(stationCode)) {
            issues.add(issue("E07", ParseIssueLevel.ERROR,
                    "站点编号在档案中不存在：" + stationCode, topic, payload));
        }

        // 6) 未知字段（W03）：忽略但记警告
        addUnknownFieldWarnings(root, data, topic, payload, issues);

        boolean hasError = issues.stream().anyMatch(i -> i.getLevel() == ParseIssueLevel.ERROR);
        if (hasError) {
            issues.forEach(MessageParserImpl::logIssue);
            return ParseResult.rejected(issues);
        }

        // 组装记录
        String deviceCode = stringField(root, "deviceCode");
        String msgId = stringField(root, "msgId");
        DataSource source = parseSource(stringField(root, "source"));

        WaterQualityRecord record = new WaterQualityRecord(
                stationCode, deviceCode, collectTime, source,
                values[Indicator.PH.ordinal()],
                values[Indicator.DISSOLVED_OXYGEN.ordinal()],
                values[Indicator.TURBIDITY.ordinal()],
                values[Indicator.AMMONIA_NITROGEN.ordinal()],
                values[Indicator.WATER_TEMPERATURE.ordinal()]);
        record.setMsgId(msgId);

        // 7) 去重（D01）
        String key = record.dedupKey();
        if (!dedupCache.add(key)) {
            issues.add(issue("D01", ParseIssueLevel.INFO,
                    "重复报文（stationCode, collectTime）已存在，静默去重", topic, payload));
            issues.forEach(MessageParserImpl::logIssue);
            return ParseResult.duplicate(record, issues);
        }

        issues.forEach(MessageParserImpl::logIssue);
        return ParseResult.accepted(record, issues);
    }

    @Override
    public void setStationValidator(StationValidator validator) {
        this.stationValidator = validator;
    }

    @Override
    public boolean isDuplicate(String stationCode, LocalDateTime collectTime) {
        return dedupCache.contains(stationCode + "|" + collectTime);
    }

    @Override
    public void clearDedupCache() {
        dedupCache.clear();
    }

    @Override
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
    }

    private static String topicStationCodeOf(String topic) {
        if (topic == null) {
            return null;
        }
        String[] segments = topic.split("/");
        return segments.length >= 2 ? segments[1] : null;
    }

    private static String stringField(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        return node.isValueNode() ? node.asText() : null;
    }

    private static DataSource parseSource(String text) {
        if (text == null || text.isBlank()) {
            return DataSource.DEVICE;
        }
        for (DataSource source : DataSource.values()) {
            if (source.getCode().equalsIgnoreCase(text)) {
                return source;
            }
        }
        return DataSource.DEVICE;
    }

    private static void addUnknownFieldWarnings(JsonNode root, JsonNode data, String topic,
                                                String payload, List<ParseIssue> issues) {
        for (var names = root.fieldNames(); names.hasNext(); ) {
            String name = names.next();
            if (!Set.of("msgId", "version", "stationCode", "deviceCode",
                    "collectTime", "source", "data").contains(name)) {
                issues.add(issue("W03", ParseIssueLevel.WARN,
                        "忽略未知顶层字段 " + name, topic, payload));
            }
        }
        if (data != null && data.isObject()) {
            for (var names = data.fieldNames(); names.hasNext(); ) {
                String name = names.next();
                boolean known = false;
                for (Indicator indicator : Indicator.values()) {
                    if (indicator.getJsonField().equals(name)) {
                        known = true;
                        break;
                    }
                }
                if (!known) {
                    issues.add(issue("W03", ParseIssueLevel.WARN,
                            "忽略未知指标字段 " + name, topic, payload));
                }
            }
        }
    }

    private static ParseIssue issue(String code, ParseIssueLevel level, String message,
                                    String topic, String payload) {
        ParseIssue issue = new ParseIssue(code, level, message, topic, payload);
        issue.setOccurredAt(LocalDateTime.now());
        return issue;
    }

    private static void logIssue(ParseIssue issue) {
        Level level = switch (issue.getLevel()) {
            case ERROR -> Level.SEVERE;
            case WARN -> Level.WARNING;
            case INFO -> Level.INFO;
        };
        LOGGER.log(level, "报文解析异常 {0} 主题={1} 载荷={2} 原因={3}",
                new Object[]{issue.getCode(), issue.getTopic(), issue.getRawPayload(), issue.getMessage()});
    }
}

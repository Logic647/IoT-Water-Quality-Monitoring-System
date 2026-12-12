package com.watermonitor.presentation.storage;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;

/**
 * 本地持久化文件布局与格式常量（成员 C 冻结）。
 *
 * <h2>目录结构</h2>
 * <pre>
 * data/
 * ├── stations.json     站点档案
 * ├── devices.json      设备档案
 * ├── records.jsonl     监测记录（JSON Lines，一行一条）
 * ├── standards.json    四类水体标准
 * ├── alerts.json       告警 + 快照 + 升级链
 * └── disposals.json    处置记录
 * </pre>
 *
 * <h2>各文件示例</h2>
 *
 * <p><b>stations.json</b>：JSON 数组，一个元素一个站点。</p>
 * <pre>
 * [
 *   {
 *     "stationCode": "ST-RV-001",
 *     "stationName": "清河一号站",
 *     "location": "清河桥东",
 *     "waterBodyType": "RIVER",
 *     "basin": "海河流域",
 *     "responsiblePerson": "张三"
 *   }
 * ]
 * </pre>
 *
 * <p><b>devices.json</b>：JSON 数组，量程用 lowerBound/upperBound/unit。</p>
 * <pre>
 * [
 *   {
 *     "deviceCode": "DEV-RV-001-01",
 *     "stationCode": "ST-RV-001",
 *     "reportIntervalSeconds": 60,
 *     "ranges": {
 *       "PH": { "lowerBound": 0, "upperBound": 14, "unit": "" },
 *       "DISSOLVED_OXYGEN": { "lowerBound": 0, "upperBound": 20, "unit": "mg/L" }
 *     }
 *   }
 * ]
 * </pre>
 *
 * <p><b>records.jsonl</b>：一行一条 JSON，<b>不要</b>写数组、不要换行缩进。</p>
 * <pre>
 * {"msgId":"2f8c...","stationCode":"ST-RV-001","collectTime":"2026-11-28 14:09:32","source":"SIM","ph":7.24,...}
 * {"msgId":"8b1d...","stationCode":"ST-RV-003","collectTime":"2026-11-28 14:10:00","source":"SIM","ph":9.35,...}
 * </pre>
 *
 * <p><b>standards.json</b>：JSON 数组，classLimits 的键是类别枚举名。</p>
 * <pre>
 * [
 *   {
 *     "waterBodyType": "RIVER",
 *     "standardName": "地表水环境质量标准（河道）",
 *     "evaluationClass": "III",
 *     "classLimits": {
 *       "I":  { "PH": { "lowerBound": 6.5, "upperBound": 8.5 } },
 *       "II": { "PH": { "lowerBound": 6.0, "upperBound": 8.5 } }
 *     }
 *   }
 * ]
 * </pre>
 *
 * <p><b>alerts.json</b>：JSON 数组，元素含 triggerRecord / judgeSnapshot 快照。</p>
 * <pre>
 * [
 *   {
 *     "alertId": "ALT-20261128-0001",
 *     "stationCode": "ST-RV-003",
 *     "triggerTime": "2026-11-28 14:10:00",
 *     "level": "GENERAL",
 *     "status": "PENDING_CONFIRM",
 *     "consecutiveCount": 1,
 *     "parentAlertId": null,
 *     "rootAlertId": "ALT-20261128-0001",
 *     "triggerRecord": { "stationCode": "ST-RV-003", "ph": 9.35, ... },
 *     "judgeSnapshot": { "judgeMethod": "SINGLE_FACTOR", "category": "INFERIOR_V", ... },
 *     "exceedItems": [ { "indicator": "PH", "actualValue": 9.35, ... } ]
 *   }
 * ]
 * </pre>
 *
 * <p><b>disposals.json</b>：JSON 数组，按 alertId 关联告警。</p>
 * <pre>
 * [
 *   {
 *     "disposalId": "DIS-20261128-0001",
 *     "alertId": "ALT-20261128-0001",
 *     "disposalPerson": "李四",
 *     "measures": "上游排查、加密采样",
 *     "conclusion": "确认施工扰动，水质已恢复",
 *     "disposalTime": "2026-11-28 16:30:00"
 *   }
 * ]
 * </pre>
 *
 * <h2>通用约定</h2>
 * <ul>
 *     <li>编码统一 UTF-8（<b>无 BOM</b>），不要写平台默认编码；</li>
 *     <li>时间统一 {@value #DATE_TIME_PATTERN}，东八区；</li>
 *     <li>JSON 数组文件用“临时文件 + 原子替换”写入；</li>
 *     <li>records 只追加，不重写，避免实时接入时整文件复制；</li>
 *     <li>数值不要加引号，布尔值写 true/false，枚举写枚举名（如 RIVER、GENERAL）。</li>
 * </ul>
 *
 * @since 1.0
 */
public final class StorageLayout {

    /** 默认数据目录，相对项目根目录；可用系统属性覆盖。 */
    public static final Path DEFAULT_DATA_DIRECTORY = Path.of("data");

    /** 站点档案文件：JSON 数组。 */
    public static final String STATIONS_FILE = "stations.json";

    /** 设备档案文件：JSON 数组。 */
    public static final String DEVICES_FILE = "devices.json";

    /** 监测记录文件：JSON Lines，一行一条，只追加。 */
    public static final String RECORDS_FILE = "records.jsonl";

    /** 水质标准文件：JSON 数组。 */
    public static final String STANDARDS_FILE = "standards.json";

    /** 告警文件：JSON 数组，含快照与升级链。 */
    public static final String ALERTS_FILE = "alerts.json";

    /** 处置记录文件：JSON 数组。 */
    public static final String DISPOSALS_FILE = "disposals.json";

    /** 全系统统一时间格式，与报文 collectTime 一致。 */
    public static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";

    public static final DateTimeFormatter DATE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern(DATE_TIME_PATTERN);

    public static final Charset CHARSET = StandardCharsets.UTF_8;

    private StorageLayout() {
    }
}

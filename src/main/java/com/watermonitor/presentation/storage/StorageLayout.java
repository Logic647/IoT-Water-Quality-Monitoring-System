package com.watermonitor.presentation.storage;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;

/**
 * 本地持久化文件布局与格式常量（成员 C 冻结）。
 *
 * <p><b>目录与文件：</b></p>
 * <table border="1">
 *     <caption>数据文件</caption>
 *     <tr><th>文件</th><th>格式</th><th>内容</th></tr>
 *     <tr><td>stations.json</td><td>JSON 数组</td><td>站点档案</td></tr>
 *     <tr><td>devices.json</td><td>JSON 数组</td><td>设备档案</td></tr>
 *     <tr><td>records.jsonl</td><td>JSON Lines，一行一条</td><td>监测记录（只追加）</td></tr>
 *     <tr><td>standards.json</td><td>JSON 数组</td><td>水体类型标准配置</td></tr>
 *     <tr><td>alerts.json</td><td>JSON 数组</td><td>告警记录（含快照与升级链）</td></tr>
 *     <tr><td>disposals.json</td><td>JSON 数组</td><td>处置记录</td></tr>
 * </table>
 *
 * <p>编码统一 UTF-8（无 BOM）；时间统一 {@value #DATE_TIME_PATTERN}；
 * 写入采用“临时文件 + 原子替换”，避免断电产生半截文件。</p>
 *
 * @since 1.0
 */
public final class StorageLayout {

    // 默认数据目录：程序运行目录下的 data 文件夹
    public static final Path DEFAULT_DATA_DIRECTORY = Path.of("data");

    public static final String STATIONS_FILE = "stations.json";   // 站点档案文件
    public static final String DEVICES_FILE = "devices.json";     // 设备档案文件
    public static final String RECORDS_FILE = "records.jsonl";    // 监测记录文件（一行一条，只追加）
    public static final String STANDARDS_FILE = "standards.json"; // 标准配置文件
    public static final String ALERTS_FILE = "alerts.json";       // 告警记录文件
    public static final String DISPOSALS_FILE = "disposals.json"; // 处置记录文件

    // 时间格式统一用 "年-月-日 时:分:秒"
    public static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";
    public static final DateTimeFormatter DATE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern(DATE_TIME_PATTERN);
    public static final Charset CHARSET = StandardCharsets.UTF_8; // 编码统一 UTF-8

    /** 私有构造：本类是常量工具类，不允许实例化。 */
    private StorageLayout() {
    }
}

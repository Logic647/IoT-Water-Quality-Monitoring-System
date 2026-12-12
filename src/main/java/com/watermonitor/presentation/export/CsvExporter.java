package com.watermonitor.presentation.export;

import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.RankingItem;
import com.watermonitor.common.model.StationStatistics;
import com.watermonitor.common.model.WaterQualityRecord;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * CSV 导出服务（成员 C，任务书功能 12）。
 *
 * <h2>编码与转义</h2>
 * <ul>
 *     <li>UTF-8 <b>带 BOM</b>（文件开头写 {@code \uFEFF}），否则 Excel 打开中文乱码；</li>
 *     <li>字段含逗号、双引号或换行时，用双引号包住，内部双引号写成两个双引号；</li>
 *     <li>行尾用 {@code \r\n}，兼容 Windows Excel；</li>
 *     <li>写文件前用 {@code Files.createDirectories(file.getParent())} 建目录。</li>
 * </ul>
 *
 * <h2>记录导出列（与报文规范 §8.3 对齐）</h2>
 * <pre>
 * 站点编号, 站点名称, 采集时间, pH, 溶解氧(mg/L), 浊度(NTU),
 * 氨氮(mg/L), 水温(℃), 水质类别, 是否超标, 数据来源, 综合评分
 * </pre>
 * <p>“是否超标”输出“是/否/未判定”；“水质类别”输出“Ⅱ类”等中文；
 * “数据来源”输出“仿真/设备”；综合评分保留 2 位小数，未判定为空。</p>
 *
 * <h2>统计导出列</h2>
 * <pre>
 * 站点编号, 站点名称, 监测次数, 超标次数, 超标率(%),
 * pH均值, pH最大值, 溶解氧均值, 溶解氧最大值, 浊度均值, 浊度最大值,
 * 氨氮均值, 氨氮最大值, 水温均值, 水温最大值
 * </pre>
 * <p>超标率写成百分数（如 {@code 33.33}），不是 0–1 小数。</p>
 *
 * <h2>告警导出列</h2>
 * <pre>
 * 告警ID, 站点编号, 站点名称, 触发时间, 等级, 状态, 连续超标数,
 * 原告警ID, 根告警ID, 确认人, 确认时间, 处置人, 处置措施, 处置结论, 处置时间
 * </pre>
 *
 * <h2>排名导出列</h2>
 * <pre>
 * 名次, 站点编号, 站点名称, 综合评分, 水质类别, 参与评分数, 是否并列
 * </pre>
 *
 * <h2>实现提示</h2>
 * <pre>{@code
 * try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
 *     writer.write('\uFEFF');                    // BOM
 *     writer.write(String.join(",", headers));
 *     writer.write("\r\n");
 *     for (WaterQualityRecord record : records) {
 *         writer.write(toCsvLine(record));
 *         writer.write("\r\n");
 *     }
 * }
 * }</pre>
 *
 * @since 1.0
 */
public interface CsvExporter {

    /**
     * 导出监测记录。
     *
     * @param file    目标 CSV；父目录不存在时自动创建
     * @param records 记录列表；为空时只写表头
     * @throws IOException 磁盘写入失败
     */
    void exportRecords(Path file, List<WaterQualityRecord> records) throws IOException;

    /**
     * 导出站点统计。
     *
     * @param file       目标 CSV
     * @param statistics 统计结果；为空时只写表头
     * @throws IOException 磁盘写入失败
     */
    void exportStatistics(Path file, List<StationStatistics> statistics) throws IOException;

    /**
     * 导出告警与处置信息。
     *
     * @param file   目标 CSV
     * @param alerts 告警列表；为空时只写表头
     * @throws IOException 磁盘写入失败
     */
    void exportAlerts(Path file, List<AlertRecord> alerts) throws IOException;

    /**
     * 导出排名结果。
     *
     * @param file    目标 CSV
     * @param ranking B3 产出的排名；为空时只写表头
     * @throws IOException 磁盘写入失败
     */
    void exportRanking(Path file, List<RankingItem> ranking) throws IOException;
}

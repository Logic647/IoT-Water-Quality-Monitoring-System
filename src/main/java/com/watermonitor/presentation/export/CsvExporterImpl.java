package com.watermonitor.presentation.export;

import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.IndicatorStatistic;
import com.watermonitor.common.model.RankingItem;
import com.watermonitor.common.model.StationStatistics;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.presentation.storage.StorageLayout;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * {@link CsvExporter} 的默认实现。
 *
 * <h2>编码</h2>
 * <p>UTF-8 + BOM（文件开头 {@code \uFEFF}），Excel 双击打开中文不乱码。
 * 行尾 {@code \r\n}，字段按 CSV 规则转义。</p>
 *
 * <h2>列顺序</h2>
 * <p>见 {@link CsvExporter} 接口注释；记录导出与报文规范 §8.3 对齐。</p>
 *
 * <h2>空值</h2>
 * <p>null 一律输出空字符串；未判定记录输出“未判定”，不要输出“否”，
 * 否则会把“还没算”误当成“达标”。</p>
 */
public final class CsvExporterImpl implements CsvExporter {

    private static final String CRLF = "\r\n";

    private final Function<String, String> stationNameResolver;

    public CsvExporterImpl() {
        this(code -> code);
    }

    /**
     * @param stationNameResolver 站点编号 → 名称；记录本身不带站点名称，导出时补
     */
    public CsvExporterImpl(Function<String, String> stationNameResolver) {
        this.stationNameResolver = stationNameResolver == null ? code -> code : stationNameResolver;
    }

    @Override
    public void exportRecords(Path file, List<WaterQualityRecord> records) throws IOException {
        List<String> headers = List.of(
                "站点编号", "站点名称", "采集时间", "pH", "溶解氧(mg/L)", "浊度(NTU)",
                "氨氮(mg/L)", "水温(℃)", "水质类别", "是否超标", "数据来源", "综合评分");

        List<List<String>> rows = new ArrayList<>();
        if (records != null) {
            for (WaterQualityRecord record : records) {
                if (record == null) {
                    continue;
                }
                rows.add(List.of(
                        text(record.getStationCode()),
                        text(resolveStationName(record.getStationCode())),
                        time(record.getCollectTime()),
                        number(record.getPh(), Indicator.PH.getScale()),
                        number(record.getDissolvedOxygen(), Indicator.DISSOLVED_OXYGEN.getScale()),
                        number(record.getTurbidity(), Indicator.TURBIDITY.getScale()),
                        number(record.getAmmoniaNitrogen(), Indicator.AMMONIA_NITROGEN.getScale()),
                        number(record.getWaterTemperature(), Indicator.WATER_TEMPERATURE.getScale()),
                        record.getCategory() == null ? "" : record.getCategory().getDisplayName(),
                        exceededText(record.getExceeded()),
                        record.getSource() == null ? "" : record.getSource().getDisplayName(),
                        record.getScore() == null ? "" : number(record.getScore(), 2)));
            }
        }
        write(file, headers, rows);
    }

    @Override
    public void exportStatistics(Path file, List<StationStatistics> statistics) throws IOException {
        List<String> headers = List.of(
                "站点编号", "站点名称", "监测次数", "超标次数", "超标率(%)",
                "pH均值", "pH最大值",
                "溶解氧均值", "溶解氧最大值",
                "浊度均值", "浊度最大值",
                "氨氮均值", "氨氮最大值",
                "水温均值", "水温最大值");

        List<List<String>> rows = new ArrayList<>();
        if (statistics != null) {
            for (StationStatistics station : statistics) {
                if (station == null) {
                    continue;
                }
                StationStatistics s = station;
                rows.add(List.of(
                        text(s.getStationCode()),
                        text(s.getStationName()),
                        String.valueOf(s.getTotalCount()),
                        String.valueOf(s.getExceedCount()),
                        number(s.getExceedRate() * 100.0, 2),
                        indicator(s, Indicator.PH, true),
                        indicator(s, Indicator.PH, false),
                        indicator(s, Indicator.DISSOLVED_OXYGEN, true),
                        indicator(s, Indicator.DISSOLVED_OXYGEN, false),
                        indicator(s, Indicator.TURBIDITY, true),
                        indicator(s, Indicator.TURBIDITY, false),
                        indicator(s, Indicator.AMMONIA_NITROGEN, true),
                        indicator(s, Indicator.AMMONIA_NITROGEN, false),
                        indicator(s, Indicator.WATER_TEMPERATURE, true),
                        indicator(s, Indicator.WATER_TEMPERATURE, false)));
            }
        }
        write(file, headers, rows);
    }

    @Override
    public void exportAlerts(Path file, List<AlertRecord> alerts) throws IOException {
        List<String> headers = List.of(
                "告警ID", "站点编号", "站点名称", "触发时间", "等级", "状态", "连续超标数",
                "原告警ID", "根告警ID", "确认人", "确认时间",
                "处置人", "处置措施", "处置结论", "处置时间");

        List<List<String>> rows = new ArrayList<>();
        if (alerts != null) {
            for (AlertRecord alert : alerts) {
                if (alert == null) {
                    continue;
                }
                DisposalRecord disposal = alert.getDisposal();
                rows.add(List.of(
                        text(alert.getAlertId()),
                        text(alert.getStationCode()),
                        text(alert.getStationName()),
                        time(alert.getTriggerTime()),
                        alert.getLevel() == null ? "" : alert.getLevel().getDisplayName(),
                        alert.getStatus() == null ? "" : alert.getStatus().getDisplayName(),
                        String.valueOf(alert.getConsecutiveCount()),
                        text(alert.getParentAlertId()),
                        text(alert.getRootAlertId()),
                        text(alert.getConfirmedBy()),
                        time(alert.getConfirmTime()),
                        disposal == null ? "" : text(disposal.getDisposalPerson()),
                        disposal == null ? "" : text(disposal.getMeasures()),
                        disposal == null ? "" : text(disposal.getConclusion()),
                        disposal == null ? "" : time(disposal.getDisposalTime())));
            }
        }
        write(file, headers, rows);
    }

    @Override
    public void exportRanking(Path file, List<RankingItem> ranking) throws IOException {
        List<String> headers = List.of(
                "名次", "站点编号", "站点名称", "综合评分", "水质类别", "参与评分数", "是否并列");

        List<List<String>> rows = new ArrayList<>();
        if (ranking != null) {
            for (RankingItem item : ranking) {
                if (item == null) {
                    continue;
                }
                rows.add(List.of(
                        String.valueOf(item.getRank()),
                        text(item.getStationCode()),
                        text(item.getStationName()),
                        item.getScore() == null ? "" : number(item.getScore(), 2),
                        item.getCategory() == null ? "" : item.getCategory().getDisplayName(),
                        String.valueOf(item.getSampleCount()),
                        item.isTied() ? "是" : "否"));
            }
        }
        write(file, headers, rows);
    }

    // ---------------------------------------------------------------------
    // 内部方法
    // ---------------------------------------------------------------------

    private void write(Path file, List<String> headers, List<List<String>> rows)
            throws IOException {
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            writer.write("\uFEFF");                 // Excel 识别 UTF-8 的 BOM
            writer.write(join(headers));
            writer.write(CRLF);
            for (List<String> row : rows) {
                writer.write(join(row));
                writer.write(CRLF);
            }
        }
    }

    private String join(List<String> values) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                builder.append(',');
            }
            builder.append(escape(values.get(i)));
        }
        return builder.toString();
    }

    private String escape(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuote = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuote) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }

    private String text(String value) {
        return value == null ? "" : value;
    }

    private String time(LocalDateTime value) {
        return value == null ? "" : StorageLayout.DATE_TIME_FORMATTER.format(value);
    }

    private String number(double value, int scale) {
        return String.format(Locale.ROOT, "%." + scale + "f", value);
    }

    private String indicator(StationStatistics station, Indicator indicator, boolean average) {
        IndicatorStatistic statistic = station.getIndicatorStatistics().get(indicator);
        if (statistic == null) {
            return "";
        }
        return number(average ? statistic.getAverage() : statistic.getMax(),
                indicator.getScale());
    }

    private String exceededText(Boolean exceeded) {
        if (exceeded == null) {
            return "未判定";
        }
        return exceeded ? "是" : "否";
    }

    private String resolveStationName(String stationCode) {
        if (stationCode == null) {
            return "";
        }
        String name = stationNameResolver.apply(stationCode);
        return name == null || name.isBlank() ? stationCode : name;
    }
}

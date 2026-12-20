package com.watermonitor.presentation.ui;

import com.watermonitor.alert.rank.RankingService;
import com.watermonitor.alert.rank.ScoreRankingComparator;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.IndicatorStatistic;
import com.watermonitor.common.model.RankingItem;
import com.watermonitor.common.model.StationStatistics;
import com.watermonitor.common.query.StatisticsQuery;
import com.watermonitor.presentation.statistics.StatisticsService;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 右侧“统计 / 排名”页。
 *
 * <p>上半部分是单站点统计（监测次数、超标次数/率、指标均值），
 * 下半部分是 B3 产出的综合评分排名。两者共用当前查询的站点与时间段。</p>
 */
@SuppressWarnings("serial")
public final class StatisticsPanel extends JPanel {

    private final StatisticsService statisticsService;
    private final RankingService rankingService;

    private final StationStatsModel statsModel = new StationStatsModel();
    private final RankingModel rankingModel = new RankingModel();

    public StatisticsPanel(StatisticsService statisticsService, RankingService rankingService) {
        this.statisticsService = statisticsService;
        this.rankingService = rankingService;

        setLayout(new GridLayout(2, 1, 4, 4));

        JPanel statsPanel = new JPanel(new BorderLayout());
        statsPanel.setBorder(BorderFactory.createTitledBorder("站点统计（各指标均值 / 最大值）"));
        JTable statsTable = new JTable(statsModel);
        statsTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        statsPanel.add(new JScrollPane(statsTable), BorderLayout.CENTER);

        JPanel rankingPanel = new JPanel(new BorderLayout(0, 4));
        rankingPanel.setBorder(BorderFactory.createTitledBorder("综合评分排名"));
        rankingPanel.add(new JScrollPane(new JTable(rankingModel)), BorderLayout.CENTER);
        JLabel ruleLabel = new JLabel("<html><body style='width:360px'>"
                + ScoreRankingComparator.RULE_DESCRIPTION + "</body></html>");
        ruleLabel.setForeground(Color.DARK_GRAY);
        rankingPanel.add(ruleLabel, BorderLayout.SOUTH);

        add(statsPanel);
        add(rankingPanel);
    }

    /** 按当前查询范围刷新统计与排名。 */
    public void refresh(StatisticsQuery query) {
        StatisticsQuery effective = query == null ? new StatisticsQuery() : query;

        List<StationStatistics> statistics = statisticsService.stationStatistics(effective);
        statsModel.setRows(statistics);

        List<RankingItem> ranking = rankingService.rank(
                statisticsService.stationScores(effective));
        rankingModel.setRows(ranking);
    }

    // ---------------------------------------------------------------------

    @SuppressWarnings("serial")
    private static final class StationStatsModel extends AbstractTableModel {

        private static final String[] COLUMNS = {
                "站点编号", "站点名称", "监测次数", "超标次数", "超标率(%)",
                "pH均值", "pH最大",
                "溶解氧均值", "溶解氧最大",
                "浊度均值", "浊度最大",
                "氨氮均值", "氨氮最大",
                "水温均值", "水温最大"
        };

        private List<StationStatistics> rows = new ArrayList<>();

        void setRows(List<StationStatistics> rows) {
            this.rows = rows == null ? new ArrayList<>() : new ArrayList<>(rows);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            StationStatistics row = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> text(row.getStationCode());
                case 1 -> text(row.getStationName());
                case 2 -> row.getTotalCount();
                case 3 -> row.getExceedCount();
                case 4 -> number(row.getExceedRate() * 100.0, 2);
                case 5 -> indicator(row, Indicator.PH, true);
                case 6 -> indicator(row, Indicator.PH, false);
                case 7 -> indicator(row, Indicator.DISSOLVED_OXYGEN, true);
                case 8 -> indicator(row, Indicator.DISSOLVED_OXYGEN, false);
                case 9 -> indicator(row, Indicator.TURBIDITY, true);
                case 10 -> indicator(row, Indicator.TURBIDITY, false);
                case 11 -> indicator(row, Indicator.AMMONIA_NITROGEN, true);
                case 12 -> indicator(row, Indicator.AMMONIA_NITROGEN, false);
                case 13 -> indicator(row, Indicator.WATER_TEMPERATURE, true);
                case 14 -> indicator(row, Indicator.WATER_TEMPERATURE, false);
                default -> "";
            };
        }

        private String indicator(StationStatistics row, Indicator indicator, boolean average) {
            IndicatorStatistic statistic = row.getIndicatorStatistics().get(indicator);
            if (statistic == null) {
                return "";
            }
            return number(average ? statistic.getAverage() : statistic.getMax(),
                    indicator.getScale());
        }

        private String text(String value) {
            return value == null ? "" : value;
        }

        private String number(double value, int scale) {
            return String.format(Locale.ROOT, "%." + scale + "f", value);
        }
    }

    @SuppressWarnings("serial")
    private static final class RankingModel extends AbstractTableModel {

        private static final String[] COLUMNS = {
                "名次", "站点编号", "站点名称", "综合评分", "水质类别", "参与评分数", "并列"
        };

        private List<RankingItem> rows = new ArrayList<>();

        void setRows(List<RankingItem> rows) {
            this.rows = rows == null ? new ArrayList<>() : new ArrayList<>(rows);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            RankingItem row = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> row.getRank();
                case 1 -> text(row.getStationCode());
                case 2 -> text(row.getStationName());
                case 3 -> row.getScore() == null ? "无有效评分"
                        : String.format(Locale.ROOT, "%.2f", row.getScore());
                case 4 -> row.getCategory() == null ? "" : row.getCategory().getDisplayName();
                case 5 -> row.getSampleCount();
                case 6 -> row.isTied() ? "是" : "否";
                default -> "";
            };
        }

        private String text(String value) {
            return value == null ? "" : value;
        }
    }
}

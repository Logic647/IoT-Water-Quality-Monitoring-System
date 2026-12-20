package com.watermonitor.presentation.ui;

import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.WaterQualityRecord;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 单站点指标趋势图（自定义 Java2D，不依赖第三方图表库）。
 *
 * <p>顶部下拉选择指标；曲线按采集时间升序绘制，超标点用红色标出。
 * 数据来自中部当前查询结果，所以左侧选中站点、中部查询后右侧会自动更新。</p>
 */
@SuppressWarnings("serial")
public final class TrendChartPanel extends JPanel {

    private final JComboBox<Indicator> indicatorBox = new JComboBox<>(Indicator.values());
    private final ChartCanvas canvas = new ChartCanvas();
    private List<WaterQualityRecord> records = List.of();

    public TrendChartPanel() {
        setLayout(new BorderLayout());

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        top.add(new JLabel("指标"));
        top.add(indicatorBox);
        indicatorBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value,
                                                                   int index, boolean selected,
                                                                   boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                if (value instanceof Indicator indicator) {
                    setText(indicator.getDisplayName());
                }
                return this;
            }
        });
        indicatorBox.addActionListener(event -> canvas.repaint());

        add(top, BorderLayout.NORTH);
        add(canvas, BorderLayout.CENTER);
    }

    /** 更新趋势数据；通常传当前查询结果。 */
    public void setRecords(List<WaterQualityRecord> records) {
        this.records = records == null ? List.of() : new ArrayList<>(records);
        canvas.repaint();
    }

    public Indicator getSelectedIndicator() {
        Indicator indicator = (Indicator) indicatorBox.getSelectedItem();
        return indicator == null ? Indicator.PH : indicator;
    }

    /** 只负责画图，数据由外层面板管理。 */
    @SuppressWarnings("serial")
    private final class ChartCanvas extends JPanel {

        private static final DateTimeFormatter LABEL_TIME =
                DateTimeFormatter.ofPattern("MM-dd HH:mm");

        private static final Color[] SERIES_COLORS = {
                new Color(30, 90, 200),
                new Color(20, 145, 95),
                new Color(145, 70, 195),
                new Color(215, 130, 25),
                new Color(0, 145, 175)
        };

        ChartCanvas() {
            setBackground(Color.WHITE);
            setPreferredSize(new Dimension(460, 280));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                drawChart(g);
            } finally {
                g.dispose();
            }
        }

        private void drawChart(Graphics2D g) {
            int width = getWidth();
            int height = getHeight();
            Indicator indicator = getSelectedIndicator();

            if (records.isEmpty()) {
                drawCentered(g, "暂无监测数据", width, height);
                return;
            }

            List<WaterQualityRecord> sorted = records.stream()
                    .filter(record -> record.getCollectTime() != null)
                    .sorted(Comparator.comparing(WaterQualityRecord::getCollectTime))
                    .toList();
            if (sorted.isEmpty()) {
                drawCentered(g, "记录缺少采集时间", width, height);
                return;
            }

            int left = 62;
            int right = 20;
            int top = 30;
            int bottom = 46;
            int plotWidth = width - left - right;
            int plotHeight = height - top - bottom;
            if (plotWidth <= 20 || plotHeight <= 20) {
                return;
            }

            double min = Double.MAX_VALUE;
            double max = -Double.MAX_VALUE;
            for (WaterQualityRecord record : sorted) {
                double value = record.valueOf(indicator);
                min = Math.min(min, value);
                max = Math.max(max, value);
            }
            if (Math.abs(max - min) < 1e-9) {
                min -= 1.0;
                max += 1.0;
            }
            double padding = (max - min) * 0.1;
            min -= padding;
            max += padding;

            // 横轴网格 + 纵轴刻度
            g.setFont(getFont().deriveFont(11f));
            for (int i = 0; i <= 4; i++) {
                int y = top + plotHeight * i / 4;
                g.setColor(new Color(230, 230, 230));
                g.drawLine(left, y, left + plotWidth, y);
                g.setColor(Color.DARK_GRAY);
                double value = max - (max - min) * i / 4.0;
                g.drawString(String.format(Locale.ROOT, "%.2f", value), 8, y + 4);
            }
            g.setColor(Color.GRAY);
            g.drawLine(left, top, left, top + plotHeight);
            g.drawLine(left, top + plotHeight, left + plotWidth, top + plotHeight);

            long minTime = sorted.get(0).getCollectTime().toEpochSecond(ZoneOffset.UTC);
            long maxTime = sorted.get(sorted.size() - 1).getCollectTime().toEpochSecond(ZoneOffset.UTC);
            long timeRange = Math.max(1, maxTime - minTime);

            // 按站点分组画折线，避免多站混在一条折线上来回跳
            Map<String, List<WaterQualityRecord>> byStation = new LinkedHashMap<>();
            for (WaterQualityRecord record : sorted) {
                String code = record.getStationCode() == null ? "未知站点" : record.getStationCode();
                byStation.computeIfAbsent(code, key -> new ArrayList<>()).add(record);
            }

            g.setStroke(new BasicStroke(2f));
            int seriesIndex = 0;
            for (Map.Entry<String, List<WaterQualityRecord>> entry : byStation.entrySet()) {
                Color lineColor = SERIES_COLORS[seriesIndex % SERIES_COLORS.length];
                seriesIndex++;
                int previousX = -1;
                int previousY = -1;
                for (WaterQualityRecord record : entry.getValue()) {
                    double value = record.valueOf(indicator);
                    int x = left + (int) Math.round(
                            (record.getCollectTime().toEpochSecond(ZoneOffset.UTC) - minTime)
                                    * (double) plotWidth / timeRange);
                    int y = top + (int) Math.round((max - value) / (max - min) * plotHeight);
                    if (previousX >= 0) {
                        g.setColor(lineColor);
                        g.drawLine(previousX, previousY, x, y);
                    }
                    boolean indicatorExceeded = isIndicatorExceeded(record, indicator);
                    g.setColor(indicatorExceeded ? new Color(200, 40, 40) : lineColor);
                    g.fillOval(x - 3, y - 3, 6, 6);
                    previousX = x;
                    previousY = y;
                }
            }

            // 标题
            g.setColor(Color.DARK_GRAY);
            g.setFont(getFont().deriveFont(java.awt.Font.BOLD, 13f));
            String title = indicator.getDisplayName();
            if (!indicator.getUnit().isBlank()) {
                title += "（" + indicator.getUnit() + "）";
            }
            if (byStation.size() > 1) {
                title += " · 多站点对比";
            }
            g.drawString(title, left, 18);

            // 时间标签
            g.setFont(getFont().deriveFont(11f));
            g.setColor(Color.GRAY);
            g.drawString(LABEL_TIME.format(sorted.get(0).getCollectTime()), left, top + plotHeight + 18);
            String last = LABEL_TIME.format(sorted.get(sorted.size() - 1).getCollectTime());
            int lastWidth = g.getFontMetrics().stringWidth(last);
            g.drawString(last, left + plotWidth - lastWidth, top + plotHeight + 18);

            // 图例
            int lx = left;
            int ly = top + plotHeight + 35;
            g.setColor(new Color(200, 40, 40));
            g.fillOval(lx, ly - 7, 7, 7);
            g.setColor(Color.DARK_GRAY);
            g.drawString("红点=该指标超标", lx + 11, ly);
            lx += 108;
            int idx = 0;
            for (String code : byStation.keySet()) {
                if (lx > left + plotWidth - 70) {
                    break;
                }
                g.setColor(SERIES_COLORS[idx % SERIES_COLORS.length]);
                g.fillRect(lx, ly - 7, 10, 4);
                g.setColor(Color.DARK_GRAY);
                g.drawString(code, lx + 14, ly);
                lx += g.getFontMetrics().stringWidth(code) + 24;
                idx++;
            }
        }

        private boolean isIndicatorExceeded(WaterQualityRecord record, Indicator indicator) {
            if (!record.getExceedItems().isEmpty()) {
                return record.getExceedItems().stream()
                        .anyMatch(item -> item.getIndicator() == indicator);
            }
            return Boolean.TRUE.equals(record.getExceeded());
        }

        private void drawCentered(Graphics2D g, String text, int width, int height) {
            g.setColor(Color.GRAY);
            int textWidth = g.getFontMetrics().stringWidth(text);
            g.drawString(text, (width - textWidth) / 2, height / 2);
        }
    }
}

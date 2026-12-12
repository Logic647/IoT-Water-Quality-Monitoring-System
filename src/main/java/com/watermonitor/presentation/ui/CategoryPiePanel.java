package com.watermonitor.presentation.ui;

import com.watermonitor.common.model.CategoryShare;
import com.watermonitor.common.model.WaterQualityClass;

import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 水质类别占比饼图（自定义 Java2D）。
 *
 * <p>数据来自 {@code StatisticsService.categoryShares}，固定 6 个类别；
 * count=0 的类别不画扇区，但图例仍显示，方便对照。</p>
 */
@SuppressWarnings("serial")
public final class CategoryPiePanel extends JPanel {

    private static final Color[] COLORS = {
            new Color(46, 160, 67),    // Ⅰ类
            new Color(60, 140, 210),   // Ⅱ类
            new Color(230, 170, 40),   // Ⅲ类
            new Color(235, 120, 50),   // Ⅳ类
            new Color(170, 80, 170),   // Ⅴ类
            new Color(200, 50, 50)     // 劣Ⅴ类
    };

    private List<CategoryShare> shares = new ArrayList<>();

    public CategoryPiePanel() {
        setBackground(Color.WHITE);
        setPreferredSize(new Dimension(460, 280));
    }

    public void setShares(List<CategoryShare> shares) {
        this.shares = shares == null ? new ArrayList<>() : new ArrayList<>(shares);
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            draw(g);
        } finally {
            g.dispose();
        }
    }

    private void draw(Graphics2D g) {
        int width = getWidth();
        int height = getHeight();
        int total = shares.stream().mapToInt(CategoryShare::getCount).sum();

        g.setColor(Color.DARK_GRAY);
        g.setFont(getFont().deriveFont(java.awt.Font.BOLD, 13f));
        g.drawString("水质类别占比", 12, 20);

        if (total == 0) {
            g.setColor(Color.GRAY);
            g.setFont(getFont().deriveFont(12f));
            g.drawString("暂无已判定数据", 12, 44);
            return;
        }

        int diameter = Math.min(height - 60, width / 2 + 20);
        int pieX = 18;
        int pieY = 36;
        int pieSize = Math.max(80, diameter);

        double startAngle = 90.0;
        for (int i = 0; i < shares.size(); i++) {
            CategoryShare share = shares.get(i);
            if (share.getCount() <= 0) {
                continue;
            }
            double angle = 360.0 * share.getCount() / total;
            g.setColor(colorOf(share.getCategory(), i));
            g.fillArc(pieX, pieY, pieSize, pieSize,
                    (int) Math.round(startAngle), (int) Math.round(-angle));
            g.setColor(Color.WHITE);
            g.drawArc(pieX, pieY, pieSize, pieSize,
                    (int) Math.round(startAngle), (int) Math.round(-angle));
            startAngle -= angle;
        }

        // 图例
        int legendX = pieX + pieSize + 24;
        int legendY = 42;
        g.setFont(getFont().deriveFont(12f));
        for (int i = 0; i < shares.size(); i++) {
            CategoryShare share = shares.get(i);
            int y = legendY + i * 24;
            g.setColor(colorOf(share.getCategory(), i));
            g.fillRect(legendX, y - 10, 12, 12);
            g.setColor(Color.DARK_GRAY);
            g.drawString(share.getCategory().getDisplayName()
                            + "  " + share.getCount()
                            + " 条  " + percent(share.getRatio()),
                    legendX + 18, y);
        }
    }

    private Color colorOf(WaterQualityClass category, int index) {
        if (category != null && category.ordinal() < COLORS.length) {
            return COLORS[category.ordinal()];
        }
        return COLORS[index % COLORS.length];
    }

    private String percent(double ratio) {
        return String.format(Locale.ROOT, "%.2f%%", ratio * 100.0);
    }
}

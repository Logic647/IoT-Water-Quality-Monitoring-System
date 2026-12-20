package com.watermonitor.presentation.ui;

import com.watermonitor.common.model.WaterQualityClass;
import com.watermonitor.common.query.RecordQuery;
import com.watermonitor.presentation.storage.StorageLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.time.LocalDateTime;
import java.util.function.Consumer;

/**
 * 中部查询条：站点编号 + 时间段 + 水质类别 + 是否超标。
 *
 * <p>所有条件为“与”关系；空文本框表示不限制。时间格式固定
 * {@code yyyy-MM-dd HH:mm:ss}，与报文/文件一致。</p>
 *
 * <p>点击“查询”时组装 {@link RecordQuery} 交给主界面，由
 * {@code RecordQueryService} 执行；无匹配时主界面表格为空并提示。</p>
 */
@SuppressWarnings("serial")
public final class QueryPanel extends JPanel {

    private final JTextField stationField = new JTextField(12);
    private final JTextField fromField = new JTextField(16);
    private final JTextField toField = new JTextField(16);
    private final JComboBox<String> categoryBox = new JComboBox<>();
    private final JComboBox<String> exceededBox = new JComboBox<>(new String[]{"全部", "仅超标", "仅达标"});
    private final JButton queryButton = new JButton("查询");
    private final JButton resetButton = new JButton("重置");

    private Consumer<RecordQuery> onQuery = query -> {
    };

    public QueryPanel() {
        setLayout(new BorderLayout(4, 4));
        setBorder(BorderFactory.createTitledBorder("查询条件"));

        categoryBox.addItem("全部");
        for (WaterQualityClass category : WaterQualityClass.values()) {
            categoryBox.addItem(category.getDisplayName());
        }

        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        row1.add(new JLabel("站点编号"));
        row1.add(stationField);
        row1.add(new JLabel("起"));
        row1.add(fromField);
        row1.add(new JLabel("止"));
        row1.add(toField);

        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        row2.add(new JLabel("水质类别"));
        row2.add(categoryBox);
        row2.add(new JLabel("是否超标"));
        row2.add(exceededBox);
        row2.add(queryButton);
        row2.add(resetButton);

        add(row1, BorderLayout.NORTH);
        add(row2, BorderLayout.CENTER);

        queryButton.addActionListener(event -> submit());
        resetButton.addActionListener(event -> {
            stationField.setText("");
            fromField.setText("");
            toField.setText("");
            categoryBox.setSelectedIndex(0);
            exceededBox.setSelectedIndex(0);
            onQuery.accept(new RecordQuery());
        });
    }

    /** 注册查询回调。 */
    public void setOnQuery(Consumer<RecordQuery> consumer) {
        this.onQuery = consumer == null ? query -> {
        } : consumer;
    }

    /** 左侧选中站点后同步到查询框。 */
    public void setStationCode(String stationCode) {
        stationField.setText(stationCode == null ? "" : stationCode);
    }

    /**
     * 按当前输入组装查询条件。
     *
     * @return 条件对象；时间格式错误时弹提示并返回 {@code null}
     */
    public RecordQuery buildQuery() {
        return buildQuery(true);
    }

    /**
     * 静默组装查询条件（后台推送刷新时使用，避免用户正在输入时间时反复弹出错误提示）。
     *
     * @return 条件对象；时间格式未输完整时返回 {@code null}
     */
    public RecordQuery buildQuerySilently() {
        return buildQuery(false);
    }

    private RecordQuery buildQuery(boolean showDialogOnError) {
        RecordQuery query = new RecordQuery();

        String station = stationField.getText().trim();
        query.setStationCode(station.isEmpty() ? null : station);

        LocalDateTime from = parseTime(fromField.getText(), "起始时间", showDialogOnError);
        if (from == INVALID) {
            return null;
        }
        LocalDateTime to = parseTime(toField.getText(), "结束时间", showDialogOnError);
        if (to == INVALID) {
            return null;
        }
        query.setFrom(from);
        query.setTo(to);

        int categoryIndex = categoryBox.getSelectedIndex();
        query.setCategory(categoryIndex <= 0 ? null : WaterQualityClass.values()[categoryIndex - 1]);

        int exceededIndex = exceededBox.getSelectedIndex();
        query.setExceeded(exceededIndex == 1 ? Boolean.TRUE
                : exceededIndex == 2 ? Boolean.FALSE : null);
        return query;
    }

    private void submit() {
        RecordQuery query = buildQuery(true);
        if (query != null) {
            onQuery.accept(query);
        }
    }

    /** 用哨兵值区分“空输入”和“解析结果”。 */
    private static final LocalDateTime INVALID = LocalDateTime.MIN;

    private LocalDateTime parseTime(String text, String label, boolean showDialogOnError) {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value, StorageLayout.DATE_TIME_FORMATTER);
        } catch (RuntimeException e) {
            if (showDialogOnError) {
                JOptionPane.showMessageDialog(this,
                        label + "格式应为 yyyy-MM-dd HH:mm:ss\n当前输入：" + value,
                        "时间格式错误", JOptionPane.WARNING_MESSAGE);
            }
            return INVALID;
        }
    }
}

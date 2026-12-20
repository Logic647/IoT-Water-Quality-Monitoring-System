package com.watermonitor.presentation.ui;

import com.watermonitor.common.model.DataSource;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.ingest.manual.ManualEntryRequest;
import com.watermonitor.presentation.storage.StorageLayout;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.time.LocalDateTime;

/**
 * 手动录入对话框（任务书功能 3 的测试/演示入口）。
 *
 * <p>提交后由 {@code DataIngestService.submitManual} 走与 MQTT 报文完全相同的
 * 解析、量程校验、去重管道；本对话框只收集输入，不做业务判断。</p>
 */
@SuppressWarnings("serial")
public final class ManualEntryDialog extends JDialog {

    private final JTextField stationField = new JTextField(12);
    private final JTextField deviceField = new JTextField(14);
    private final JTextField timeField = new JTextField(18);
    private final JTextField phField = new JTextField("7.2", 8);
    private final JTextField oxygenField = new JTextField("6.8", 8);
    private final JTextField turbidityField = new JTextField("12.0", 8);
    private final JTextField ammoniaField = new JTextField("0.400", 8);
    private final JTextField temperatureField = new JTextField("18.0", 8);

    private ManualEntryRequest result;

    private ManualEntryDialog(Window owner) {
        super(owner, "手动录入监测数据", ModalityType.APPLICATION_MODAL);
        setLayout(new BorderLayout(6, 6));
        add(buildForm(), BorderLayout.CENTER);
        add(buildButtons(), BorderLayout.SOUTH);
        timeField.setText(StorageLayout.DATE_TIME_FORMATTER.format(LocalDateTime.now()));
        pack();
        setLocationRelativeTo(owner);
        setResizable(false);
    }

    /**
     * 打开模态录入框。
     *
     * @return 录入请求；取消返回 {@code null}
     */
    public static ManualEntryRequest showDialog(Component parent) {
        Window owner = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        ManualEntryDialog dialog = new ManualEntryDialog(owner);
        dialog.setVisible(true);
        return dialog.result;
    }

    private JPanel buildForm() {
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 4, 3, 4);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;

        int row = 0;
        addRow(form, c, row++, "站点编号", stationField);
        addRow(form, c, row++, "设备编号", deviceField);
        addRow(form, c, row++, "采集时间", timeField);
        addRow(form, c, row++, "pH（0–14）", phField);
        addRow(form, c, row++, "溶解氧（0–20 mg/L）", oxygenField);
        addRow(form, c, row++, "浊度（0–1000 NTU）", turbidityField);
        addRow(form, c, row++, "氨氮（0–50 mg/L）", ammoniaField);
        addRow(form, c, row++, "水温（-5–60 ℃）", temperatureField);
        return form;
    }

    private void addRow(JPanel form, GridBagConstraints c, int row,
                        String label, JTextField field) {
        c.gridx = 0;
        c.gridy = row;
        c.weightx = 0;
        form.add(new JLabel(label), c);
        c.gridx = 1;
        c.weightx = 1;
        form.add(field, c);
    }

    private JPanel buildButtons() {
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton ok = new JButton("提交");
        JButton cancel = new JButton("取消");
        ok.addActionListener(event -> onOk());
        cancel.addActionListener(event -> dispose());
        buttons.add(ok);
        buttons.add(cancel);
        return buttons;
    }

    private void onOk() {
        String station = stationField.getText().trim();
        if (station.isEmpty()) {
            JOptionPane.showMessageDialog(this, "站点编号不能为空",
                    "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }

        LocalDateTime collectTime;
        try {
            collectTime = LocalDateTime.parse(timeField.getText().trim(),
                    StorageLayout.DATE_TIME_FORMATTER);
        } catch (RuntimeException e) {
            JOptionPane.showMessageDialog(this,
                    "采集时间格式应为 yyyy-MM-dd HH:mm:ss",
                    "时间格式错误", JOptionPane.WARNING_MESSAGE);
            return;
        }

        try {
            result = new ManualEntryRequest(
                    station,
                    deviceField.getText().trim(),
                    collectTime,
                    parse(phField, Indicator.PH),
                    parse(oxygenField, Indicator.DISSOLVED_OXYGEN),
                    parse(turbidityField, Indicator.TURBIDITY),
                    parse(ammoniaField, Indicator.AMMONIA_NITROGEN),
                    parse(temperatureField, Indicator.WATER_TEMPERATURE));
            result.setSource(DataSource.SIM);
            dispose();
        } catch (IllegalArgumentException e) {
            JOptionPane.showMessageDialog(this, e.getMessage(),
                    "输入错误", JOptionPane.WARNING_MESSAGE);
        }
    }

    /** 只做数值合法性校验；物理量程由 DataIngestService/MessageParser 统一按 E04 拦截并记日志。 */
    private double parse(JTextField field, Indicator indicator) {
        String raw = field.getText().trim();
        double value;
        try {
            value = Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(indicator.getDisplayName() + " 必须是数字：" + raw);
        }
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(indicator.getDisplayName() + " 不能为 NaN 或无穷大");
        }
        return value;
    }
}

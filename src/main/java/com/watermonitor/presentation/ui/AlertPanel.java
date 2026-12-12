package com.watermonitor.presentation.ui;

import com.watermonitor.alert.AlarmEngine;
import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.AlertStatus;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.query.AlertQuery;
import com.watermonitor.presentation.storage.StorageLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * 告警列表与处置面板。
 *
 * <p>支持按状态过滤、确认、处置。状态机由 B3 保证：
 * 待确认 → 已确认 → 已处置；非法流转会抛异常，这里捕获后弹提示。</p>
 */
@SuppressWarnings("serial")
public final class AlertPanel extends JPanel {

    private final AlarmEngine alarmEngine;
    private final AlertTableModel model = new AlertTableModel();
    private final JTable table = new JTable(model);
    private final JComboBox<String> statusBox = new JComboBox<>(
            new String[]{"全部", "待确认", "已确认", "已处置"});
    private final JButton confirmButton = new JButton("确认");
    private final JButton disposeButton = new JButton("处置");

    public AlertPanel(AlarmEngine alarmEngine) {
        this.alarmEngine = alarmEngine;
        setLayout(new BorderLayout(4, 4));
        setBorder(BorderFactory.createTitledBorder("告警与处置"));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        top.add(new JLabel("状态"));
        top.add(statusBox);
        JButton refreshButton = new JButton("刷新");
        refreshButton.addActionListener(event -> refresh());
        top.add(refreshButton);
        top.add(confirmButton);
        top.add(disposeButton);
        add(top, BorderLayout.NORTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(event -> updateButtons());
        add(new JScrollPane(table), BorderLayout.CENTER);

        statusBox.addActionListener(event -> refresh());
        confirmButton.addActionListener(event -> confirmSelected());
        disposeButton.addActionListener(event -> disposeSelected());
        updateButtons();
    }

    /** 按当前状态过滤刷新列表。 */
    public void refresh() {
        AlertQuery query = new AlertQuery();
        int index = statusBox.getSelectedIndex();
        if (index > 0) {
            query.setStatus(AlertStatus.values()[index - 1]);
        }
        model.setRows(alarmEngine.query(query));
        updateButtons();
    }

    private void confirmSelected() {
        AlertRecord alert = selectedAlert();
        if (alert == null) {
            return;
        }
        String operator = JOptionPane.showInputDialog(this, "确认人：", "确认告警",
                JOptionPane.PLAIN_MESSAGE);
        if (operator == null) {
            return;
        }
        if (operator.isBlank()) {
            JOptionPane.showMessageDialog(this, "确认人不能为空",
                    "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            alarmEngine.confirm(alert.getAlertId(), operator.trim());
            refresh();
        } catch (RuntimeException e) {
            JOptionPane.showMessageDialog(this, e.getMessage(),
                    "确认失败", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void disposeSelected() {
        AlertRecord alert = selectedAlert();
        if (alert == null) {
            return;
        }
        DisposalRecord disposal = DisposalDialog.showDialog(this, alert.getAlertId());
        if (disposal == null) {
            return;
        }
        try {
            alarmEngine.dispose(alert.getAlertId(), disposal);
            refresh();
        } catch (RuntimeException e) {
            JOptionPane.showMessageDialog(this, e.getMessage(),
                    "处置失败", JOptionPane.ERROR_MESSAGE);
        }
    }

    private AlertRecord selectedAlert() {
        int row = table.getSelectedRow();
        return row < 0 ? null : model.getAlertAt(row);
    }

    private void updateButtons() {
        AlertRecord alert = selectedAlert();
        boolean pending = alert != null && alert.getStatus() == AlertStatus.PENDING_CONFIRM;
        boolean confirmed = alert != null && alert.getStatus() == AlertStatus.CONFIRMED;
        confirmButton.setEnabled(pending);
        disposeButton.setEnabled(confirmed);
    }

    // ---------------------------------------------------------------------

    @SuppressWarnings("serial")
    private static final class AlertTableModel extends AbstractTableModel {

        private static final String[] COLUMNS = {
                "告警ID", "站点", "触发时间", "等级", "状态", "连续超标", "处置结论"
        };

        private List<AlertRecord> rows = new ArrayList<>();

        void setRows(List<AlertRecord> rows) {
            this.rows = rows == null ? new ArrayList<>() : new ArrayList<>(rows);
            fireTableDataChanged();
        }

        AlertRecord getAlertAt(int row) {
            return row >= 0 && row < rows.size() ? rows.get(row) : null;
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
            AlertRecord alert = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> text(alert.getAlertId());
                case 1 -> text(alert.getStationName());
                case 2 -> alert.getTriggerTime() == null ? ""
                        : StorageLayout.DATE_TIME_FORMATTER.format(alert.getTriggerTime());
                case 3 -> alert.getLevel() == null ? "" : alert.getLevel().getDisplayName();
                case 4 -> alert.getStatus() == null ? "" : alert.getStatus().getDisplayName();
                case 5 -> alert.getConsecutiveCount();
                case 6 -> alert.getDisposal() == null ? "" : text(alert.getDisposal().getConclusion());
                default -> "";
            };
        }

        private String text(String value) {
            return value == null ? "" : value;
        }
    }
}

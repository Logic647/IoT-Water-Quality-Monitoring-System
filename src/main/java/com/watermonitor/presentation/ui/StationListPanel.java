package com.watermonitor.presentation.ui;

import com.watermonitor.common.model.StationOnlineStatus;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.presentation.storage.StorageLayout;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 左侧站点列表：站点名称 + 在线状态。
 *
 * <p>在线状态由 A 的 {@code OnlineMonitor} 提供；本面板只负责展示与选中回调，
 * 不判断离线。离线站点排前面（任务书功能 4）。</p>
 *
 * <p>选中某站点时通过 {@link #setOnStationSelected(Consumer)} 通知主界面，
 * 主界面把站点编号填进查询条件并刷新数据表。</p>
 */
@SuppressWarnings("serial")
public final class StationListPanel extends JPanel {

    private final DefaultListModel<StationRow> model = new DefaultListModel<>();
    private final JList<StationRow> list = new JList<>(model);
    private boolean updating;
    private Consumer<String> onStationSelected = code -> {
    };

    public StationListPanel() {
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createTitledBorder("站点 / 在线状态"));

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new StationCellRenderer());
        list.addListSelectionListener(event -> {
            if (!updating && !event.getValueIsAdjusting()) {
                StationRow row = list.getSelectedValue();
                if (row != null) {
                    onStationSelected.accept(row.stationCode());
                }
            }
        });
        add(new JScrollPane(list), BorderLayout.CENTER);
    }

    /** 注册选中站点回调。 */
    public void setOnStationSelected(Consumer<String> consumer) {
        this.onStationSelected = consumer == null ? code -> {
        } : consumer;
    }

    /**
     * 刷新站点列表。
     *
     * @param stations 站点档案；为空时退化为“只看在线状态里的站点”
     * @param statuses 在线状态；可为空
     */
    public void setStations(List<WaterStation> stations, List<StationOnlineStatus> statuses) {
        Map<String, StationOnlineStatus> statusByCode = new HashMap<>();
        if (statuses != null) {
            for (StationOnlineStatus status : statuses) {
                if (status != null && status.getStationCode() != null) {
                    statusByCode.put(status.getStationCode(), status);
                }
            }
        }

        List<StationRow> rows = new ArrayList<>();
        if (stations != null) {
            for (WaterStation station : stations) {
                if (station == null || station.getStationCode() == null) {
                    continue;
                }
                StationOnlineStatus status = statusByCode.get(station.getStationCode());
                rows.add(toRow(station.getStationCode(),
                        station.getStationName(), status));
            }
        }
        if (rows.isEmpty() && statuses != null) {
            for (StationOnlineStatus status : statuses) {
                if (status != null && status.getStationCode() != null) {
                    rows.add(toRow(status.getStationCode(),
                            status.getStationName(), status));
                }
            }
        }

        // 离线在前，同状态按最后上报时间升序（契约 §5.5），再按站点编号升序
        rows.sort(Comparator.comparing(StationRow::online)
                .thenComparing(StationRow::lastReportTime,
                        Comparator.nullsFirst(LocalDateTime::compareTo))
                .thenComparing(row -> row.stationCode() == null ? "" : row.stationCode()));

        String selected = getSelectedStationCode();
        updating = true;
        try {
            model.clear();
            rows.forEach(model::addElement);

            if (selected != null) {
                for (int i = 0; i < model.size(); i++) {
                    if (selected.equals(model.get(i).stationCode())) {
                        list.setSelectedIndex(i);
                        break;
                    }
                }
            }
        } finally {
            updating = false;
        }
    }

    /** 当前选中的站点编号；未选中返回 {@code null}。 */
    public String getSelectedStationCode() {
        StationRow row = list.getSelectedValue();
        return row == null ? null : row.stationCode();
    }

    private StationRow toRow(String code, String name, StationOnlineStatus status) {
        boolean online = status != null && status.isOnline();
        LocalDateTime last = status == null ? null : status.getLastReportTime();
        return new StationRow(code, name == null ? code : name, online, last);
    }

    /** 列表行：不可变，刷新时整体替换。 */
    private record StationRow(String stationCode, String name,
                              boolean online, LocalDateTime lastReportTime) {

        @Override
        public String toString() {
            String state = online ? "● 在线" : "○ 离线";
            String last = lastReportTime == null ? "—"
                    : StorageLayout.DATE_TIME_FORMATTER.format(lastReportTime);
            return state + "  " + name + "  [" + stationCode + "]  最后: " + last;
        }
    }

    @SuppressWarnings("serial")
    private static final class StationCellRenderer extends DefaultListCellRenderer {

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value,
                                                      int index, boolean isSelected,
                                                      boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof StationRow row && !isSelected) {
                setForeground(row.online() ? new Color(0, 120, 0) : new Color(190, 30, 30));
            }
            return this;
        }
    }
}

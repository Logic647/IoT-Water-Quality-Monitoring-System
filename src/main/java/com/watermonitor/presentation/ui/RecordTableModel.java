package com.watermonitor.presentation.ui;

import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.presentation.storage.StorageLayout;

import javax.swing.table.AbstractTableModel;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * 中部监测记录表格模型。
 *
 * <p>列顺序与《报文格式规范》§8.3 基本一致，额外加了“综合评分”。
 * 站点名称不在记录里，通过 {@code stationNameResolver} 补。</p>
 */
@SuppressWarnings("serial")
public final class RecordTableModel extends AbstractTableModel {

    private static final String[] COLUMNS = {
            "站点编号", "站点名称", "采集时间", "pH", "溶解氧(mg/L)", "浊度(NTU)",
            "氨氮(mg/L)", "水温(℃)", "水质类别", "是否超标", "数据来源", "综合评分"
    };

    private final Function<String, String> stationNameResolver;
    private List<WaterQualityRecord> records = new ArrayList<>();

    public RecordTableModel(Function<String, String> stationNameResolver) {
        this.stationNameResolver = stationNameResolver == null ? code -> code : stationNameResolver;
    }

    public void setRecords(List<WaterQualityRecord> records) {
        this.records = records == null ? new ArrayList<>() : new ArrayList<>(records);
        fireTableDataChanged();
    }

    public WaterQualityRecord getRecordAt(int row) {
        return row >= 0 && row < records.size() ? records.get(row) : null;
    }

    public List<WaterQualityRecord> getRecords() {
        return List.copyOf(records);
    }

    @Override
    public int getRowCount() {
        return records.size();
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
    public boolean isCellEditable(int rowIndex, int columnIndex) {
        return false;
    }

    @Override
    public Object getValueAt(int rowIndex, int columnIndex) {
        WaterQualityRecord record = records.get(rowIndex);
        return switch (columnIndex) {
            case 0 -> text(record.getStationCode());
            case 1 -> text(stationNameResolver.apply(record.getStationCode()));
            case 2 -> record.getCollectTime() == null ? ""
                    : StorageLayout.DATE_TIME_FORMATTER.format(record.getCollectTime());
            case 3 -> number(record.getPh(), Indicator.PH.getScale());
            case 4 -> number(record.getDissolvedOxygen(), Indicator.DISSOLVED_OXYGEN.getScale());
            case 5 -> number(record.getTurbidity(), Indicator.TURBIDITY.getScale());
            case 6 -> number(record.getAmmoniaNitrogen(), Indicator.AMMONIA_NITROGEN.getScale());
            case 7 -> number(record.getWaterTemperature(), Indicator.WATER_TEMPERATURE.getScale());
            case 8 -> record.getCategory() == null ? "" : record.getCategory().getDisplayName();
            case 9 -> record.getExceeded() == null ? "未判定"
                    : record.getExceeded() ? "是" : "否";
            case 10 -> record.getSource() == null ? "" : record.getSource().getDisplayName();
            case 11 -> record.getScore() == null ? "" : number(record.getScore(), 2);
            default -> "";
        };
    }

    private String text(String value) {
        return value == null ? "" : value;
    }

    private String number(double value, int scale) {
        return String.format(Locale.ROOT, "%." + scale + "f", value);
    }
}

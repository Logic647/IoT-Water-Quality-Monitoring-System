package com.watermonitor.common.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 水质监测记录，是 A→B2→B3→C 之间传递的核心数据结构。
 *
 * <p><b>字段契约（第 1 周冻结）：</b></p>
 * <ul>
 *     <li>前半部分为报文原始实测值，由成员 A 解析后填充；</li>
 *     <li>{@code category / exceeded / exceedItems / score} 为判定结果，由 B2 计算后回填，
 *         不参与报文序列化；持久化时建议单独保存判定快照，避免把结论写回原始数据。</li>
 * </ul>
 *
 * <p>去重键固定为 {@code (stationCode, collectTime)}，见 {@link #dedupKey()}。</p>
 *
 * @since 1.0
 */
public class WaterQualityRecord {

    // ---------- 报文原始字段 ----------

    private String msgId;
    private String stationCode;
    private String deviceCode;
    private LocalDateTime collectTime;
    private DataSource source = DataSource.DEVICE;

    private double ph;
    private double dissolvedOxygen;
    private double turbidity;
    private double ammoniaNitrogen;
    private double waterTemperature;

    // ---------- B2 判定结果（可为空） ----------

    private WaterQualityClass category;
    private Boolean exceeded;
    private List<ExceedItem> exceedItems = new ArrayList<>();
    private Double score;

    public WaterQualityRecord() {
    }

    public WaterQualityRecord(String stationCode, String deviceCode, LocalDateTime collectTime,
                              DataSource source, double ph, double dissolvedOxygen, double turbidity,
                              double ammoniaNitrogen, double waterTemperature) {
        this.stationCode = stationCode;
        this.deviceCode = deviceCode;
        this.collectTime = collectTime;
        this.source = source == null ? DataSource.DEVICE : source;
        this.ph = ph;
        this.dissolvedOxygen = dissolvedOxygen;
        this.turbidity = turbidity;
        this.ammoniaNitrogen = ammoniaNitrogen;
        this.waterTemperature = waterTemperature;
    }

    /**
     * 按指标取实测值，供判定规则统一遍历。
     */
    public double valueOf(Indicator indicator) {
        return switch (indicator) {
            case PH -> ph;
            case DISSOLVED_OXYGEN -> dissolvedOxygen;
            case TURBIDITY -> turbidity;
            case AMMONIA_NITROGEN -> ammoniaNitrogen;
            case WATER_TEMPERATURE -> waterTemperature;
        };
    }

    /** 五项指标值的只读视图，顺序固定为 {@link Indicator} 声明顺序。 */
    public Map<Indicator, Double> toValueMap() {
        Map<Indicator, Double> values = new EnumMap<>(Indicator.class);
        for (Indicator indicator : Indicator.values()) {
            values.put(indicator, valueOf(indicator));
        }
        return values;
    }

    /** 去重键：站点编号 + 采集时间。 */
    public String dedupKey() {
        return stationCode + "|" + collectTime;
    }

    public String getMsgId() {
        return msgId;
    }

    public void setMsgId(String msgId) {
        this.msgId = msgId;
    }

    public String getStationCode() {
        return stationCode;
    }

    public void setStationCode(String stationCode) {
        this.stationCode = stationCode;
    }

    public String getDeviceCode() {
        return deviceCode;
    }

    public void setDeviceCode(String deviceCode) {
        this.deviceCode = deviceCode;
    }

    public LocalDateTime getCollectTime() {
        return collectTime;
    }

    public void setCollectTime(LocalDateTime collectTime) {
        this.collectTime = collectTime;
    }

    public DataSource getSource() {
        return source;
    }

    public void setSource(DataSource source) {
        this.source = source;
    }

    public double getPh() {
        return ph;
    }

    public void setPh(double ph) {
        this.ph = ph;
    }

    public double getDissolvedOxygen() {
        return dissolvedOxygen;
    }

    public void setDissolvedOxygen(double dissolvedOxygen) {
        this.dissolvedOxygen = dissolvedOxygen;
    }

    public double getTurbidity() {
        return turbidity;
    }

    public void setTurbidity(double turbidity) {
        this.turbidity = turbidity;
    }

    public double getAmmoniaNitrogen() {
        return ammoniaNitrogen;
    }

    public void setAmmoniaNitrogen(double ammoniaNitrogen) {
        this.ammoniaNitrogen = ammoniaNitrogen;
    }

    public double getWaterTemperature() {
        return waterTemperature;
    }

    public void setWaterTemperature(double waterTemperature) {
        this.waterTemperature = waterTemperature;
    }

    /** 判定类别；未判定时为 {@code null}。 */
    public WaterQualityClass getCategory() {
        return category;
    }

    public void setCategory(WaterQualityClass category) {
        this.category = category;
    }

    /** 是否超标；未判定时为 {@code null}，不能用 false 代替“未判定”。 */
    public Boolean getExceeded() {
        return exceeded;
    }

    public void setExceeded(Boolean exceeded) {
        this.exceeded = exceeded;
    }

    /** 超标因子列表；未判定或未超标时返回空列表，不会返回 {@code null}。 */
    public List<ExceedItem> getExceedItems() {
        return exceedItems;
    }

    public void setExceedItems(List<ExceedItem> exceedItems) {
        this.exceedItems = exceedItems == null ? new ArrayList<>() : new ArrayList<>(exceedItems);
    }

    /** 综合评分，0–100，越高越好；未判定时为 {@code null}。两种判定方式下都计算，供排名使用。 */
    public Double getScore() {
        return score;
    }

    public void setScore(Double score) {
        this.score = score;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof WaterQualityRecord that)) {
            return false;
        }
        return Objects.equals(stationCode, that.stationCode)
                && Objects.equals(collectTime, that.collectTime);
    }

    @Override
    public int hashCode() {
        return Objects.hash(stationCode, collectTime);
    }

    @Override
    public String toString() {
        return "WaterQualityRecord{" + stationCode + " @ " + collectTime
                + ", category=" + category + ", exceeded=" + exceeded
                + ", score=" + score + '}';
    }
}

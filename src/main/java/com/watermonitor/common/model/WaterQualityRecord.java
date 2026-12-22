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

    private String msgId;            // 报文编号（唯一标识一条消息）
    private String stationCode;      // 站点编号（与 Topic 第二段一致，如 S001）
    private String deviceCode;                    // 设备编号（产生这条数据的采样设备）
    private LocalDateTime collectTime;            // 采集时间（报文里的采集时刻）
    private DataSource source = DataSource.DEVICE; // 数据来源：默认来自设备，手动录入时改为手动

    private double ph;                // pH 值（应在 0~14 之间）
    private double dissolvedOxygen;   // 溶解氧（mg/L，应在 0~20 之间）
    private double turbidity;         // 浊度（NTU，≥0）
    private double ammoniaNitrogen;   // 氨氮浓度（mg/L）
    private double waterTemperature;  // 水温（℃）

    // ---------- B2 判定结果（可为空） ----------

    private WaterQualityClass category;               // 判定出的水质类别（未判定为 null）
    private Boolean exceeded;                         // 是否超标（未判定为 null，不能用 false 代替"未判定"）
    private List<ExceedItem> exceedItems = new ArrayList<>(); // 超标因子明细列表（不超标时为空列表）
    private Double score;                             // 综合评分 0~100，越高越好（未判定为 null）

    /** 无参构造：供 JSON 反序列化 / 框架反射时创建空对象用。 */
    public WaterQualityRecord() {
    }

    /** 全参构造：一次性填充一条完整记录（设备/时间/五项指标）。 */
    public WaterQualityRecord(String stationCode, String deviceCode, LocalDateTime collectTime,
                              DataSource source, double ph, double dissolvedOxygen, double turbidity,
                              double ammoniaNitrogen, double waterTemperature) {
        this.stationCode = stationCode;          // 站点编号
        this.deviceCode = deviceCode;            // 设备编号
        this.collectTime = collectTime;          // 采集时间
        this.source = source == null ? DataSource.DEVICE : source; // 来源为空时默认按设备处理
        this.ph = ph;                            // pH
        this.dissolvedOxygen = dissolvedOxygen;  // 溶解氧
        this.turbidity = turbidity;              // 浊度
        this.ammoniaNitrogen = ammoniaNitrogen;  // 氨氮
        this.waterTemperature = waterTemperature;// 水温
    }

    /**
     * 按指标取实测值，供判定规则统一遍历。
     * 传进哪个指标枚举，就返回对应的那一项数值。
     */
    public double valueOf(Indicator indicator) {
        return switch (indicator) {       // 根据指标枚举分支返回对应字段
            case PH -> ph;                          // pH
            case DISSOLVED_OXYGEN -> dissolvedOxygen; // 溶解氧
            case TURBIDITY -> turbidity;            // 浊度
            case AMMONIA_NITROGEN -> ammoniaNitrogen; // 氨氮
            case WATER_TEMPERATURE -> waterTemperature; // 水温
        };
    }

    /** 五项指标值的只读视图，顺序固定为 {@link Indicator} 声明顺序。 */
    public Map<Indicator, Double> toValueMap() {
        Map<Indicator, Double> values = new EnumMap<>(Indicator.class); // 按枚举类型建 Map
        for (Indicator indicator : Indicator.values()) {  // 遍历所有指标
            values.put(indicator, valueOf(indicator));    // 逐个填入"指标→实测值"
        }
        return values;   // 返回这个映射表
    }

    /** 去重键：站点编号 + 采集时间。用于判断两条记录是否重复。 */
    public String dedupKey() {
        return stationCode + "|" + collectTime;  // 用竖线拼接成唯一字符串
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
    public boolean equals(Object o) {          // 判断两个记录是否"相等"
        if (this == o) {                       // 是同一个对象（地址相同）→ 直接相等
            return true;
        }
        if (!(o instanceof WaterQualityRecord that)) { // 不是本类型 → 不相等
            return false;
        }
        return Objects.equals(stationCode, that.stationCode)   // 站点编号相同
                && Objects.equals(collectTime, that.collectTime); // 且采集时间相同 → 视为同一条
    }

    @Override
    public int hashCode() {                    // 哈希值：与 equals 保持一致，用站点+时间算
        return Objects.hash(stationCode, collectTime);
    }

    @Override
    public String toString() {                 // 打印对象时显示的内容（调试用）
        return "WaterQualityRecord{" + stationCode + " @ " + collectTime
                + ", category=" + category + ", exceeded=" + exceeded
                + ", score=" + score + '}';
    }
}

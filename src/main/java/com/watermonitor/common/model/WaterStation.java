package com.watermonitor.common.model;

import java.util.Objects;

/**
 * 监测站点档案（任务书实体之一）。
 *
 * <p>站点编号全局唯一；水体类型是选择水质标准的唯一依据。</p>
 *
 * @since 1.0
 */
public class WaterStation {

    private String stationCode;              // 站点编号（全局唯一）
    private String stationName;              // 站点名称
    private String location;                 // 站点位置
    private WaterBodyType waterBodyType;     // 水体类型（决定用哪套水质标准）
    private String basin;                    // 所属流域
    private String responsiblePerson;        // 责任人

    /** 无参构造：供反序列化用。 */
    public WaterStation() {
    }

    /** 全参构造：一次性创建一个完整站点档案。 */
    public WaterStation(String stationCode, String stationName, String location,
                        WaterBodyType waterBodyType, String basin, String responsiblePerson) {
        this.stationCode = stationCode;             // 站点编号
        this.stationName = stationName;             // 名称
        this.location = location;                   // 位置
        this.waterBodyType = waterBodyType;         // 水体类型
        this.basin = basin;                         // 流域
        this.responsiblePerson = responsiblePerson; // 责任人
    }

    public String getStationCode() {
        return stationCode;
    }

    public void setStationCode(String stationCode) {
        this.stationCode = stationCode;
    }

    public String getStationName() {
        return stationName;
    }

    public void setStationName(String stationName) {
        this.stationName = stationName;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public WaterBodyType getWaterBodyType() {
        return waterBodyType;
    }

    public void setWaterBodyType(WaterBodyType waterBodyType) {
        this.waterBodyType = waterBodyType;
    }

    public String getBasin() {
        return basin;
    }

    public void setBasin(String basin) {
        this.basin = basin;
    }

    public String getResponsiblePerson() {
        return responsiblePerson;
    }

    public void setResponsiblePerson(String responsiblePerson) {
        this.responsiblePerson = responsiblePerson;
    }

    @Override
    public boolean equals(Object o) {          // 站点是否"相等"：只看站点编号
        if (this == o) {
            return true;
        }
        if (!(o instanceof WaterStation that)) {
            return false;
        }
        return Objects.equals(stationCode, that.stationCode);
    }

    @Override
    public int hashCode() {                    // 哈希值：用站点编号算，与 equals 保持一致
        return Objects.hashCode(stationCode);
    }

    @Override
    public String toString() {                 // 打印对象时显示的内容
        return "WaterStation{" + stationCode + ", " + stationName + '}';
    }
}

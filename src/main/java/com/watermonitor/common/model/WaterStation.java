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

    private String stationCode;
    private String stationName;
    private String location;
    private WaterBodyType waterBodyType;
    private String basin;
    private String responsiblePerson;

    public WaterStation() {
    }

    public WaterStation(String stationCode, String stationName, String location,
                        WaterBodyType waterBodyType, String basin, String responsiblePerson) {
        this.stationCode = stationCode;
        this.stationName = stationName;
        this.location = location;
        this.waterBodyType = waterBodyType;
        this.basin = basin;
        this.responsiblePerson = responsiblePerson;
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
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof WaterStation that)) {
            return false;
        }
        return Objects.equals(stationCode, that.stationCode);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(stationCode);
    }

    @Override
    public String toString() {
        return "WaterStation{" + stationCode + ", " + stationName + '}';
    }
}

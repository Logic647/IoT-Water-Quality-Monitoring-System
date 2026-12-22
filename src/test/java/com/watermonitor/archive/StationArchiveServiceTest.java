package com.watermonitor.archive;

import com.watermonitor.common.exception.DuplicateStationCodeException;
import com.watermonitor.common.exception.StationHasDevicesException;
import com.watermonitor.common.exception.StationNotFoundException;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.MeasurementRange;
import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.common.model.WaterBodyType;
import com.watermonitor.common.model.WaterStation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 站点档案服务单测（成员 B1，任务书功能 1）。
 */
class StationArchiveServiceTest {

    private StationArchiveServiceImpl station;
    private DeviceArchiveServiceImpl device;

    @BeforeEach
    void setUp() {
        station = new StationArchiveServiceImpl();
        device = new DeviceArchiveServiceImpl(station);
        station.setDeviceArchive(device);
    }

    @Test
    void addStationAndFindByCode() {
        WaterStation added = station.addStation(station("ST-RV-001", "一号站"));
        assertEquals("ST-RV-001", added.getStationCode());
        assertTrue(station.exists("ST-RV-001"));
        assertEquals(1, station.findAll().size());
    }

    @Test
    void duplicateStationCodeIsRejected() {
        station.addStation(station("ST-RV-001", "一号站"));
        assertThrows(DuplicateStationCodeException.class,
                () -> station.addStation(station("ST-RV-001", "重复站")));
        assertEquals(1, station.findAll().size(), "重复添加应被取消");
    }

    @Test
    void updateMissingStationThrows() {
        assertThrows(StationNotFoundException.class,
                () -> station.updateStation(station("ST-RV-999", "不存在")));
    }

    @Test
    void updateStationChangesFields() {
        station.addStation(station("ST-RV-001", "一号站"));
        WaterStation updated = station("ST-RV-001", "一号站（改）");
        updated.setResponsiblePerson("张三");
        station.updateStation(updated);

        assertEquals("张三", station.findByCode("ST-RV-001").orElseThrow().getResponsiblePerson());
    }

    @Test
    void renameStationReparentsDevices() {
        station.addStation(station("ST-RV-001", "一号站"));
        device.addDevice(device("DEV-RV-001-01", "ST-RV-001"));

        WaterStation renamed = station("ST-RV-002", "二号站");
        station.updateStation("ST-RV-001", renamed);

        assertFalse(station.exists("ST-RV-001"));
        assertTrue(station.exists("ST-RV-002"));
        assertEquals("ST-RV-002",
                device.findByCode("DEV-RV-001-01").orElseThrow().getStationCode());
    }

    @Test
    void previewDeleteListsDevices() {
        station.addStation(station("ST-RV-001", "一号站"));
        device.addDevice(device("DEV-RV-001-01", "ST-RV-001"));
        device.addDevice(device("DEV-RV-001-02", "ST-RV-001"));

        StationDeleteImpact impact = station.previewDelete("ST-RV-001");
        assertEquals(2, impact.getDeviceCount());
        assertTrue(impact.getDeviceCodes().contains("DEV-RV-001-01"));
    }

    @Test
    void deleteStationWithoutCascadeThrowsWhenDevicesExist() {
        station.addStation(station("ST-RV-001", "一号站"));
        device.addDevice(device("DEV-RV-001-01", "ST-RV-001"));

        assertThrows(StationHasDevicesException.class,
                () -> station.deleteStation("ST-RV-001", false));
        assertTrue(station.exists("ST-RV-001"), "未确认级联时站点应保留");
    }

    @Test
    void deleteStationWithCascadeRemovesDevices() {
        station.addStation(station("ST-RV-001", "一号站"));
        device.addDevice(device("DEV-RV-001-01", "ST-RV-001"));
        device.addDevice(device("DEV-RV-001-02", "ST-RV-001"));

        station.deleteStation("ST-RV-001", true);

        assertFalse(station.exists("ST-RV-001"));
        assertEquals(0, device.findByStation("ST-RV-001").size());
        assertFalse(device.exists("DEV-RV-001-01"));
    }

    @Test
    void deleteEmptyStationSucceedsWithoutCascade() {
        station.addStation(station("ST-RV-001", "一号站"));
        station.deleteStation("ST-RV-001", false);
        assertFalse(station.exists("ST-RV-001"));
    }

    private static WaterStation station(String code, String name) {
        return new WaterStation(code, name, "某地", WaterBodyType.RIVER, "某流域", "负责人");
    }

    private static SamplingDevice device(String deviceCode, String stationCode) {
        SamplingDevice device = new SamplingDevice(deviceCode, stationCode, 60);
        device.putRange(Indicator.PH, MeasurementRange.physicalRangeOf(Indicator.PH));
        return device;
    }
}

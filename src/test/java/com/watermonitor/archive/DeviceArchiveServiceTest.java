package com.watermonitor.archive;

import com.watermonitor.common.exception.DeviceNotFoundException;
import com.watermonitor.common.exception.DuplicateDeviceCodeException;
import com.watermonitor.common.exception.StationNotFoundException;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.MeasurementRange;
import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.common.model.WaterBodyType;
import com.watermonitor.common.model.WaterStation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 设备档案服务单测（成员 B1，任务书功能 2）。
 */
class DeviceArchiveServiceTest {

    private StationArchiveServiceImpl station;
    private DeviceArchiveServiceImpl device;

    @BeforeEach
    void setUp() {
        station = new StationArchiveServiceImpl();
        device = new DeviceArchiveServiceImpl(station);
        station.setDeviceArchive(device);
        station.addStation(new WaterStation("ST-RV-001", "一号站", "某地",
                WaterBodyType.RIVER, "某流域", "负责人"));
    }

    @Test
    void addDeviceAndFindByStation() {
        SamplingDevice added = device.addDevice(device("DEV-RV-001-01", "ST-RV-001"));
        assertEquals("DEV-RV-001-01", added.getDeviceCode());
        assertEquals(1, device.findByStation("ST-RV-001").size());
        assertEquals(1, device.countByStation("ST-RV-001"));
    }

    @Test
    void duplicateDeviceCodeIsRejected() {
        device.addDevice(device("DEV-RV-001-01", "ST-RV-001"));
        assertThrows(DuplicateDeviceCodeException.class,
                () -> device.addDevice(device("DEV-RV-001-01", "ST-RV-001")));
    }

    @Test
    void deviceOfMissingStationIsRejected() {
        assertThrows(StationNotFoundException.class,
                () -> device.addDevice(device("DEV-RV-999-01", "ST-RV-999")));
    }

    @Test
    void deleteDeviceRemovesIt() {
        device.addDevice(device("DEV-RV-001-01", "ST-RV-001"));
        device.deleteDevice("DEV-RV-001-01");
        assertTrue(device.findByCode("DEV-RV-001-01").isEmpty());
    }

    @Test
    void deleteMissingDeviceThrows() {
        assertThrows(DeviceNotFoundException.class, () -> device.deleteDevice("DEV-X"));
    }

    @Test
    void deviceCarriesMeasurementRange() {
        SamplingDevice device = device("DEV-RV-001-01", "ST-RV-001");
        device.putRange(Indicator.DISSOLVED_OXYGEN,
                new MeasurementRange(0.0, 20.0, "mg/L"));
        this.device.addDevice(device);

        MeasurementRange range = this.device
                .findByCode("DEV-RV-001-01").orElseThrow()
                .findRange(Indicator.DISSOLVED_OXYGEN).orElseThrow();
        assertEquals(20.0, range.getUpperBound(), 1e-9);
    }

    private static SamplingDevice device(String deviceCode, String stationCode) {
        SamplingDevice device = new SamplingDevice(deviceCode, stationCode, 60);
        device.putRange(Indicator.PH, MeasurementRange.physicalRangeOf(Indicator.PH));
        return device;
    }
}

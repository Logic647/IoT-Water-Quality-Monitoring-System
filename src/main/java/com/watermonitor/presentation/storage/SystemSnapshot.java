package com.watermonitor.presentation.storage;

import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.judge.standard.WaterQualityStandard;

import java.util.ArrayList;
import java.util.List;

/**
 * 一次启动加载的全部业务数据快照。
 *
 * @since 1.0
 */
public class SystemSnapshot {

    private List<WaterStation> stations = new ArrayList<>();
    private List<SamplingDevice> devices = new ArrayList<>();
    private List<WaterQualityRecord> records = new ArrayList<>();
    private List<WaterQualityStandard> standards = new ArrayList<>();
    private List<AlertRecord> alerts = new ArrayList<>();
    private List<DisposalRecord> disposals = new ArrayList<>();

    public SystemSnapshot() {
    }

    public List<WaterStation> getStations() {
        return stations;
    }

    public void setStations(List<WaterStation> stations) {
        this.stations = copy(stations);
    }

    public List<SamplingDevice> getDevices() {
        return devices;
    }

    public void setDevices(List<SamplingDevice> devices) {
        this.devices = copy(devices);
    }

    public List<WaterQualityRecord> getRecords() {
        return records;
    }

    public void setRecords(List<WaterQualityRecord> records) {
        this.records = copy(records);
    }

    public List<WaterQualityStandard> getStandards() {
        return standards;
    }

    public void setStandards(List<WaterQualityStandard> standards) {
        this.standards = copy(standards);
    }

    public List<AlertRecord> getAlerts() {
        return alerts;
    }

    public void setAlerts(List<AlertRecord> alerts) {
        this.alerts = copy(alerts);
    }

    public List<DisposalRecord> getDisposals() {
        return disposals;
    }

    public void setDisposals(List<DisposalRecord> disposals) {
        this.disposals = copy(disposals);
    }

    private static <T> List<T> copy(List<T> source) {
        return source == null ? new ArrayList<>() : new ArrayList<>(source);
    }
}

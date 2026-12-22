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

    private List<WaterStation> stations = new ArrayList<>();          // 全部站点档案
    private List<SamplingDevice> devices = new ArrayList<>();         // 全部采样设备
    private List<WaterQualityRecord> records = new ArrayList<>();     // 全部监测记录
    private List<WaterQualityStandard> standards = new ArrayList<>(); // 全部标准配置
    private List<AlertRecord> alerts = new ArrayList<>();             // 全部告警记录
    private List<DisposalRecord> disposals = new ArrayList<>();       // 全部处置记录

    /** 无参构造：创建一个空快照（各列表为空）。 */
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

    /** 把传入的列表复制一份再保存（防御性拷贝，防止外部改动影响快照）。 */
    private static <T> List<T> copy(List<T> source) {
        return source == null ? new ArrayList<>() : new ArrayList<>(source); // 空则给空列表，否则拷贝
    }
}

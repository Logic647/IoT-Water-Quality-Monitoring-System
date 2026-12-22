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
 * 一次启动加载的全部业务数据快照（成员 C）。
 *
 * <h2>它是什么</h2>
 * <p>把六个文件读出来的结果打成一个包，交给界面各面板初始化。它是一次性的
 * <b>传输对象</b>，不是实时缓存：运行期间新到的记录/告警由各自的监听器追加到
 * 内存仓库，不再反复改这个快照。</p>
 *
 * <h2>典型用法</h2>
 * <pre>{@code
 * // restore/bind 为示意方法名，按你的实现类命名
 * SystemSnapshot snapshot = persistence.loadAll();
 * stationArchive.restore(snapshot.getStations());
 * deviceArchive.restore(snapshot.getDevices());
 * recordRepository.restore(snapshot.getRecords());
 * standardConfig.restore(snapshot.getStandards());
 * alarmEngine.restore(snapshot.getAlerts(), snapshot.getDisposals());
 *
 * mainFrame.bindStations(snapshot.getStations());
 * mainFrame.bindRecords(snapshot.getRecords());
 * }</pre>
 *
 * <h2>注意</h2>
 * <ul>
 *     <li>setter 会复制列表，但<b>不会深拷贝元素</b>；元素对象仍是同一引用；</li>
 *     <li>不要在后台线程修改快照里的对象，界面读取时可能并发；</li>
 *     <li>{@code saveAll(snapshot)} 是“全量覆盖”，运行期保存应优先用
 *         {@code PersistenceService} 的类型化方法或 append 方法。</li>
 * </ul>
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

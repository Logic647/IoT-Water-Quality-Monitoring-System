package com.watermonitor.archive;

import com.watermonitor.common.exception.DuplicateStationCodeException;
import com.watermonitor.common.exception.StationHasDevicesException;
import com.watermonitor.common.exception.StationNotFoundException;
import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.common.model.WaterStation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 站点档案服务实现（成员 B1，任务书功能 1）。
 *
 * <p>站点编号全局唯一；重复添加抛 {@link DuplicateStationCodeException}。删除站点前先
 * {@link #previewDelete(String)} 取得级联影响（该站点下全部设备），界面确认后带
 * {@code cascade=true} 删除。</p>
 *
 * <p><b>级联语义：</b>{@code cascade=false} 且站点下仍有设备时抛
 * {@link StationHasDevicesException}；{@code cascade=true} 一并删除设备档案。
 * 历史监测记录与告警<b>保留</b>，保证统计与追溯不丢数据。</p>
 *
 * <p>典型接线（与设备档案服务互相引用，用 setter 解耦构造循环）：</p>
 * <pre>{@code
 * StationArchiveServiceImpl station = new StationArchiveServiceImpl();
 * DeviceArchiveServiceImpl device = new DeviceArchiveServiceImpl(station);
 * station.setDeviceArchive(device);
 * }</pre>
 *
 * @since 1.0
 */
public class StationArchiveServiceImpl implements StationArchiveService {

    private final Map<String, WaterStation> stations = new ConcurrentHashMap<>();
    private final List<ArchiveChangeListener> listeners = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();

    private volatile DeviceArchiveService deviceArchive;

    @Override
    public WaterStation addStation(WaterStation station) {
        if (station == null || station.getStationCode() == null
                || station.getStationCode().isBlank()) {
            throw new IllegalArgumentException("站点编号不能为空");
        }
        WaterStation previous = stations.putIfAbsent(station.getStationCode(), station);
        if (previous != null) {
            throw new DuplicateStationCodeException(station.getStationCode());
        }
        notifyStationChanged(station);
        return station;
    }

    @Override
    public WaterStation updateStation(WaterStation station) {
        if (station == null || station.getStationCode() == null) {
            throw new IllegalArgumentException("站点编号不能为空");
        }
        if (!stations.containsKey(station.getStationCode())) {
            throw new StationNotFoundException(station.getStationCode());
        }
        stations.put(station.getStationCode(), station);
        notifyStationChanged(station);
        return station;
    }

    /**
     * 重命名站点（实现层扩展）。接口签名无法同时表达新旧编号，故由本方法承载：
     * 按 {@code originalCode} 定位原站点，若新编号已被占用则拒绝，并同步把该站点的
     * 设备档案重新挂到新编号下，维持站点—设备 1:N 一致。
     *
     * @throws StationNotFoundException        原站点不存在
     * @throws DuplicateStationCodeException   新编号已存在
     */
    public WaterStation updateStation(String originalCode, WaterStation updated) {
        if (updated == null || updated.getStationCode() == null
                || updated.getStationCode().isBlank()) {
            throw new IllegalArgumentException("新站点编号不能为空");
        }
        if (!stations.containsKey(originalCode)) {
            throw new StationNotFoundException(originalCode);
        }
        String newCode = updated.getStationCode();
        if (!originalCode.equals(newCode) && stations.containsKey(newCode)) {
            throw new DuplicateStationCodeException(newCode);
        }
        synchronized (lock) {
            stations.remove(originalCode);
            stations.put(newCode, updated);
            DeviceArchiveService archive = deviceArchive;
            if (archive != null && !originalCode.equals(newCode)) {
                for (SamplingDevice device : archive.findByStation(originalCode)) {
                    device.setStationCode(newCode);
                    archive.updateDevice(device);
                }
            }
        }
        notifyStationChanged(updated);
        return updated;
    }

    @Override
    public StationDeleteImpact previewDelete(String stationCode) {
        if (!stations.containsKey(stationCode)) {
            throw new StationNotFoundException(stationCode);
        }
        List<String> deviceCodes = deviceCodesOf(stationCode);
        return new StationDeleteImpact(stationCode, deviceCodes);
    }

    @Override
    public void deleteStation(String stationCode, boolean cascade) {
        if (!stations.containsKey(stationCode)) {
            throw new StationNotFoundException(stationCode);
        }
        List<SamplingDevice> devices = devicesOf(stationCode);
        if (!cascade && !devices.isEmpty()) {
            throw new StationHasDevicesException(stationCode, deviceCodesOf(stationCode));
        }
        synchronized (lock) {
            stations.remove(stationCode);
            DeviceArchiveService archive = deviceArchive;
            if (archive != null) {
                for (SamplingDevice device : devices) {
                    archive.deleteDevice(device.getDeviceCode());
                }
            }
        }
        notifyStationDeleted(stationCode);
    }

    @Override
    public Optional<WaterStation> findByCode(String stationCode) {
        return Optional.ofNullable(stations.get(stationCode));
    }

    @Override
    public List<WaterStation> findAll() {
        List<WaterStation> result = new ArrayList<>(stations.values());
        result.sort(Comparator.comparing(WaterStation::getStationCode));
        return result;
    }

    @Override
    public boolean exists(String stationCode) {
        return stations.containsKey(stationCode);
    }

    @Override
    public void addListener(ArchiveChangeListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    /** 注入设备档案服务，供级联删除与删除预览使用。 */
    public void setDeviceArchive(DeviceArchiveService deviceArchive) {
        this.deviceArchive = deviceArchive;
    }

    private List<SamplingDevice> devicesOf(String stationCode) {
        DeviceArchiveService archive = deviceArchive;
        return archive == null ? List.of() : archive.findByStation(stationCode);
    }

    private List<String> deviceCodesOf(String stationCode) {
        List<String> codes = new ArrayList<>();
        for (SamplingDevice device : devicesOf(stationCode)) {
            codes.add(device.getDeviceCode());
        }
        return codes;
    }

    private void notifyStationChanged(WaterStation station) {
        for (ArchiveChangeListener listener : listeners) {
            listener.onStationChanged(station);
        }
    }

    private void notifyStationDeleted(String stationCode) {
        for (ArchiveChangeListener listener : listeners) {
            listener.onStationDeleted(stationCode);
        }
    }
}

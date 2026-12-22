package com.watermonitor.archive;

import com.watermonitor.common.exception.DeviceNotFoundException;
import com.watermonitor.common.exception.DuplicateDeviceCodeException;
import com.watermonitor.common.exception.StationNotFoundException;
import com.watermonitor.common.model.SamplingDevice;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 设备档案服务实现（成员 B1，任务书功能 2）。
 *
 * <p>设备编号全局唯一；登记时必须归属于已存在的站点。删除站点时的级联处理由
 * {@link StationArchiveService} 统一编排，本服务只负责单设备的增删改查与按站点查询。</p>
 *
 * @since 1.0
 */
public class DeviceArchiveServiceImpl implements DeviceArchiveService {

    private final Map<String, SamplingDevice> devices = new ConcurrentHashMap<>();
    private final List<ArchiveChangeListener> listeners = new CopyOnWriteArrayList<>();
    private final StationArchiveService stationArchive;

    public DeviceArchiveServiceImpl(StationArchiveService stationArchive) {
        if (stationArchive == null) {
            throw new IllegalArgumentException("StationArchiveService 不能为空");
        }
        this.stationArchive = stationArchive;
    }

    @Override
    public SamplingDevice addDevice(SamplingDevice device) {
        if (device == null || device.getDeviceCode() == null || device.getDeviceCode().isBlank()) {
            throw new IllegalArgumentException("设备编号不能为空");
        }
        if (device.getStationCode() == null || device.getStationCode().isBlank()) {
            throw new IllegalArgumentException("设备必须归属于某个站点");
        }
        if (!stationArchive.exists(device.getStationCode())) {
            throw new StationNotFoundException(device.getStationCode());
        }
        SamplingDevice previous = devices.putIfAbsent(device.getDeviceCode(), device);
        if (previous != null) {
            throw new DuplicateDeviceCodeException(device.getDeviceCode());
        }
        notifyDeviceChanged(device);
        return device;
    }

    @Override
    public SamplingDevice updateDevice(SamplingDevice device) {
        if (device == null || device.getDeviceCode() == null) {
            throw new IllegalArgumentException("设备编号不能为空");
        }
        if (device.getStationCode() != null && !device.getStationCode().isBlank()
                && !stationArchive.exists(device.getStationCode())) {
            throw new StationNotFoundException(device.getStationCode());
        }
        SamplingDevice existing = devices.get(device.getDeviceCode());
        if (existing == null) {
            throw new DeviceNotFoundException(device.getDeviceCode());
        }
        devices.put(device.getDeviceCode(), device);
        notifyDeviceChanged(device);
        return device;
    }

    @Override
    public void deleteDevice(String deviceCode) {
        if (devices.remove(deviceCode) == null) {
            throw new DeviceNotFoundException(deviceCode);
        }
        notifyDeviceDeleted(deviceCode);
    }

    @Override
    public Optional<SamplingDevice> findByCode(String deviceCode) {
        return Optional.ofNullable(devices.get(deviceCode));
    }

    @Override
    public List<SamplingDevice> findByStation(String stationCode) {
        List<SamplingDevice> result = new ArrayList<>();
        for (SamplingDevice device : devices.values()) {
            if (device.getStationCode() != null && device.getStationCode().equals(stationCode)) {
                result.add(device);
            }
        }
        result.sort(Comparator.comparing(SamplingDevice::getDeviceCode));
        return result;
    }

    @Override
    public List<SamplingDevice> findAll() {
        List<SamplingDevice> result = new ArrayList<>(devices.values());
        result.sort(Comparator.comparing(SamplingDevice::getDeviceCode));
        return result;
    }

    @Override
    public boolean exists(String deviceCode) {
        return devices.containsKey(deviceCode);
    }

    @Override
    public int countByStation(String stationCode) {
        return findByStation(stationCode).size();
    }

    @Override
    public void addListener(ArchiveChangeListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    void notifyDeviceChanged(SamplingDevice device) {
        for (ArchiveChangeListener listener : listeners) {
            listener.onDeviceChanged(device);
        }
    }

    void notifyDeviceDeleted(String deviceCode) {
        for (ArchiveChangeListener listener : listeners) {
            listener.onDeviceDeleted(deviceCode);
        }
    }
}

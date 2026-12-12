package com.watermonitor.archive;

import com.watermonitor.common.model.SamplingDevice;

import java.util.List;
import java.util.Optional;

/**
 * 设备档案服务（成员 B1，任务书功能 2）。
 *
 * <p>设备编号全局唯一，必须归属于已存在的站点；删除站点时的级联处理由
 * {@link StationArchiveService} 统一编排。</p>
 *
 * @since 1.0
 */
public interface DeviceArchiveService {

    /**
     * 登记设备。
     *
     * @throws com.watermonitor.common.exception.DuplicateDeviceCodeException 设备编号重复
     * @throws com.watermonitor.common.exception.StationNotFoundException 所属站点不存在
     */
    SamplingDevice addDevice(SamplingDevice device);

    SamplingDevice updateDevice(SamplingDevice device);

    void deleteDevice(String deviceCode);

    Optional<SamplingDevice> findByCode(String deviceCode);

    /** 按站点查询，供 A 解析时补全设备信息、C 展示设备列表。 */
    List<SamplingDevice> findByStation(String stationCode);

    List<SamplingDevice> findAll();

    boolean exists(String deviceCode);

    int countByStation(String stationCode);

    void addListener(ArchiveChangeListener listener);
}

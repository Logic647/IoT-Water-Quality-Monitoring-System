package com.watermonitor.archive;

import com.watermonitor.common.model.WaterStation;

import java.util.List;
import java.util.Optional;

/**
 * 站点档案服务（成员 B1，任务书功能 1）。
 *
 * <p>站点编号全局唯一；重复添加必须提示失败并取消添加。
 * 删除站点时先 {@link #previewDelete(String)} 取得级联影响，再由界面确认。</p>
 *
 * @since 1.0
 */
public interface StationArchiveService {

    /**
     * 新增站点。
     *
     * @throws com.watermonitor.common.exception.DuplicateStationCodeException 编号重复
     */
    WaterStation addStation(WaterStation station);

    /**
     * 修改站点；站点编号不可改成已存在的编号。
     *
     * @throws com.watermonitor.common.exception.StationNotFoundException 原站点不存在
     * @throws com.watermonitor.common.exception.DuplicateStationCodeException 新编号重复
     */
    WaterStation updateStation(WaterStation station);

    /**
     * 预览删除影响（该站点下全部设备编号）。
     *
     * @throws com.watermonitor.common.exception.StationNotFoundException 站点不存在
     */
    StationDeleteImpact previewDelete(String stationCode);

    /**
     * 删除站点。
     *
     * <p>{@code cascade=false} 且站点下仍有设备时抛
     * {@link com.watermonitor.common.exception.StationHasDevicesException}；
     * {@code cascade=true} 时一并删除设备档案。<b>历史监测记录与告警保留</b>，
     * 保证统计与追溯不丢数据。</p>
     *
     * @throws com.watermonitor.common.exception.StationNotFoundException 站点不存在
     * @throws com.watermonitor.common.exception.StationHasDevicesException 未确认级联删除
     */
    void deleteStation(String stationCode, boolean cascade);

    Optional<WaterStation> findByCode(String stationCode);

    List<WaterStation> findAll();

    boolean exists(String stationCode);

    void addListener(ArchiveChangeListener listener);
}

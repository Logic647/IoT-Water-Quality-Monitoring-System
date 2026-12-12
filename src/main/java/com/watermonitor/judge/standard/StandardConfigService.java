package com.watermonitor.judge.standard;

import com.watermonitor.common.model.WaterBodyType;

import java.util.List;
import java.util.Optional;

/**
 * 标准配置服务（成员 B2，任务书功能 7）。
 *
 * <p>按水体类型分别维护Ⅰ类–劣Ⅴ类的指标界限；标准配置持久化由 C 负责，
 * 本服务只负责内存中的查询与校验。</p>
 *
 * @since 1.0
 */
public interface StandardConfigService {

    /**
     * 取指定水体类型的标准。
     *
     * @throws com.watermonitor.common.exception.StandardNotConfiguredException 尚未配置
     */
    WaterQualityStandard getStandard(WaterBodyType waterBodyType);

    Optional<WaterQualityStandard> findStandard(WaterBodyType waterBodyType);

    /**
     * 保存或替换一套标准。实现应校验：
     * 五项指标在Ⅰ–劣Ⅴ类下均有界限；pH 为上下界、溶解氧为下界、其余为上界。
     */
    void saveStandard(WaterQualityStandard standard);

    List<WaterQualityStandard> findAll();

    boolean isConfigured(WaterBodyType waterBodyType);

    /** 标准保存后通知 C 持久化与刷新，避免 B2 反向依赖持久化模块。 */
    void addListener(StandardChangeListener listener);
}

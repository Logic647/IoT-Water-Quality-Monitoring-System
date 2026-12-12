package com.watermonitor.alert;

/**
 * 连续超标计数器（成员 B3）。
 *
 * <p>按站点累计连续超标条数：超标 +1，正常数据立即清零。连续计数达到 3 时
 * 由 {@link AlarmEngine} 升级为严重告警。</p>
 *
 * @since 1.0
 */
public interface ConsecutiveExceedCounter {

    /**
     * 记录一条判定结果并返回该站点最新的连续超标条数。
     *
     * @param stationCode 站点编号
     * @param exceeded    本条是否超标
     * @return 最新连续超标条数；未超标返回 0
     */
    int onResult(String stationCode, boolean exceeded);

    int currentCount(String stationCode);

    void reset(String stationCode);

    void resetAll();
}

package com.watermonitor.alert;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@link ConsecutiveExceedCounter} 的默认实现。
 *
 * <h2>数据结构</h2>
 * <p>一个 {@code ConcurrentHashMap<stationCode, count>}。没有记录的站点视为 0，
 * 因此不需要在启动时预初始化全部站点。</p>
 *
 * <h2>并发说明</h2>
 * <p>{@code onResult} 用 {@link ConcurrentHashMap#merge} 做原子 +1；正常数据用
 * {@code put(code, 0)} 清零。MQTT 回调线程和手动录入同时调用不会丢计数。</p>
 *
 * <h2>语义</h2>
 * <pre>
 * 超标、超标、超标、正常、超标 -> 1、2、3、0、1
 * </pre>
 */
public final class ConsecutiveExceedCounterImpl implements ConsecutiveExceedCounter {

    private final Map<String, Integer> counts = new ConcurrentHashMap<>();

    @Override
    public int onResult(String stationCode, boolean exceeded) {
        if (stationCode == null || stationCode.isBlank()) {
            return 0;
        }
        if (!exceeded) {
            // 正常数据清零，而不是 remove；这样 currentCount 能区分“没数据”和“刚恢复”
            counts.put(stationCode, 0);
            return 0;
        }
        return counts.merge(stationCode, 1, Integer::sum);
    }

    @Override
    public int currentCount(String stationCode) {
        if (stationCode == null) {
            return 0;
        }
        return counts.getOrDefault(stationCode, 0);
    }

    @Override
    public void reset(String stationCode) {
        if (stationCode != null) {
            counts.put(stationCode, 0);
        }
    }

    @Override
    public void resetAll() {
        counts.clear();
    }
}

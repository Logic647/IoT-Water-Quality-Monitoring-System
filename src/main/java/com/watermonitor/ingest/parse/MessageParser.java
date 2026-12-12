package com.watermonitor.ingest.parse;

import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.common.parse.StationValidator;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * 报文解析器（成员 A）。
 *
 * <p>按《报文格式规范》§8.2 固定顺序执行：JSON 解析 → Topic/报文站号一致 → 必填 →
 * 数值/量程 → 时间 → 站点存在性 → 去重。解析器<b>不计算类别、不判超标、不生成告警</b>。</p>
 *
 * @since 1.0
 */
public interface MessageParser {

    /**
     * 解析一条 MQTT 载荷。
     *
     * @param topic   实际主题，第二段为站点编号
     * @param payload UTF-8 JSON 文本
     * @return 解析结果；被拒绝时 {@link ParseResult#getRecord()} 为 {@code null}
     */
    ParseResult parse(String topic, String payload);

    /**
     * 注入站点存在性校验（E07）。未注入时实现可跳过 E07 或按“全部放行”处理，
     * 联调期须由主程序接入 B1 的 {@code StationArchiveService}。
     */
    void setStationValidator(StationValidator validator);

    /** 判断去重键 {@code (stationCode, collectTime)} 是否已存在。 */
    boolean isDuplicate(String stationCode, LocalDateTime collectTime);

    /** 清空去重缓存；仅用于测试或历史数据重建。 */
    void clearDedupCache();

    /** 注入时钟，便于测试 W01“报文时间超前服务器 5 分钟”。 */
    void setClock(Clock clock);
}

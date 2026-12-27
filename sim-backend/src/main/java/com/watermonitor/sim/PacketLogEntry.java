package com.watermonitor.sim;

/**
 * 模拟后台发出的单条报文审计记录（包含站点与设备编号）。
 */
public record PacketLogEntry(
        long seq,
        String sentAt,
        String stationCode,
        String deviceCode,
        String topic,
        String tag,
        String transport,
        boolean delivered,
        String statusMessage,
        String payload
) {
}

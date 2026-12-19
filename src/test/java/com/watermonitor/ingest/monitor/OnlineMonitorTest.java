package com.watermonitor.ingest.monitor;

import com.watermonitor.common.model.DataSource;
import com.watermonitor.common.model.StationOnlineStatus;
import com.watermonitor.common.model.WaterQualityRecord;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 站点在线状态管理单测（成员 A，任务书功能 4）。
 */
class OnlineMonitorTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Test
    void stationBecomesOfflineAfterTwoReportIntervals() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-28T14:00:00Z"), ZONE);
        OnlineMonitorImpl monitor = new OnlineMonitorImpl();
        monitor.setClock(clock);

        monitor.registerStation("ST-RV-001", "站点一", 60);
        monitor.onRecord(record("ST-RV-001"));

        assertTrue(monitor.getStatus("ST-RV-001").orElseThrow().isOnline());

        clock.advance(Duration.ofSeconds(121)); // 超过 2 × 60s
        monitor.refresh();

        assertFalse(monitor.getStatus("ST-RV-001").orElseThrow().isOnline());
    }

    @Test
    void stationRecoversAfterNewRecord() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-28T14:00:00Z"), ZONE);
        OnlineMonitorImpl monitor = new OnlineMonitorImpl();
        monitor.setClock(clock);

        monitor.registerStation("ST-RV-001", "站点一", 60);
        monitor.onRecord(record("ST-RV-001"));
        clock.advance(Duration.ofSeconds(121));
        monitor.refresh();
        assertFalse(monitor.getStatus("ST-RV-001").orElseThrow().isOnline());

        monitor.onRecord(record("ST-RV-001"));
        assertTrue(monitor.getStatus("ST-RV-001").orElseThrow().isOnline());
    }

    @Test
    void offlineStationsAreListedFirst() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-28T14:00:00Z"), ZONE);
        OnlineMonitorImpl monitor = new OnlineMonitorImpl();
        monitor.setClock(clock);

        monitor.registerStation("ST-RV-001", "站点一", 60);
        monitor.registerStation("ST-RV-002", "站点二", 60);
        monitor.onRecord(record("ST-RV-001")); // 只有站点一在线

        List<StationOnlineStatus> statuses = monitor.listStatuses();
        assertEquals(2, statuses.size());
        assertEquals("ST-RV-002", statuses.get(0).getStationCode(), "离线站点应置顶");
        assertFalse(statuses.get(0).isOnline());
        assertTrue(statuses.get(1).isOnline());
    }

    private static WaterQualityRecord record(String stationCode) {
        return new WaterQualityRecord(stationCode, "DEV-1", LocalDateTime.now(),
                DataSource.SIM, 7.2, 6.5, 12.0, 0.4, 18.0);
    }

    private static final class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zone;

        MutableClock(Instant instant, ZoneId zone) {
            this.instant = instant;
            this.zone = zone;
        }

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId newZone) {
            return new MutableClock(instant, newZone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}

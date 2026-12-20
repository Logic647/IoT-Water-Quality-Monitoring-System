package com.watermonitor.alert;

import com.watermonitor.alert.rank.RankingService;
import com.watermonitor.alert.rank.RankingServiceImpl;
import com.watermonitor.common.exception.AlertStateException;
import com.watermonitor.common.model.AlertLevel;
import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.AlertStatus;
import com.watermonitor.common.model.DataSource;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.model.ExceedItem;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeMethod;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.RankingItem;
import com.watermonitor.common.model.StationScore;
import com.watermonitor.common.model.WaterQualityClass;
import com.watermonitor.common.model.WaterQualityRecord;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class B3AlertAndRankingTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 11, 28, 10, 0, 0);

    @Test
    void consecutiveExceedsEscalateAndPreserveFullChainEvenAfterDisposal() {
        ConsecutiveExceedCounter counter = new ConsecutiveExceedCounterImpl();
        AlarmEngineImpl engine = new AlarmEngineImpl(counter, code -> "站点-" + code);

        AlertRecord a1 = engine.handle(record("ST-RV-001", BASE, 9.2), exceedResult("ST-RV-001", BASE)).get(0);
        AlertRecord a2 = engine.handle(record("ST-RV-001", BASE.plusMinutes(1), 9.3), exceedResult("ST-RV-001", BASE.plusMinutes(1))).get(0);

        assertEquals(AlertLevel.GENERAL, a1.getLevel());
        assertEquals(1, a1.getConsecutiveCount());
        assertNull(a1.getParentAlertId());
        assertEquals(a1.getAlertId(), a1.getRootAlertId());

        assertEquals(AlertLevel.GENERAL, a2.getLevel());
        assertEquals(2, a2.getConsecutiveCount());
        assertEquals(a1.getAlertId(), a2.getParentAlertId());
        assertEquals(a1.getAlertId(), a2.getRootAlertId());

        // 即使第 1、2 条已被提前处置，连续第 3 条仍升级为严重且升级链不断裂
        engine.confirm(a1.getAlertId(), "值班员");
        engine.dispose(a1.getAlertId(), disposal(a1.getAlertId()));
        engine.confirm(a2.getAlertId(), "值班员");
        engine.dispose(a2.getAlertId(), disposal(a2.getAlertId()));

        AlertRecord a3 = engine.handle(record("ST-RV-001", BASE.plusMinutes(2), 9.5), exceedResult("ST-RV-001", BASE.plusMinutes(2))).get(0);
        assertEquals(AlertLevel.SEVERE, a3.getLevel());
        assertEquals(3, a3.getConsecutiveCount());
        assertEquals(a2.getAlertId(), a3.getParentAlertId());
        assertEquals(a1.getAlertId(), a3.getRootAlertId());

        // 连续第 4 条仍应链接到第 3 条，根保持第 1 条
        AlertRecord a4 = engine.handle(record("ST-RV-001", BASE.plusMinutes(3), 9.6), exceedResult("ST-RV-001", BASE.plusMinutes(3))).get(0);
        assertEquals(AlertLevel.SEVERE, a4.getLevel());
        assertEquals(4, a4.getConsecutiveCount());
        assertEquals(a3.getAlertId(), a4.getParentAlertId());
        assertEquals(a1.getAlertId(), a4.getRootAlertId());

        // 正常记录清零计数并断开链
        List<AlertRecord> normal = engine.handle(record("ST-RV-001", BASE.plusMinutes(4), 7.2), normalResult("ST-RV-001", BASE.plusMinutes(4)));
        assertTrue(normal.isEmpty());
        assertEquals(0, counter.currentCount("ST-RV-001"));

        // 恢复后的下一次超标重新从 1 开始，生成新的独立一般告警
        AlertRecord next = engine.handle(record("ST-RV-001", BASE.plusMinutes(5), 9.1), exceedResult("ST-RV-001", BASE.plusMinutes(5))).get(0);
        assertEquals(AlertLevel.GENERAL, next.getLevel());
        assertEquals(1, next.getConsecutiveCount());
        assertNull(next.getParentAlertId());
        assertEquals(next.getAlertId(), next.getRootAlertId());
    }

    @Test
    void stationsAreCountedIndependentlyAndOutOfOrderHistoryDoesNotCorruptLiveCount() {
        ConsecutiveExceedCounter counter = new ConsecutiveExceedCounterImpl();
        AlarmEngineImpl engine = new AlarmEngineImpl(counter);

        engine.handle(record("ST-A", BASE, 9.2), exceedResult("ST-A", BASE));
        engine.handle(record("ST-B", BASE, 7.1), normalResult("ST-B", BASE));
        engine.handle(record("ST-A", BASE.plusMinutes(1), 9.3), exceedResult("ST-A", BASE.plusMinutes(1)));
        assertEquals(2, counter.currentCount("ST-A"));
        assertEquals(0, counter.currentCount("ST-B"));

        // 补传一条更早的正常历史数据，不应把 ST-A 当前连续超标计数清零
        engine.handle(record("ST-A", BASE.minusMinutes(10), 7.0), normalResult("ST-A", BASE.minusMinutes(10)));
        assertEquals(2, counter.currentCount("ST-A"));

        // 紧接着第 3 条实时超标仍正常升级为严重告警
        AlertRecord a3 = engine.handle(record("ST-A", BASE.plusMinutes(2), 9.4), exceedResult("ST-A", BASE.plusMinutes(2))).get(0);
        assertEquals(AlertLevel.SEVERE, a3.getLevel());
        assertEquals(3, a3.getConsecutiveCount());
    }

    @Test
    void restoreFromRecordsPreventsFalseEscalationAfterRecovery() {
        ConsecutiveExceedCounter counter = new ConsecutiveExceedCounterImpl();
        AlarmEngineImpl engine = new AlarmEngineImpl(counter);

        WaterQualityRecord r1 = judgedRecord("ST-RV-001", BASE, true);
        WaterQualityRecord r2 = judgedRecord("ST-RV-001", BASE.plusMinutes(1), true);
        WaterQualityRecord r3 = judgedRecord("ST-RV-001", BASE.plusMinutes(2), true);
        WaterQualityRecord r4Normal = judgedRecord("ST-RV-001", BASE.plusMinutes(3), false);

        AlertRecord a1 = engine.handle(r1, exceedResult("ST-RV-001", BASE)).get(0);
        AlertRecord a2 = engine.handle(r2, exceedResult("ST-RV-001", BASE.plusMinutes(1))).get(0);
        AlertRecord a3 = engine.handle(r3, exceedResult("ST-RV-001", BASE.plusMinutes(2))).get(0);
        engine.handle(r4Normal, normalResult("ST-RV-001", BASE.plusMinutes(3)));

        // 重启：虽然 a1/a2/a3 仍未处置（active），但最新一条记录 r4 已恢复正常，计数必须为 0
        AlarmEngineImpl reloaded = new AlarmEngineImpl(new ConsecutiveExceedCounterImpl());
        reloaded.restore(List.of(a1, a2, a3), List.of(), List.of(r1, r2, r3, r4Normal));

        AlertRecord afterRestart = reloaded.handle(
                record("ST-RV-001", BASE.plusMinutes(4), 9.1),
                exceedResult("ST-RV-001", BASE.plusMinutes(4))).get(0);
        assertEquals(AlertLevel.GENERAL, afterRestart.getLevel());
        assertEquals(1, afterRestart.getConsecutiveCount());
    }

    @Test
    void restoreFromRecordsContinuesCountEvenIfPreviousAlertsWereDisposed() {
        ConsecutiveExceedCounter counter = new ConsecutiveExceedCounterImpl();
        AlarmEngineImpl engine = new AlarmEngineImpl(counter);

        WaterQualityRecord r1 = judgedRecord("ST-RV-001", BASE, true);
        WaterQualityRecord r2 = judgedRecord("ST-RV-001", BASE.plusMinutes(1), true);
        AlertRecord a1 = engine.handle(r1, exceedResult("ST-RV-001", BASE)).get(0);
        AlertRecord a2 = engine.handle(r2, exceedResult("ST-RV-001", BASE.plusMinutes(1))).get(0);
        engine.confirm(a1.getAlertId(), "op");
        engine.dispose(a1.getAlertId(), disposal(a1.getAlertId()));
        engine.confirm(a2.getAlertId(), "op");
        engine.dispose(a2.getAlertId(), disposal(a2.getAlertId()));

        AlarmEngineImpl reloaded = new AlarmEngineImpl(new ConsecutiveExceedCounterImpl());
        reloaded.restore(List.of(a1, a2), List.of(a1.getDisposal(), a2.getDisposal()), List.of(r1, r2));

        AlertRecord a3 = reloaded.handle(
                record("ST-RV-001", BASE.plusMinutes(2), 9.4),
                exceedResult("ST-RV-001", BASE.plusMinutes(2))).get(0);
        assertEquals(AlertLevel.SEVERE, a3.getLevel());
        assertEquals(3, a3.getConsecutiveCount());
        assertEquals(a2.getAlertId(), a3.getParentAlertId());
        assertEquals(a1.getAlertId(), a3.getRootAlertId());
    }

    @Test
    void stateMachineRejectsIllegalTransitionsAndSnapshotIsIsolated() {
        AlarmEngineImpl engine = new AlarmEngineImpl(new ConsecutiveExceedCounterImpl());
        WaterQualityRecord rec = record("ST-RV-001", BASE, 9.3);
        AlertRecord alert = engine.handle(rec, exceedResult("ST-RV-001", BASE)).get(0);

        // 回填原记录不应污染告警快照
        rec.setCategory(WaterQualityClass.I);
        rec.setExceeded(false);
        assertNull(alert.getTriggerRecord().getCategory());
        assertNull(alert.getTriggerRecord().getExceeded());

        // 待确认不能直接处置
        assertThrows(AlertStateException.class,
                () -> engine.dispose(alert.getAlertId(), disposal(alert.getAlertId())));

        engine.confirm(alert.getAlertId(), "张三");
        assertEquals(AlertStatus.CONFIRMED, alert.getStatus());

        engine.dispose(alert.getAlertId(), disposal(alert.getAlertId()));
        assertEquals(AlertStatus.DISPOSED, alert.getStatus());

        // 已处置不能再次确认或处置
        assertThrows(AlertStateException.class, () -> engine.confirm(alert.getAlertId(), "李四"));
        assertThrows(AlertStateException.class,
                () -> engine.dispose(alert.getAlertId(), disposal(alert.getAlertId())));
    }

    @Test
    void rankingMarksAllTiedEntriesAndPutsNullScoreLast() {
        RankingService rankingService = new RankingServiceImpl();
        List<StationScore> input = List.of(
                new StationScore("ST-04", "四号站", null, null, 0),
                new StationScore("ST-02", "二号站", 90.0, WaterQualityClass.II, 5),
                new StationScore("ST-01", "一号站", 95.0, WaterQualityClass.I, 3),
                new StationScore("ST-03", "三号站", 90.0, WaterQualityClass.II, 10),
                new StationScore("ST-05", "五号站", 80.0, WaterQualityClass.III, 8)
        );

        List<RankingItem> ranked = rankingService.rank(input);
        assertEquals(5, ranked.size());

        assertEquals("ST-01", ranked.get(0).getStationCode());
        assertEquals(1, ranked.get(0).getRank());
        assertFalse(ranked.get(0).isTied());

        // ST-03 样本多排在 ST-02 前，两者并列第 2 且 tied 均为 true
        assertEquals("ST-03", ranked.get(1).getStationCode());
        assertEquals(2, ranked.get(1).getRank());
        assertTrue(ranked.get(1).isTied());

        assertEquals("ST-02", ranked.get(2).getStationCode());
        assertEquals(2, ranked.get(2).getRank());
        assertTrue(ranked.get(2).isTied());

        // 竞赛排名跳号到第 4
        assertEquals("ST-05", ranked.get(3).getStationCode());
        assertEquals(4, ranked.get(3).getRank());
        assertFalse(ranked.get(3).isTied());

        // null 分排最后，不参与并列
        assertEquals("ST-04", ranked.get(4).getStationCode());
        assertEquals(5, ranked.get(4).getRank());
        assertFalse(ranked.get(4).isTied());
    }

    private static WaterQualityRecord record(String stationCode, LocalDateTime time, double ph) {
        return new WaterQualityRecord(stationCode, "DEV-01", time, DataSource.SIM,
                ph, 6.8, 12.0, 0.4, 18.0);
    }

    private static WaterQualityRecord judgedRecord(String stationCode, LocalDateTime time, boolean exceeded) {
        WaterQualityRecord r = record(stationCode, time, exceeded ? 9.3 : 7.2);
        r.setCategory(exceeded ? WaterQualityClass.IV : WaterQualityClass.II);
        r.setExceeded(exceeded);
        r.setScore(exceeded ? 55.0 : 90.0);
        return r;
    }

    private static JudgeResult exceedResult(String stationCode, LocalDateTime time) {
        return new JudgeResult(stationCode, time, JudgeMethod.SINGLE_FACTOR,
                WaterQualityClass.IV, true,
                List.of(new ExceedItem(Indicator.PH, 9.3, 8.5, 0.094, WaterQualityClass.III)),
                58.0, "河道标准", WaterQualityClass.III);
    }

    private static JudgeResult normalResult(String stationCode, LocalDateTime time) {
        return new JudgeResult(stationCode, time, JudgeMethod.SINGLE_FACTOR,
                WaterQualityClass.II, false, List.of(),
                92.0, "河道标准", WaterQualityClass.III);
    }

    private static DisposalRecord disposal(String alertId) {
        return new DisposalRecord("DIS-" + alertId, alertId, "王五",
                "上游排查并加密监测", "污染已消除", LocalDateTime.now());
    }
}

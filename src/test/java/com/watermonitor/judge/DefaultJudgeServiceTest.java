package com.watermonitor.judge;

import com.watermonitor.common.exception.StandardNotConfiguredException;
import com.watermonitor.common.exception.StationNotFoundException;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeMethod;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.WaterBodyType;
import com.watermonitor.common.model.WaterQualityClass;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.judge.standard.DefaultStandards;
import com.watermonitor.judge.standard.InMemoryStandardConfigService;
import com.watermonitor.archive.StationArchiveService;
import com.watermonitor.judge.rule.JudgeTestSupport;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * B2 边界用例：判定服务入口（DefaultJudgeService）。
 *
 * <p>覆盖：方式切换、按水体类型取标准、未注入/未配置异常、setWeights 真正生效的回归
 * （修 bug 前 setWeights 对评分无效）。</p>
 */
class DefaultJudgeServiceTest {

    private DefaultJudgeService service;
    private InMemoryStandardConfigService standards;

    @BeforeEach
    void setUp() {
        standards = new InMemoryStandardConfigService();
        standards.saveStandard(DefaultStandards.forBodyType(WaterBodyType.RIVER));

        service = new DefaultJudgeService();
        service.setStandardConfig(standards);
        service.setStationArchive(new StubStationArchive());
    }

    @Test
    void defaultsToSingleFactorMethod() {
        assertEquals(JudgeMethod.SINGLE_FACTOR, service.getJudgeMethod());
    }

    @Test
    void switchMethodChangesResult() {
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setAmmoniaNitrogen(1.5);

        // 默认单因子 → Ⅳ类 超标
        assertTrue(service.judge(r).isExceeded());

        service.setJudgeMethod(JudgeMethod.WEIGHTED_SCORE);
        assertFalse(service.judge(r).isExceeded());
        assertEquals(JudgeMethod.WEIGHTED_SCORE, service.getJudgeMethod());
    }

    @Test
    void judgeWithExplicitStandardIsPure() {
        var std = DefaultStandards.forBodyType(WaterBodyType.RIVER);
        JudgeResult result = service.judge(
                JudgeTestSupport.cleanRecord(), std, JudgeMethod.SINGLE_FACTOR);
        assertEquals(WaterQualityClass.I, result.getCategory());
    }

    @Test
    void unknownStationThrowsStationNotFound() {
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setStationCode("NOPE");
        assertThrows(StationNotFoundException.class, () -> service.judge(r));
    }

    @Test
    void noStandardConfiguredThrows() {
        InMemoryStandardConfigService empty = new InMemoryStandardConfigService();
        DefaultJudgeService s = new DefaultJudgeService();
        s.setStandardConfig(empty);
        s.setStationArchive(new StubStationArchive());
        assertThrows(StandardNotConfiguredException.class,
                () -> s.judge(JudgeTestSupport.cleanRecord()));
    }

    @Test
    void judgeWithoutInjectionThrowsIllegalState() {
        DefaultJudgeService s = new DefaultJudgeService();
        assertThrows(IllegalStateException.class,
                () -> s.judge(JudgeTestSupport.cleanRecord()));
    }

    @Test
    void setWeightsNowActuallyChangesScore() {
        // 回归：修 bug 前 setWeights 不会影响 WeightedScoreRule 的分数
        WaterQualityRecord r = JudgeTestSupport.cleanRecord();
        r.setAmmoniaNitrogen(1.5);   // 该项 50 分

        JudgeResult equalWeight = service.judge(r, JudgeMethod.WEIGHTED_SCORE);
        assertEquals(90.0, equalWeight.getScore(), 1e-9);

        Map<Indicator, Double> w = new EnumMap<>(Indicator.class);
        for (Indicator i : Indicator.values()) {
            w.put(i, 0.0);
        }
        w.put(Indicator.AMMONIA_NITROGEN, 1.0);
        service.setWeights(w);

        JudgeResult newWeight = service.judge(r, JudgeMethod.WEIGHTED_SCORE);
        assertEquals(50.0, newWeight.getScore(), 1e-9);   // 权重生效了
    }

    @Test
    void setWeightsRejectsBadSum() {
        Map<Indicator, Double> bad = new EnumMap<>(Indicator.class);
        for (Indicator i : Indicator.values()) {
            bad.put(i, 1.0);
        }
        assertThrows(IllegalArgumentException.class, () -> service.setWeights(bad));
    }

    // ---- 极简的 StationArchiveService 桩（只实现 findByCode 需要的行为） ----

    private static final class StubStationArchive implements StationArchiveService {
        @Override
        public WaterStation addStation(WaterStation station) { return station; }
        @Override
        public WaterStation updateStation(WaterStation station) { return station; }
        @Override
        public com.watermonitor.archive.StationDeleteImpact previewDelete(String code) { return null; }
        @Override
        public void deleteStation(String code, boolean cascade) { }
        @Override
        public Optional<WaterStation> findByCode(String stationCode) {
            if ("S001".equals(stationCode)) {
                WaterStation s = new WaterStation();
                s.setStationCode("S001");
                s.setWaterBodyType(WaterBodyType.RIVER);
                return Optional.of(s);
            }
            return Optional.empty();
        }
        @Override
        public List<WaterStation> findAll() { return new ArrayList<>(); }
        @Override
        public boolean exists(String stationCode) { return "S001".equals(stationCode); }
        @Override
        public void addListener(com.watermonitor.archive.ArchiveChangeListener listener) { }
    }
}

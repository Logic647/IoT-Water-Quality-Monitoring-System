package com.watermonitor.presentation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.watermonitor.alert.rank.RankingServiceImpl;
import com.watermonitor.common.model.AlertLevel;
import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.AlertStatus;
import com.watermonitor.common.model.CategoryShare;
import com.watermonitor.common.model.DataSource;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.model.ExceedFactorStatistic;
import com.watermonitor.common.model.ExceedItem;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeMethod;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.ProcessedRecord;
import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.common.model.StationStatistics;
import com.watermonitor.common.model.WaterBodyType;
import com.watermonitor.common.model.WaterQualityClass;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.common.query.RecordQuery;
import com.watermonitor.common.query.StatisticsQuery;
import com.watermonitor.integration.B3CModule;
import com.watermonitor.judge.JudgeService;
import com.watermonitor.judge.standard.IndicatorLimit;
import com.watermonitor.judge.standard.WaterQualityStandard;
import com.watermonitor.presentation.export.CsvExporterImpl;
import com.watermonitor.presentation.query.RecordQueryServiceImpl;
import com.watermonitor.presentation.report.MonthlyReportGeneratorImpl;
import com.watermonitor.presentation.statistics.StatisticsServiceImpl;
import com.watermonitor.presentation.storage.JsonMapperFactory;
import com.watermonitor.presentation.storage.PersistenceServiceImpl;
import com.watermonitor.presentation.storage.SystemSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CStorageQueryStatsReportTest {

    @Test
    void emptyEnumMapJsonDeserializesWithoutException(@TempDir Path tempDir) throws Exception {
        ObjectMapper mapper = JsonMapperFactory.create();

        // 空 ranges 对象
        SamplingDevice device = mapper.readValue(
                "{\"deviceCode\":\"DEV-1\",\"stationCode\":\"ST-1\",\"reportIntervalSeconds\":60,\"ranges\":{}}",
                SamplingDevice.class);
        assertEquals("DEV-1", device.getDeviceCode());
        assertTrue(device.getRanges().isEmpty());

        // 空 classLimits 子对象
        WaterQualityStandard std = mapper.readValue(
                "{\"waterBodyType\":\"RIVER\",\"standardName\":\"测试\",\"evaluationClass\":\"III\",\"classLimits\":{\"I\":{}}}",
                WaterQualityStandard.class);
        assertEquals(WaterBodyType.RIVER, std.getWaterBodyType());
        assertTrue(std.limitsOf(WaterQualityClass.I).isEmpty());

        // 空 indicatorStatistics
        StationStatistics stats = mapper.readValue(
                "{\"stationCode\":\"ST-1\",\"totalCount\":0,\"exceedCount\":0,\"exceedRate\":0.0,\"indicatorStatistics\":{}}",
                StationStatistics.class);
        assertTrue(stats.getIndicatorStatistics().isEmpty());

        // 空目录启动不报错
        PersistenceServiceImpl storage = new PersistenceServiceImpl(tempDir);
        SystemSnapshot empty = storage.loadAll();
        assertTrue(empty.getStations().isEmpty());
        assertTrue(empty.getRecords().isEmpty());
    }

    @Test
    void monthlyReportUsesStrictHalfOpenMonthBoundary(@TempDir Path tempDir) throws Exception {
        LocalDateTime novStart = LocalDateTime.of(2026, 11, 1, 0, 0, 0);
        LocalDateTime novEnd = LocalDateTime.of(2026, 11, 30, 23, 59, 59);
        LocalDateTime decStart = LocalDateTime.of(2026, 12, 1, 0, 0, 0);

        WaterQualityRecord rNovStart = makeRecord("ST-RV-001", novStart, WaterQualityClass.IV, true, 60.0);
        WaterQualityRecord rNovEnd = makeRecord("ST-RV-001", novEnd, WaterQualityClass.II, false, 90.0);
        WaterQualityRecord rDecStart = makeRecord("ST-RV-001", decStart, WaterQualityClass.V, true, 40.0);

        RecordQueryServiceImpl queryService = new RecordQueryServiceImpl(
                new ArrayList<>(List.of(rNovStart, rNovEnd, rDecStart)));
        StatisticsServiceImpl statisticsService = new StatisticsServiceImpl(queryService, code -> "清河站");
        RankingServiceImpl rankingService = new RankingServiceImpl();

        com.watermonitor.alert.AlarmEngineImpl alarmEngine =
                new com.watermonitor.alert.AlarmEngineImpl(new com.watermonitor.alert.ConsecutiveExceedCounterImpl());
        alarmEngine.handle(rNovStart, exceedResult("ST-RV-001", novStart));
        alarmEngine.handle(rDecStart, exceedResult("ST-RV-001", decStart));

        MonthlyReportGeneratorImpl generator = new MonthlyReportGeneratorImpl(
                statisticsService, rankingService, queryService, alarmEngine, code -> "清河站");

        Path novReport = generator.generate(2026, 11, tempDir);
        String novText = Files.readString(novReport, StandardCharsets.UTF_8);
        assertTrue(novText.contains("监测记录：2 条"), "11 月应只含 2 条，不含 12-01 00:00:00：\n" + novText);
        assertTrue(novText.contains("超标记录：1 条"));
        assertTrue(novText.contains("2026-11-01 00:00:00"));
        assertFalse(novText.contains("2026-12-01 00:00:00 |"), "12 月 1 日 00:00 不应落入 11 月报表的记录/告警行");
        assertTrue(novText.contains("排序规则："));

        Path decReport = generator.generate(2026, 12, tempDir);
        String decText = Files.readString(decReport, StandardCharsets.UTF_8);
        assertTrue(decText.contains("监测记录：1 条"));
        assertTrue(decText.contains("2026-12-01 00:00:00"));

        // 空月份正常生成
        Path janReport = generator.generate(2026, 1, tempDir);
        assertTrue(Files.readString(janReport, StandardCharsets.UTF_8).contains("本月无监测数据"));
    }

    @Test
    void statisticsDenominatorsAndCsvEscapingAreAccurate(@TempDir Path tempDir) throws Exception {
        LocalDateTime base = LocalDateTime.of(2026, 11, 28, 10, 0, 0);
        WaterQualityRecord r1 = makeRecord("ST-RV-001", base, WaterQualityClass.IV, true, 60.0);
        r1.setExceedItems(List.of(
                new ExceedItem(Indicator.PH, 9.2, 8.5, 0.08, WaterQualityClass.III),
                new ExceedItem(Indicator.PH, 9.2, 8.5, 0.08, WaterQualityClass.III),
                new ExceedItem(Indicator.AMMONIA_NITROGEN, 2.0, 1.0, 1.0, WaterQualityClass.III)));
        WaterQualityRecord r2 = makeRecord("ST-RV-001", base.plusMinutes(1), WaterQualityClass.II, false, 90.0);
        WaterQualityRecord r3Unjudged = new WaterQualityRecord(
                "ST-RV-001", "DEV-1", base.plusMinutes(2), DataSource.SIM, 7.6, 6.5, 10.0, 0.3, 19.0);

        RecordQueryServiceImpl queryService = new RecordQueryServiceImpl(
                new ArrayList<>(List.of(r1, r2, r3Unjudged)));
        StatisticsServiceImpl statsService = new StatisticsServiceImpl(queryService, code -> "清河, \"1号\"站");

        List<StationStatistics> stationStats = statsService.stationStatistics(new StatisticsQuery());
        assertEquals(1, stationStats.size());
        assertEquals(3, stationStats.get(0).getTotalCount());
        assertEquals(1, stationStats.get(0).getExceedCount());
        assertEquals(1.0 / 3.0, stationStats.get(0).getExceedRate(), 1e-6);

        // 未判定记录不计入类别占比分母
        List<CategoryShare> shares = statsService.categoryShares(new StatisticsQuery());
        assertEquals(6, shares.size());
        assertEquals(0.5, shares.stream().filter(s -> s.getCategory() == WaterQualityClass.II).findFirst().orElseThrow().getRatio(), 1e-6);
        assertEquals(0.5, shares.stream().filter(s -> s.getCategory() == WaterQualityClass.IV).findFirst().orElseThrow().getRatio(), 1e-6);

        // 同一记录重复因子只计一次
        List<ExceedFactorStatistic> factors = statsService.exceedFactorStatistics(new StatisticsQuery());
        assertEquals(1, factors.stream().filter(f -> f.getIndicator() == Indicator.PH).findFirst().orElseThrow().getCount());
        assertEquals(1, factors.stream().filter(f -> f.getIndicator() == Indicator.AMMONIA_NITROGEN).findFirst().orElseThrow().getCount());

        // 评分忽略 null
        assertEquals(75.0, statsService.stationScores(new StatisticsQuery()).get(0).getScore(), 1e-6);
        assertEquals(2, statsService.stationScores(new StatisticsQuery()).get(0).getSampleCount());

        // CSV BOM 与含逗号/双引号字段转义
        Path csv = tempDir.resolve("records.csv");
        new CsvExporterImpl(code -> "清河, \"1号\"站").exportRecords(csv, List.of(r1, r3Unjudged));
        String content = Files.readString(csv, StandardCharsets.UTF_8);
        assertTrue(content.startsWith("\uFEFF"));
        assertTrue(content.contains("\"清河, \"\"1号\"\"站\""));
        assertTrue(content.contains("未判定"));
    }

    @Test
    void b3cModuleFullRoundTripAndPersistenceReload(@TempDir Path tempDir) {
        JudgeService stubJudge = new StubJudgeService();
        B3CModule module = new B3CModule(stubJudge, code -> "测试站-" + code, tempDir);

        SystemSnapshot init = new SystemSnapshot();
        init.setStations(List.of(new WaterStation("ST-RV-001", "清河一号", "上游",
                WaterBodyType.RIVER, "海河", "张三")));
        init.setDevices(List.of(new SamplingDevice("DEV-1", "ST-RV-001", 60)));
        WaterQualityStandard std = new WaterQualityStandard(WaterBodyType.RIVER, "河道标准");
        std.setLimit(WaterQualityClass.III, Indicator.PH, IndicatorLimit.range(6.0, 9.0));
        init.setStandards(List.of(std));
        module.saveAll(init);

        LocalDateTime t = LocalDateTime.of(2026, 11, 28, 12, 0, 0);
        for (int i = 0; i < 3; i++) {
            WaterQualityRecord r = new WaterQualityRecord("ST-RV-001", "DEV-1", t.plusMinutes(i),
                    DataSource.SIM, 9.5, 6.5, 10.0, 0.3, 18.0);
            ProcessedRecord processed = module.process(r);
            module.onProcessed(processed);
        }

        List<AlertRecord> alerts = module.alarmEngine().query(new com.watermonitor.common.query.AlertQuery());
        assertEquals(3, alerts.size());
        AlertRecord severe = alerts.stream().filter(a -> a.getLevel() == AlertLevel.SEVERE).findFirst().orElseThrow();
        module.alarmEngine().confirm(severe.getAlertId(), "值班员");
        module.alarmEngine().dispose(severe.getAlertId(), new DisposalRecord(
                "DIS-001", severe.getAlertId(), "李四", "排查排口", "已封堵", t.plusMinutes(10)));

        // 重启后全部恢复
        B3CModule reloaded = new B3CModule(stubJudge, code -> "测试站-" + code, tempDir);
        SystemSnapshot loaded = reloaded.load();
        assertEquals(1, loaded.getStations().size());
        assertEquals(1, loaded.getDevices().size());
        assertEquals(1, loaded.getStandards().size());
        assertEquals(3, reloaded.recordQueryService().query(new RecordQuery()).size());
        AlertRecord reloadedSevere = reloaded.alarmEngine().findById(severe.getAlertId()).orElseThrow();
        assertEquals(AlertStatus.DISPOSED, reloadedSevere.getStatus());
        assertEquals("已封堵", reloadedSevere.getDisposal().getConclusion());
    }

    private static WaterQualityRecord makeRecord(String station, LocalDateTime time,
                                                 WaterQualityClass cls, boolean exceeded, Double score) {
        WaterQualityRecord r = new WaterQualityRecord(station, "DEV-1", time, DataSource.SIM,
                exceeded ? 9.2 : 7.2, 6.8, 12.0, 0.4, 18.0);
        r.setCategory(cls);
        r.setExceeded(exceeded);
        r.setScore(score);
        return r;
    }

    private static JudgeResult exceedResult(String station, LocalDateTime time) {
        return new JudgeResult(station, time, JudgeMethod.SINGLE_FACTOR,
                WaterQualityClass.IV, true,
                List.of(new ExceedItem(Indicator.PH, 9.2, 8.5, 0.08, WaterQualityClass.III)),
                60.0, "河道标准", WaterQualityClass.III);
    }

    private static final class StubJudgeService implements JudgeService {
        private JudgeMethod method = JudgeMethod.SINGLE_FACTOR;
        private Map<Indicator, Double> weights = new EnumMap<>(Indicator.class);

        @Override
        public JudgeResult judge(WaterQualityRecord record) {
            boolean exceeded = record.getPh() > 9.0;
            return new JudgeResult(record.getStationCode(), record.getCollectTime(), method,
                    exceeded ? WaterQualityClass.IV : WaterQualityClass.II,
                    exceeded,
                    exceeded ? List.of(new ExceedItem(Indicator.PH, record.getPh(), 9.0, 0.05, WaterQualityClass.III)) : List.of(),
                    exceeded ? 55.0 : 92.0, "桩标准", WaterQualityClass.III);
        }

        @Override
        public JudgeResult judge(WaterQualityRecord record, JudgeMethod method) {
            return judge(record);
        }

        @Override
        public JudgeResult judge(WaterQualityRecord record, WaterQualityStandard standard, JudgeMethod method) {
            return judge(record);
        }

        @Override
        public JudgeMethod getJudgeMethod() {
            return method;
        }

        @Override
        public void setJudgeMethod(JudgeMethod method) {
            this.method = method;
        }

        @Override
        public Map<Indicator, Double> getWeights() {
            return weights;
        }

        @Override
        public void setWeights(Map<Indicator, Double> weights) {
            this.weights = weights;
        }
    }
}

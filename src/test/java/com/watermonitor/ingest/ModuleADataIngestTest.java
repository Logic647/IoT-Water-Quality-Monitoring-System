package com.watermonitor.ingest;

import com.watermonitor.common.model.AlertLevel;
import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.DataSource;
import com.watermonitor.common.model.ExceedItem;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeMethod;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.StationOnlineStatus;
import com.watermonitor.common.model.WaterQualityClass;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.common.parse.ParseStatus;
import com.watermonitor.common.query.AlertQuery;
import com.watermonitor.common.query.RecordQuery;
import com.watermonitor.ingest.manual.ManualEntryRequest;
import com.watermonitor.ingest.monitor.OnlineMonitorImpl;
import com.watermonitor.ingest.parse.MessageParserImpl;
import com.watermonitor.ingest.simulate.SensorSimulatorImpl;
import com.watermonitor.ingest.simulate.SimulationScenario;
import com.watermonitor.ingest.simulate.SimulationStationConfig;
import com.watermonitor.integration.B3CModule;
import com.watermonitor.judge.JudgeService;
import com.watermonitor.judge.standard.WaterQualityStandard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleADataIngestTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    @Test
    void parserCoversAllErrorWarnAndDedupCodes() {
        MessageParserImpl parser = new MessageParserImpl();
        Clock fixed = Clock.fixed(Instant.parse("2026-11-28T06:10:00Z"), SHANGHAI); // 14:10:00+08
        parser.setClock(fixed);
        parser.setStationValidator(code -> code.startsWith("ST-RV-"));

        // E01 非法 JSON / 空载荷
        assertIssue(parser.parse("water/ST-RV-001/quality", ""), ParseStatus.REJECTED, "E01");
        assertIssue(parser.parse("water/ST-RV-001/quality", "{bad"), ParseStatus.REJECTED, "E01");

        // E02 缺少必填指标
        String missingAmmonia = """
                {"stationCode":"ST-RV-001","collectTime":"2026-11-28 14:09:32","data":{
                  "ph":7.1,"dissolvedOxygen":6.2,"turbidity":15.0,"waterTemperature":19.2}}""";
        assertIssue(parser.parse("water/ST-RV-001/quality", missingAmmonia), ParseStatus.REJECTED, "E02");

        // E03 指标非数值
        String stringPh = """
                {"stationCode":"ST-RV-001","collectTime":"2026-11-28 14:09:32","data":{
                  "ph":"7.1","dissolvedOxygen":6.2,"turbidity":15.0,"ammoniaNitrogen":0.4,"waterTemperature":19.2}}""";
        assertIssue(parser.parse("water/ST-RV-001/quality", stringPh), ParseStatus.REJECTED, "E03");

        // E04 超出物理量程
        String badRange = """
                {"stationCode":"ST-RV-001","collectTime":"2026-11-28 14:09:32","data":{
                  "ph":16.2,"dissolvedOxygen":6.2,"turbidity":15.0,"ammoniaNitrogen":0.4,"waterTemperature":19.2}}""";
        assertIssue(parser.parse("water/ST-RV-001/quality", badRange), ParseStatus.REJECTED, "E04");

        // E05 Topic 与报文站号不一致
        String validBody = """
                {"stationCode":"ST-RV-001","collectTime":"2026-11-28 14:09:32","source":"SIM","data":{
                  "ph":0.0,"dissolvedOxygen":20.0,"turbidity":0.0,"ammoniaNitrogen":0.0,"waterTemperature":-5.0}}""";
        assertIssue(parser.parse("water/ST-RV-999/quality", validBody), ParseStatus.REJECTED, "E05");

        // E06 时间格式错误
        String badTime = """
                {"stationCode":"ST-RV-001","collectTime":"2026/11/28 14:09","data":{
                  "ph":7.1,"dissolvedOxygen":6.2,"turbidity":15.0,"ammoniaNitrogen":0.4,"waterTemperature":19.2}}""";
        assertIssue(parser.parse("water/ST-RV-001/quality", badTime), ParseStatus.REJECTED, "E06");

        // E07 未登记站点
        String unknownStation = """
                {"stationCode":"ST-XX-001","collectTime":"2026-11-28 14:09:32","data":{
                  "ph":7.1,"dissolvedOxygen":6.2,"turbidity":15.0,"ammoniaNitrogen":0.4,"waterTemperature":19.2}}""";
        assertIssue(parser.parse("water/ST-XX-001/quality", unknownStation), ParseStatus.REJECTED, "E07");

        // 合法物理边界值（pH=0, DO=20, 水温=-5）应当通过
        ParseResult ok = parser.parse("water/ST-RV-001/quality", validBody);
        assertEquals(ParseStatus.ACCEPTED, ok.getStatus());
        assertNotNull(ok.getRecord());
        assertEquals(DataSource.SIM, ok.getRecord().getSource());

        // D01 同站同时刻去重
        assertIssue(parser.parse("water/ST-RV-001/quality", validBody), ParseStatus.DUPLICATE, "D01");

        // W01 未来超前 >5 分钟 + W03 未知字段与旧版 DEMO 兼容
        String futureAndExtra = """
                {"stationCode":"ST-RV-001","collectTime":"2026-11-28 14:20:00","source":"DEMO","battery":98,"data":{
                  "ph":7.2,"dissolvedOxygen":6.8,"turbidity":12.0,"ammoniaNitrogen":0.4,"waterTemperature":18.0,"extra":1}}""";
        ParseResult warnResult = parser.parse("water/ST-RV-001/quality", futureAndExtra);
        assertEquals(ParseStatus.ACCEPTED_WITH_WARNING, warnResult.getStatus());
        assertEquals(DataSource.SIM, warnResult.getRecord().getSource());
        assertTrue(warnResult.getIssues().stream().anyMatch(i -> "W01".equals(i.getCode())));
        assertTrue(warnResult.getIssues().stream().anyMatch(i -> "W03".equals(i.getCode())));

        // W02 7 天前历史补传
        String oldData = """
                {"stationCode":"ST-RV-001","collectTime":"2026-11-15 10:00:00","data":{
                  "ph":7.2,"dissolvedOxygen":6.8,"turbidity":12.0,"ammoniaNitrogen":0.4,"waterTemperature":18.0}}""";
        assertIssue(parser.parse("water/ST-RV-001/quality", oldData), ParseStatus.ACCEPTED_WITH_WARNING, "W02");
    }

    @Test
    void onlineMonitorDetectsOfflinePinsFirstAndRecovers() {
        OnlineMonitorImpl monitor = new OnlineMonitorImpl(60);
        Instant t0 = Instant.parse("2026-11-28T06:00:00Z"); // 14:00:00+08
        monitor.setClock(Clock.fixed(t0, SHANGHAI));

        List<StationOnlineStatus> events = new ArrayList<>();
        monitor.addListener(events::add);

        monitor.registerStation("ST-RV-001", "河道1号", 60);
        monitor.registerStation("ST-LK-002", "湖泊2号", 60);

        monitor.onRecord(new WaterQualityRecord("ST-RV-001", "DEV-1",
                LocalDateTime.of(2026, 11, 28, 14, 0, 0), DataSource.SIM, 7.2, 6.8, 12, 0.4, 18));
        monitor.onRecord(new WaterQualityRecord("ST-LK-002", "DEV-2",
                LocalDateTime.of(2026, 11, 28, 14, 0, 0), DataSource.SIM, 7.5, 6.5, 18, 0.5, 20));
        assertTrue(monitor.getStatus("ST-RV-001").orElseThrow().isOnline());
        assertTrue(monitor.getStatus("ST-LK-002").orElseThrow().isOnline());

        // 121 秒后（> 2×60s）ST-LK-002 未再上报，只有 ST-RV-001 在 14:01:30 有上报
        monitor.setClock(Clock.fixed(t0.plusSeconds(121), SHANGHAI));
        monitor.onRecord(new WaterQualityRecord("ST-RV-001", "DEV-1",
                LocalDateTime.of(2026, 11, 28, 14, 1, 30), DataSource.SIM, 7.2, 6.8, 12, 0.4, 18));
        monitor.refresh();

        List<StationOnlineStatus> list = monitor.listStatuses();
        assertEquals("ST-LK-002", list.get(0).getStationCode());
        assertFalse(list.get(0).isOnline(), "离线站点必须置顶");
        assertEquals("ST-RV-001", list.get(1).getStationCode());
        assertTrue(list.get(1).isOnline());

        // 恢复上报后自动回正
        monitor.onRecord(new WaterQualityRecord("ST-LK-002", "DEV-2",
                LocalDateTime.of(2026, 11, 28, 14, 2, 1), DataSource.SIM, 7.5, 6.5, 18, 0.5, 20));
        assertTrue(monitor.getStatus("ST-LK-002").orElseThrow().isOnline());
        assertTrue(events.size() >= 4);
    }

    @Test
    void simulatorLoopbackAndManualEntryEndToEndWithB3C(@TempDir Path tempDir) {
        MessageParserImpl parser = new MessageParserImpl();
        OnlineMonitorImpl monitor = new OnlineMonitorImpl(60);
        SensorSimulatorImpl simulator = new SensorSimulatorImpl();
        DataIngestServiceImpl ingest = new DataIngestServiceImpl(parser, null, monitor, simulator, true);

        B3CModule b3c = new B3CModule(new ThresholdStubJudge(), code -> "站点-" + code, tempDir);
        ingest.setRecordProcessor(b3c);
        ingest.addProcessedListener(b3c);
        ingest.start();

        try {
            // 1. 模拟器连续超标场景：发布 4 次（3 超 + 1 正常恢复）
            simulator.addStation(new SimulationStationConfig(
                    "ST-RV-001", "DEV-RV-001-01", 60, SimulationScenario.CONTINUOUS_EXCEED));
            for (int i = 0; i < 4; i++) {
                simulator.publishOnce("ST-RV-001");
            }
            assertEquals(4, b3c.recordQueryService().query(new RecordQuery()).size());
            List<AlertRecord> alerts = b3c.alarmEngine().query(new AlertQuery());
            assertEquals(3, alerts.size());
            assertTrue(alerts.stream().anyMatch(a -> a.getLevel() == AlertLevel.SEVERE));
            assertEquals(0, b3c.consecutiveExceedCounter().currentCount("ST-RV-001"));

            // 2. 模拟器超量程场景：触发 E04，不入记录库但进异常日志
            simulator.setScenario("ST-RV-001", SimulationScenario.OUT_OF_RANGE);
            simulator.publishOnce("ST-RV-001");
            assertEquals(4, b3c.recordQueryService().query(new RecordQuery()).size());
            assertTrue(ingest.listRecentIssues().stream().anyMatch(i -> "E04".equals(i.getCode())));

            // 3. 手动录入走统一管道：超量程 pH=16.2 返回 REJECTED + E04
            ManualEntryRequest badManual = new ManualEntryRequest(
                    "ST-RV-001", "DEV-RV-001-01", LocalDateTime.now().withNano(0),
                    16.2, 6.8, 12.0, 0.4, 18.0);
            ParseResult rejected = ingest.submitManual(badManual);
            assertEquals(ParseStatus.REJECTED, rejected.getStatus());
            assertNull(rejected.getRecord());
            assertTrue(rejected.getIssues().stream().anyMatch(i -> "E04".equals(i.getCode())));

            // 4. 手动录入合法数据成功入库
            ManualEntryRequest okManual = new ManualEntryRequest(
                    "ST-RV-001", "DEV-RV-001-01", LocalDateTime.now().plusMinutes(1).withNano(0),
                    7.2, 7.1, 10.0, 0.35, 18.5);
            ParseResult accepted = ingest.submitManual(okManual);
            assertTrue(accepted.isAccepted());
            assertEquals(5, b3c.recordQueryService().query(new RecordQuery()).size());
        } finally {
            ingest.stop();
        }
    }

    private static void assertIssue(ParseResult result, ParseStatus expectedStatus, String expectedCode) {
        assertEquals(expectedStatus, result.getStatus(), "issues=" + result.getIssues());
        assertTrue(result.getIssues().stream().anyMatch(i -> expectedCode.equals(i.getCode())),
                "期望问题码 " + expectedCode + "，实际=" + result.getIssues());
    }

    private static final class ThresholdStubJudge implements JudgeService {
        private JudgeMethod method = JudgeMethod.SINGLE_FACTOR;
        private Map<Indicator, Double> weights = new EnumMap<>(Indicator.class);

        @Override
        public JudgeResult judge(WaterQualityRecord record) {
            boolean exceeded = record.getPh() > 9.0 || record.getPh() < 6.0 || record.getAmmoniaNitrogen() > 1.0;
            List<ExceedItem> items = new ArrayList<>();
            if (record.getPh() > 9.0) {
                items.add(new ExceedItem(Indicator.PH, record.getPh(), 9.0, (record.getPh() - 9.0) / 9.0, WaterQualityClass.III));
            }
            if (record.getAmmoniaNitrogen() > 1.0) {
                items.add(new ExceedItem(Indicator.AMMONIA_NITROGEN, record.getAmmoniaNitrogen(), 1.0,
                        record.getAmmoniaNitrogen() - 1.0, WaterQualityClass.III));
            }
            return new JudgeResult(record.getStationCode(), record.getCollectTime(), method,
                    exceeded ? WaterQualityClass.IV : WaterQualityClass.II,
                    exceeded, items, exceeded ? 58.0 : 91.0, "联调桩标准", WaterQualityClass.III);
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

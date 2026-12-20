package com.watermonitor.presentation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.ingest.DataIngestServiceImpl;
import com.watermonitor.ingest.monitor.OnlineMonitorImpl;
import com.watermonitor.ingest.parse.MessageParserImpl;
import com.watermonitor.ingest.simulate.SensorSimulatorImpl;
import com.watermonitor.ingest.simulate.SimulationScenario;
import com.watermonitor.ingest.simulate.SimulationStationConfig;
import com.watermonitor.integration.B3CModule;
import com.watermonitor.integration.LocalDemoAdapters;
import com.watermonitor.presentation.storage.JsonMapperFactory;
import com.watermonitor.presentation.web.WebDashboardServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebDashboardServerTest {

    @Test
    void restApiCoversIngestManualAlertsExportAndMonthlyReport(@TempDir Path tempDir) throws Exception {
        LocalDemoAdapters.DemoStationArchive archive = new LocalDemoAdapters.DemoStationArchive();
        archive.restore(LocalDemoAdapters.defaultStations());
        LocalDemoAdapters.DemoJudgeAdapter judge =
                new LocalDemoAdapters.DemoJudgeAdapter(archive, LocalDemoAdapters.defaultStandards());
        B3CModule b3c = new B3CModule(judge,
                code -> archive.findByCode(code).map(WaterStation::getStationName).orElse(code),
                tempDir);
        b3c.load();

        MessageParserImpl parser = new MessageParserImpl();
        parser.setStationValidator(archive::exists);
        OnlineMonitorImpl monitor = new OnlineMonitorImpl(60);
        for (WaterStation s : archive.findAll()) {
            monitor.registerStation(s.getStationCode(), s.getStationName(), 60);
        }
        SensorSimulatorImpl sim = new SensorSimulatorImpl();
        for (WaterStation s : archive.findAll()) {
            sim.addStation(new SimulationStationConfig(
                    s.getStationCode(), "DEV-" + s.getStationCode().substring(3) + "-01",
                    60, SimulationScenario.NORMAL));
        }
        DataIngestServiceImpl ingest = new DataIngestServiceImpl(parser, null, monitor, sim, true);
        ingest.setRecordProcessor(b3c);
        ingest.addProcessedListener(b3c);
        ingest.start();

        WebDashboardServer server = new WebDashboardServer(0, Path.of("web"), b3c, archive, ingest);
        server.start();

        HttpClient client = HttpClient.newHttpClient();
        ObjectMapper mapper = JsonMapperFactory.create();
        String base = "http://127.0.0.1:" + server.getPort();

        try {
            // 1. 静态首页
            HttpResponse<String> html = client.send(
                    HttpRequest.newBuilder(URI.create(base + "/")).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertEquals(200, html.statusCode());
            assertTrue(html.body().contains("物联网水质监测系统"));

            // 2. 切换场景并触发连续 3 条超标 -> 验证严重告警生成
            post(client, base + "/api/simulator/scenario",
                    "{\"stationCode\":\"ST-RV-001\",\"scenario\":\"CONTINUOUS_EXCEED\"}");
            for (int i = 0; i < 3; i++) {
                HttpResponse<String> pub = post(client, base + "/api/simulator/publish-once",
                        "{\"stationCode\":\"ST-RV-001\"}");
                assertEquals(200, pub.statusCode());
            }

            // 3. 手动录入超量程 -> 422 且含 E04 并进入异常日志
            HttpResponse<String> badManual = post(client, base + "/api/manual",
                    "{\"stationCode\":\"ST-RV-001\",\"collectTime\":\"2026-12-20 10:00:00\","
                            + "\"ph\":16.2,\"dissolvedOxygen\":6.5,\"turbidity\":12.0,"
                            + "\"ammoniaNitrogen\":0.4,\"waterTemperature\":18.0}");
            assertEquals(422, badManual.statusCode());
            assertTrue(badManual.body().contains("E04"));

            HttpResponse<String> issues = client.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/parse-issues")).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertEquals(200, issues.statusCode());
            assertTrue(issues.body().contains("E04"));

            // 4. 告警查询、非法直接处置被拒(400)、确认 -> 处置闭环
            HttpResponse<String> alertsRes = client.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/alerts?level=SEVERE")).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertEquals(200, alertsRes.statusCode());
            JsonNode alerts = mapper.readTree(alertsRes.body());
            assertEquals(1, alerts.size());
            String severeId = alerts.get(0).get("alertId").asText();

            HttpResponse<String> illegalDispose = post(client, base + "/api/alerts/" + severeId + "/dispose",
                    "{\"disposalPerson\":\"张三\",\"measures\":\"排查\",\"conclusion\":\"完成\"}");
            assertEquals(400, illegalDispose.statusCode());

            assertEquals(200, post(client, base + "/api/alerts/" + severeId + "/confirm",
                    "{\"operator\":\"值班员\"}").statusCode());
            HttpResponse<String> disposed = post(client, base + "/api/alerts/" + severeId + "/dispose",
                    "{\"disposalPerson\":\"张三\",\"measures\":\"封堵排口\",\"conclusion\":\"水质恢复\"}");
            assertEquals(200, disposed.statusCode());
            assertTrue(disposed.body().contains("DISPOSED"));

            // 5. 切换判定方式
            HttpResponse<String> methodRes = post(client, base + "/api/judge/method",
                    "{\"method\":\"WEIGHTED_SCORE\"}");
            assertEquals(200, methodRes.statusCode());
            assertTrue(methodRes.body().contains("WEIGHTED_SCORE"));

            // 6. CSV 导出与月报生成
            HttpResponse<String> csv = client.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/export/records.csv")).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertEquals(200, csv.statusCode());
            assertTrue(csv.body().startsWith("\uFEFF"));
            assertTrue(csv.body().contains("ST-RV-001"));

            LocalDate today = LocalDate.now();
            HttpResponse<String> report = post(client, base + "/api/reports/monthly",
                    "{\"year\":" + today.getYear() + ",\"month\":" + today.getMonthValue() + "}");
            assertEquals(200, report.statusCode());
            assertTrue(report.body().contains("水质监测月报"));
        } finally {
            server.stop();
            ingest.stop();
        }
    }

    private static HttpResponse<String> post(HttpClient client, String url, String json) throws Exception {
        return client.send(
                HttpRequest.newBuilder(URI.create(url))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                        .build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}

package com.watermonitor.presentation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.ingest.DataIngestServiceImpl;
import com.watermonitor.ingest.monitor.OnlineMonitorImpl;
import com.watermonitor.ingest.parse.MessageParserImpl;
import com.watermonitor.integration.B3CModule;
import com.watermonitor.integration.LocalDemoAdapters;
import com.watermonitor.presentation.storage.JsonMapperFactory;
import com.watermonitor.presentation.web.PortalApiServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static org.junit.jupiter.api.Assertions.*;

class PortalApiServerTest {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final ObjectMapper mapper = JsonMapperFactory.create();

    @Test
    void pureBusinessPortalHandlesIngestAlertsDetailStandardsAndMonthlyReport(@TempDir Path tempDir) throws Exception {
        Path staticDir = tempDir.resolve("dist");
        Files.createDirectories(staticDir);
        Files.writeString(staticDir.resolve("index.html"), "<!doctype html><div id='root'></div>", StandardCharsets.UTF_8);

        LocalDemoAdapters.DemoStationArchive archive = new LocalDemoAdapters.DemoStationArchive();
        archive.restore(LocalDemoAdapters.defaultStations());
        LocalDemoAdapters.DemoJudgeAdapter judge =
                new LocalDemoAdapters.DemoJudgeAdapter(archive, LocalDemoAdapters.defaultStandards());
        B3CModule module = new B3CModule(
                judge,
                code -> archive.findByCode(code).map(WaterStation::getStationName).orElse(code),
                tempDir.resolve("data"));
        module.load();

        MessageParserImpl parser = new MessageParserImpl();
        parser.setStationValidator(archive::exists);
        OnlineMonitorImpl monitor = new OnlineMonitorImpl(60);
        archive.findAll().forEach(s -> monitor.registerStation(s.getStationCode(), s.getStationName(), 60));

        // 严格无模拟器模式（simulator = null）
        DataIngestServiceImpl ingest = new DataIngestServiceImpl(parser, null, monitor, null, false);
        ingest.setRecordProcessor(module);
        ingest.addProcessedListener(module);
        ingest.start();

        PortalApiServer server = new PortalApiServer(0, staticDir, module, archive, ingest);
        server.start();
        HttpClient http = HttpClient.newHttpClient();
        String base = "http://127.0.0.1:" + server.getPort();

        try {
            // 1. 确认不存在任何模拟器路由（与独立模拟后台彻底解耦）
            HttpResponse<String> simResp = http.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/simulator")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(404, simResp.statusCode());

            // 2. 模拟独立发数后台通过 /api/ingest/message 推送 3 条连续超标报文（应生成 3 条告警，第 3 条升级为 SEVERE）
            LocalDateTime now = LocalDateTime.now().withNano(0);
            for (int i = 0; i < 3; i++) {
                String payload = """
                        {"msgId":"m-%d","version":"1.0","stationCode":"ST-RV-001","deviceCode":"DEV-RV-001-01",
                         "collectTime":"%s","source":"SIM",
                         "data":{"ph":9.6,"dissolvedOxygen":2.1,"turbidity":28.0,"ammoniaNitrogen":2.4,"waterTemperature":22.0}}
                        """.formatted(i, FMT.format(now.plusSeconds(i)));
                String envelope = mapper.writeValueAsString(java.util.Map.of(
                        "topic", "water/ST-RV-001/quality",
                        "payload", payload));
                HttpResponse<String> r = http.send(
                        HttpRequest.newBuilder(URI.create(base + "/api/ingest/message"))
                                .header("Content-Type", "application/json")
                                .POST(HttpRequest.BodyPublishers.ofString(envelope))
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
                assertEquals(200, r.statusCode());
            }

            // 3. 推送一条 E04 非法超量程报文 -> 返回 422 且记入 /api/parse-issues
            String badPayload = """
                    {"msgId":"m-bad","version":"1.0","stationCode":"ST-RV-001","deviceCode":"DEV-RV-001-01",
                     "collectTime":"%s","source":"SIM",
                     "data":{"ph":16.2,"dissolvedOxygen":7.0,"turbidity":5.0,"ammoniaNitrogen":0.3,"waterTemperature":20.0}}
                    """.formatted(FMT.format(now.plusSeconds(5)));
            HttpResponse<String> badResp = http.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/ingest/message"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(
                                    java.util.Map.of("topic", "water/ST-RV-001/quality", "payload", badPayload))))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(422, badResp.statusCode());

            // 4. 校验 /api/overview、/api/stations/ST-RV-001/detail、/api/standards、/api/alerts 闭环
            JsonNode overview = mapper.readTree(http.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/overview")).GET().build(),
                    HttpResponse.BodyHandlers.ofString()).body());
            assertEquals(3, overview.get("recordTotal").asInt());
            assertEquals(3, overview.get("activeAlertCount").asInt());
            assertEquals(1, overview.get("severeActiveAlertCount").asInt());
            assertEquals(1, overview.get("parseIssueCount").asInt());

            JsonNode detail = mapper.readTree(http.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/stations/ST-RV-001/detail")).GET().build(),
                    HttpResponse.BodyHandlers.ofString()).body());
            assertEquals("ST-RV-001", detail.get("station").get("stationCode").asText());
            assertEquals(3, detail.get("trend").size());

            JsonNode standards = mapper.readTree(http.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/standards")).GET().build(),
                    HttpResponse.BodyHandlers.ofString()).body());
            assertEquals(4, standards.size());

            JsonNode alerts = mapper.readTree(http.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/alerts")).GET().build(),
                    HttpResponse.BodyHandlers.ofString()).body());
            String alertId = alerts.get(0).get("alertId").asText();
            HttpResponse<String> conf = http.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/alerts/" + alertId + "/confirm"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{\"operator\":\"值班员A\"}"))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, conf.statusCode());

            // 5. 生成月报 + 导出 CSV
            HttpResponse<String> report = http.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/reports/monthly"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(
                                    "{\"year\":" + now.getYear() + ",\"month\":" + now.getMonthValue() + "}"))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, report.statusCode());
            assertTrue(mapper.readTree(report.body()).get("markdown").asText().contains("水质监测月报"));

            HttpResponse<String> csv = http.send(
                    HttpRequest.newBuilder(URI.create(base + "/api/export/ranking.csv")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, csv.statusCode());
            assertTrue(csv.body().contains("ST-RV-001"));
        } finally {
            server.stop();
            ingest.stop();
        }
    }
}

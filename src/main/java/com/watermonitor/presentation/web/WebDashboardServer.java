package com.watermonitor.presentation.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.watermonitor.alert.rank.ScoreRankingComparator;
import com.watermonitor.archive.StationArchiveService;
import com.watermonitor.common.event.AlertListener;
import com.watermonitor.common.exception.AlertNotFoundException;
import com.watermonitor.common.exception.AlertStateException;
import com.watermonitor.common.model.AlertLevel;
import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.AlertStatus;
import com.watermonitor.common.model.DataSource;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeMethod;
import com.watermonitor.common.model.RankingItem;
import com.watermonitor.common.model.StationOnlineStatus;
import com.watermonitor.common.model.StationStatistics;
import com.watermonitor.common.model.WaterQualityClass;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.common.parse.ParseIssue;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.common.query.AlertQuery;
import com.watermonitor.common.query.RecordQuery;
import com.watermonitor.common.query.StatisticsQuery;
import com.watermonitor.ingest.DataIngestService;
import com.watermonitor.ingest.DataIngestServiceImpl;
import com.watermonitor.ingest.manual.ManualEntryRequest;
import com.watermonitor.ingest.simulate.SimulationScenario;
import com.watermonitor.integration.B3CModule;
import com.watermonitor.integration.LocalDemoAdapters;
import com.watermonitor.judge.standard.IndicatorLimit;
import com.watermonitor.judge.standard.WaterQualityStandard;
import com.watermonitor.presentation.storage.JsonMapperFactory;
import com.watermonitor.presentation.storage.StorageLayout;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * 成员 C 实用 Web 前端服务：基于 JDK 内置 {@link HttpServer} 提供 REST API + SSE 实时推送 + 静态页面托管。
 *
 * <p>零外部 Web 框架依赖，直接复用 A（{@link DataIngestService}）、B3/C（{@link B3CModule}）与
 * 档案接口（{@link StationArchiveService}），浏览器打开即用。</p>
 */
public final class WebDashboardServer {

    private final int port;
    private final Path webRoot;
    private final B3CModule module;
    private final StationArchiveService stationArchive;
    private final DataIngestService ingest;
    private final ObjectMapper mapper = JsonMapperFactory.create();
    private final List<OutputStream> sseClients = new CopyOnWriteArrayList<>();

    private HttpServer server;

    public WebDashboardServer(int port,
                              Path webRoot,
                              B3CModule module,
                              StationArchiveService stationArchive,
                              DataIngestService ingest) {
        this.port = port;
        this.webRoot = Objects.requireNonNull(webRoot, "webRoot 不能为空").toAbsolutePath().normalize();
        this.module = Objects.requireNonNull(module, "module 不能为空");
        this.stationArchive = stationArchive;
        this.ingest = Objects.requireNonNull(ingest, "ingest 不能为空");
        bindRealtimeEvents();
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "water-web-http");
            t.setDaemon(true);
            return t;
        }));

        server.createContext("/api/overview", this::handleOverview);
        server.createContext("/api/stations", this::handleStations);
        server.createContext("/api/records", this::handleRecords);
        server.createContext("/api/statistics", this::handleStatistics);
        server.createContext("/api/alerts", this::handleAlerts);
        server.createContext("/api/manual", this::handleManualEntry);
        server.createContext("/api/parse-issues", this::handleParseIssues);
        server.createContext("/api/simulator", this::handleSimulator);
        server.createContext("/api/judge/method", this::handleJudgeMethod);
        server.createContext("/api/export/", this::handleExport);
        server.createContext("/api/reports/monthly", this::handleMonthlyReport);
        server.createContext("/api/events", this::handleSse);
        server.createContext("/", this::handleStatic);

        server.start();
    }

    public void stop() {
        for (OutputStream out : sseClients) {
            try {
                out.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
        sseClients.clear();
        if (server != null) {
            server.stop(1);
            server = null;
        }
    }

    public int getPort() {
        return server == null ? port : server.getAddress().getPort();
    }

    private void bindRealtimeEvents() {
        module.addProcessedListener(processed -> broadcast("record", Map.of(
                "stationCode", processed.getRecord().getStationCode(),
                "collectTime", StorageLayout.DATE_TIME_FORMATTER.format(processed.getRecord().getCollectTime()),
                "exceeded", Boolean.TRUE.equals(processed.getRecord().getExceeded()))));

        module.alarmEngine().addListener(new AlertListener() {
            @Override
            public void onAlertCreated(AlertRecord alert) {
                broadcast("alert", Map.of("alertId", alert.getAlertId(), "action", "created"));
            }

            @Override
            public void onAlertUpdated(AlertRecord alert) {
                broadcast("alert", Map.of("alertId", alert.getAlertId(), "action", "updated"));
            }
        });

        ingest.getOnlineMonitor().addListener(status -> broadcast("online", Map.of(
                "stationCode", status.getStationCode(),
                "online", status.isOnline())));

        ingest.addParseIssueListener(issue -> broadcast("issue", Map.of(
                "code", issue.getCode() == null ? "" : issue.getCode(),
                "level", issue.getLevel() == null ? "" : issue.getLevel().name())));
    }

    // ---------------------------------------------------------------------
    // REST 接口
    // ---------------------------------------------------------------------

    private void handleOverview(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        List<StationOnlineStatus> statuses = ingest.getOnlineMonitor().listStatuses();
        long onlineCount = statuses.stream().filter(StationOnlineStatus::isOnline).count();
        long offlineCount = statuses.size() - onlineCount;

        List<WaterQualityRecord> allRecords = module.recordQueryService().query(new RecordQuery());
        long exceedCount = allRecords.stream().filter(r -> Boolean.TRUE.equals(r.getExceeded())).count();

        List<AlertRecord> allAlerts = module.alarmEngine().query(new AlertQuery());
        long pendingAlerts = allAlerts.stream().filter(a -> a.getStatus() == AlertStatus.PENDING_CONFIRM).count();
        long confirmedAlerts = allAlerts.stream().filter(a -> a.getStatus() == AlertStatus.CONFIRMED).count();
        long severeActiveAlerts = allAlerts.stream()
                .filter(AlertRecord::isActive)
                .filter(a -> a.getLevel() == AlertLevel.SEVERE)
                .count();

        List<ParseIssue> issues = ingest instanceof DataIngestServiceImpl impl
                ? impl.listRecentIssues() : List.of();
        String mqttStatus = ingest instanceof DataIngestServiceImpl impl
                ? impl.getMqttStatusMessage() : (ingest.isMqttConnected() ? "已连接" : "未连接");
        boolean loopback = ingest instanceof DataIngestServiceImpl impl && impl.isLocalLoopbackEnabled();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("stationTotal", statuses.size());
        body.put("onlineCount", onlineCount);
        body.put("offlineCount", offlineCount);
        body.put("recordTotal", allRecords.size());
        body.put("exceedTotal", exceedCount);
        body.put("exceedRate", allRecords.isEmpty() ? 0.0 : (double) exceedCount / allRecords.size());
        body.put("alertTotal", allAlerts.size());
        body.put("pendingAlertCount", pendingAlerts);
        body.put("confirmedAlertCount", confirmedAlerts);
        body.put("severeActiveAlertCount", severeActiveAlerts);
        body.put("parseIssueCount", issues.size());
        body.put("mqttConnected", ingest.isMqttConnected());
        body.put("mqttStatus", mqttStatus);
        body.put("localLoopback", loopback);
        body.put("simulatorRunning", ingest.getSimulator().isRunning());
        body.put("judgeMethod", module.judgeService().getJudgeMethod().name());
        body.put("judgeMethodLabel", module.judgeService().getJudgeMethod().getDisplayName());
        body.put("rankingRule", ScoreRankingComparator.RULE_DESCRIPTION);
        sendJson(ex, 200, body);
    }

    private void handleStations(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        Map<String, WaterStation> stationByCode = new HashMap<>();
        if (stationArchive != null) {
            for (WaterStation s : stationArchive.findAll()) {
                stationByCode.put(s.getStationCode(), s);
            }
        }
        Map<String, WaterQualityRecord> latestByStation = new HashMap<>();
        for (WaterQualityRecord r : module.recordQueryService().query(new RecordQuery())) {
            latestByStation.putIfAbsent(r.getStationCode(), r);
        }

        List<StationOnlineStatus> statuses = ingest.getOnlineMonitor().listStatuses();
        List<Map<String, Object>> result = new ArrayList<>();
        for (StationOnlineStatus st : statuses) {
            WaterStation archive = stationByCode.get(st.getStationCode());
            WaterQualityRecord latest = latestByStation.get(st.getStationCode());

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("stationCode", st.getStationCode());
            row.put("stationName", archive != null ? archive.getStationName() : st.getStationName());
            row.put("location", archive == null ? "" : archive.getLocation());
            row.put("basin", archive == null ? "" : archive.getBasin());
            row.put("responsiblePerson", archive == null ? "" : archive.getResponsiblePerson());
            row.put("waterBodyType", archive == null || archive.getWaterBodyType() == null
                    ? null : archive.getWaterBodyType().name());
            row.put("waterBodyTypeLabel", archive == null || archive.getWaterBodyType() == null
                    ? "未设置" : archive.getWaterBodyType().getDisplayName());
            row.put("online", st.isOnline());
            row.put("lastReportTime", st.getLastReportTime());
            row.put("reportIntervalSeconds", st.getReportIntervalSeconds());
            row.put("consecutiveExceeds", module.consecutiveExceedCounter().currentCount(st.getStationCode()));
            row.put("latestCategory", latest == null || latest.getCategory() == null
                    ? null : latest.getCategory().name());
            row.put("latestCategoryLabel", latest == null || latest.getCategory() == null
                    ? "无数据" : latest.getCategory().getDisplayName());
            row.put("latestScore", latest == null ? null : latest.getScore());
            row.put("latestExceeded", latest == null ? null : latest.getExceeded());
            row.put("evaluationLimits", evaluationLimitsFor(st.getStationCode()));
            result.add(row);
        }
        sendJson(ex, 200, result);
    }

    private void handleRecords(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        Map<String, String> params = queryParams(ex);
        RecordQuery query;
        try {
            query = parseRecordQuery(params);
        } catch (IllegalArgumentException e) {
            sendError(ex, 400, e.getMessage());
            return;
        }
        long total = module.recordQueryService().count(query);
        List<WaterQualityRecord> records = module.recordQueryService().query(query);

        List<Map<String, Object>> enriched = new ArrayList<>(records.size());
        for (WaterQualityRecord r : records) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("msgId", r.getMsgId());
            item.put("stationCode", r.getStationCode());
            item.put("stationName", module.stationNameResolver().apply(r.getStationCode()));
            item.put("deviceCode", r.getDeviceCode());
            item.put("collectTime", r.getCollectTime());
            item.put("source", r.getSource() == null ? null : r.getSource().name());
            item.put("sourceLabel", r.getSource() == null ? "" : r.getSource().getDisplayName());
            item.put("ph", r.getPh());
            item.put("dissolvedOxygen", r.getDissolvedOxygen());
            item.put("turbidity", r.getTurbidity());
            item.put("ammoniaNitrogen", r.getAmmoniaNitrogen());
            item.put("waterTemperature", r.getWaterTemperature());
            item.put("category", r.getCategory() == null ? null : r.getCategory().name());
            item.put("categoryLabel", r.getCategory() == null ? "未判定" : r.getCategory().getDisplayName());
            item.put("exceeded", r.getExceeded());
            item.put("score", r.getScore());
            item.put("exceedItems", r.getExceedItems());
            enriched.add(item);
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("total", total);
        resp.put("records", enriched);
        sendJson(ex, 200, resp);
    }

    private void handleStatistics(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        StatisticsQuery sq;
        try {
            sq = parseStatisticsQuery(queryParams(ex));
        } catch (IllegalArgumentException e) {
            sendError(ex, 400, e.getMessage());
            return;
        }
        List<StationStatistics> stationStats = module.statisticsService().stationStatistics(sq);
        List<RankingItem> ranking = module.rankingService().rank(module.statisticsService().stationScores(sq));

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("stationStatistics", stationStats);
        resp.put("categoryShares", module.statisticsService().categoryShares(sq));
        resp.put("exceedFactorStatistics", module.statisticsService().exceedFactorStatistics(sq));
        resp.put("ranking", ranking);
        resp.put("rankingRule", ScoreRankingComparator.RULE_DESCRIPTION);
        sendJson(ex, 200, resp);
    }

    private void handleAlerts(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();

        if ("GET".equalsIgnoreCase(method) && "/api/alerts".equals(path)) {
            Map<String, String> params = queryParams(ex);
            AlertQuery q = new AlertQuery();
            if (hasText(params.get("stationCode"))) {
                q.setStationCode(params.get("stationCode").trim());
            }
            if (hasText(params.get("status"))) {
                q.setStatus(AlertStatus.valueOf(params.get("status").trim()));
            }
            if (hasText(params.get("level"))) {
                q.setLevel(AlertLevel.valueOf(params.get("level").trim()));
            }
            sendJson(ex, 200, module.alarmEngine().query(q));
            return;
        }

        if ("POST".equalsIgnoreCase(method) && path.startsWith("/api/alerts/")) {
            String rest = path.substring("/api/alerts/".length());
            String[] parts = rest.split("/");
            if (parts.length == 2) {
                String alertId = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
                String action = parts[1];
                try {
                    JsonNode body = readJsonBody(ex);
                    if ("confirm".equals(action)) {
                        String operator = textOrNull(body, "operator");
                        if (!hasText(operator)) {
                            sendError(ex, 400, "确认人不能为空");
                            return;
                        }
                        module.alarmEngine().confirm(alertId, operator.trim());
                        sendJson(ex, 200, module.alarmEngine().findById(alertId).orElseThrow());
                        return;
                    }
                    if ("dispose".equals(action)) {
                        String person = textOrNull(body, "disposalPerson");
                        String measures = textOrNull(body, "measures");
                        String conclusion = textOrNull(body, "conclusion");
                        if (!hasText(person) || !hasText(measures) || !hasText(conclusion)) {
                            sendError(ex, 400, "处置人、处置措施和处置结论均不能为空");
                            return;
                        }
                        DisposalRecord disposal = new DisposalRecord(
                                "DIS-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8),
                                alertId, person.trim(), measures.trim(), conclusion.trim(), LocalDateTime.now());
                        module.alarmEngine().dispose(alertId, disposal);
                        sendJson(ex, 200, module.alarmEngine().findById(alertId).orElseThrow());
                        return;
                    }
                } catch (AlertNotFoundException e) {
                    sendError(ex, 404, e.getMessage());
                    return;
                } catch (AlertStateException | IllegalArgumentException e) {
                    sendError(ex, 400, e.getMessage());
                    return;
                }
            }
        }
        sendError(ex, 404, "未找到接口：" + method + " " + path);
    }

    private void handleManualEntry(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "POST")) {
            return;
        }
        try {
            JsonNode body = readJsonBody(ex);
            String stationCode = textOrNull(body, "stationCode");
            String deviceCode = textOrNull(body, "deviceCode");
            String timeText = textOrNull(body, "collectTime");
            LocalDateTime collectTime = hasText(timeText)
                    ? LocalDateTime.parse(timeText.trim(), StorageLayout.DATE_TIME_FORMATTER)
                    : LocalDateTime.now().withNano(0);

            ManualEntryRequest req = new ManualEntryRequest(
                    stationCode,
                    deviceCode,
                    collectTime,
                    requireFiniteDouble(body, "ph"),
                    requireFiniteDouble(body, "dissolvedOxygen"),
                    requireFiniteDouble(body, "turbidity"),
                    requireFiniteDouble(body, "ammoniaNitrogen"),
                    requireFiniteDouble(body, "waterTemperature"));
            req.setSource(DataSource.SIM);

            // 直接走 A 的统一解析管道：超物理量程将由 MessageParser 按 E04 拦截并记入异常日志
            ParseResult result = ingest.submitManual(req);
            sendJson(ex, result.isAccepted() ? 200 : 422, result);
        } catch (RuntimeException e) {
            sendError(ex, 400, "参数错误：" + e.getMessage());
        }
    }

    private void handleParseIssues(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        List<ParseIssue> issues = ingest instanceof DataIngestServiceImpl impl
                ? impl.listRecentIssues() : List.of();
        sendJson(ex, 200, issues);
    }

    private void handleSimulator(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();

        if ("GET".equalsIgnoreCase(method) && "/api/simulator".equals(path)) {
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("running", ingest.getSimulator().isRunning());
            resp.put("stations", ingest.getSimulator().listStations());
            List<Map<String, String>> scenarios = new ArrayList<>();
            for (SimulationScenario s : SimulationScenario.values()) {
                scenarios.add(Map.of("code", s.name(), "label", s.getDisplayName()));
            }
            resp.put("scenarios", scenarios);
            sendJson(ex, 200, resp);
            return;
        }

        if ("POST".equalsIgnoreCase(method)) {
            try {
                if ("/api/simulator/start".equals(path)) {
                    ingest.getSimulator().start();
                    broadcast("simulator", Map.of("running", true));
                    sendJson(ex, 200, Map.of("running", true));
                    return;
                }
                if ("/api/simulator/stop".equals(path)) {
                    ingest.getSimulator().stop();
                    broadcast("simulator", Map.of("running", false));
                    sendJson(ex, 200, Map.of("running", false));
                    return;
                }
                if ("/api/simulator/scenario".equals(path)) {
                    JsonNode body = readJsonBody(ex);
                    String stationCode = textOrNull(body, "stationCode");
                    SimulationScenario scenario = SimulationScenario.valueOf(textOrNull(body, "scenario"));
                    if ("ALL".equalsIgnoreCase(stationCode)) {
                        ingest.getSimulator().setGlobalScenario(scenario);
                    } else {
                        ingest.getSimulator().setScenario(stationCode, scenario);
                    }
                    broadcast("simulator", Map.of("stationCode", stationCode, "scenario", scenario.name()));
                    sendJson(ex, 200, Map.of("ok", true, "stations", ingest.getSimulator().listStations()));
                    return;
                }
                if ("/api/simulator/publish-once".equals(path)) {
                    JsonNode body = readJsonBody(ex);
                    String stationCode = textOrNull(body, "stationCode");
                    ingest.getSimulator().publishOnce(stationCode);
                    sendJson(ex, 200, Map.of("ok", true, "stationCode", stationCode));
                    return;
                }
            } catch (RuntimeException e) {
                sendError(ex, 400, e.getMessage());
                return;
            }
        }
        sendError(ex, 404, "未找到模拟器接口：" + path);
    }

    private void handleJudgeMethod(HttpExchange ex) throws IOException {
        if ("GET".equalsIgnoreCase(ex.getRequestMethod())) {
            JudgeMethod m = module.judgeService().getJudgeMethod();
            sendJson(ex, 200, Map.of("method", m.name(), "label", m.getDisplayName()));
            return;
        }
        if ("POST".equalsIgnoreCase(ex.getRequestMethod())) {
            try {
                JsonNode body = readJsonBody(ex);
                JudgeMethod method = JudgeMethod.valueOf(textOrNull(body, "method"));
                module.judgeService().setJudgeMethod(method);
                broadcast("method", Map.of("method", method.name(), "label", method.getDisplayName()));
                sendJson(ex, 200, Map.of("method", method.name(), "label", method.getDisplayName()));
            } catch (RuntimeException e) {
                sendError(ex, 400, "无效的判定方式：" + e.getMessage());
            }
            return;
        }
        sendError(ex, 405, "Method Not Allowed");
    }

    private void handleExport(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        String path = ex.getRequestURI().getPath();
        Map<String, String> params = queryParams(ex);
        Path tmp = Files.createTempFile("water-export-", ".csv");
        String downloadName;
        try {
            switch (path) {
                case "/api/export/records.csv" -> {
                    RecordQuery q = parseRecordQuery(params);
                    module.csvExporter().exportRecords(tmp, module.recordQueryService().query(q));
                    downloadName = "records.csv";
                }
                case "/api/export/statistics.csv" -> {
                    StatisticsQuery sq = parseStatisticsQuery(params);
                    module.csvExporter().exportStatistics(tmp, module.statisticsService().stationStatistics(sq));
                    downloadName = "statistics.csv";
                }
                case "/api/export/alerts.csv" -> {
                    module.csvExporter().exportAlerts(tmp, module.alarmEngine().query(new AlertQuery()));
                    downloadName = "alerts.csv";
                }
                case "/api/export/ranking.csv" -> {
                    StatisticsQuery sq = parseStatisticsQuery(params);
                    List<RankingItem> ranking = module.rankingService()
                            .rank(module.statisticsService().stationScores(sq));
                    module.csvExporter().exportRanking(tmp, ranking);
                    downloadName = "ranking.csv";
                }
                default -> {
                    sendError(ex, 404, "不支持的导出路径：" + path);
                    return;
                }
            }
            byte[] bytes = Files.readAllBytes(tmp);
            Headers headers = ex.getResponseHeaders();
            headers.set("Content-Type", "text/csv; charset=utf-8");
            headers.set("Content-Disposition", "attachment; filename=\"" + downloadName + "\"");
            ex.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(bytes);
            }
        } catch (IllegalArgumentException e) {
            sendError(ex, 400, e.getMessage());
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private void handleMonthlyReport(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();
        Path reportsDir = module.dataDirectory().resolve("reports");

        try {
            int year;
            int month;
            if ("POST".equalsIgnoreCase(method) && "/api/reports/monthly".equals(path)) {
                JsonNode body = readJsonBody(ex);
                year = body.get("year").asInt();
                month = body.get("month").asInt();
                Path file = module.monthlyReportGenerator().generate(year, month, reportsDir);
                String md = Files.readString(file, StandardCharsets.UTF_8);
                sendJson(ex, 200, Map.of(
                        "fileName", file.getFileName().toString(),
                        "path", file.toAbsolutePath().toString(),
                        "markdown", md));
                return;
            }
            if ("GET".equalsIgnoreCase(method) && "/api/reports/monthly/download".equals(path)) {
                Map<String, String> params = queryParams(ex);
                year = Integer.parseInt(params.get("year"));
                month = Integer.parseInt(params.get("month"));
                Path file = module.monthlyReportGenerator().generate(year, month, reportsDir);
                byte[] bytes = Files.readAllBytes(file);
                Headers headers = ex.getResponseHeaders();
                headers.set("Content-Type", "text/markdown; charset=utf-8");
                headers.set("Content-Disposition",
                        "attachment; filename=\"" + file.getFileName() + "\"");
                ex.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = ex.getResponseBody()) {
                    out.write(bytes);
                }
                return;
            }
        } catch (RuntimeException e) {
            sendError(ex, 400, "生成月报失败：" + e.getMessage());
            return;
        }
        sendError(ex, 404, "未找到月报接口：" + path);
    }

    private void handleSse(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        Headers headers = ex.getResponseHeaders();
        headers.set("Content-Type", "text/event-stream; charset=utf-8");
        headers.set("Cache-Control", "no-cache");
        headers.set("Connection", "keep-alive");
        ex.sendResponseHeaders(200, 0);

        OutputStream out = ex.getResponseBody();
        sseClients.add(out);
        try {
            out.write("event: connected\ndata: {\"ok\":true}\n\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            while (!Thread.currentThread().isInterrupted() && server != null) {
                Thread.sleep(15000);
                out.write(": keepalive\n\n".getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException ignored) {
            // 客户端断开
        } finally {
            sseClients.remove(out);
            try {
                out.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    private void broadcast(String eventName, Object payload) {
        if (sseClients.isEmpty()) {
            return;
        }
        byte[] bytes;
        try {
            String json = mapper.writeValueAsString(payload);
            bytes = ("event: " + eventName + "\ndata: " + json + "\n\n").getBytes(StandardCharsets.UTF_8);
        } catch (IOException e) {
            return;
        }
        for (OutputStream out : sseClients) {
            try {
                synchronized (out) {
                    out.write(bytes);
                    out.flush();
                }
            } catch (IOException e) {
                sseClients.remove(out);
            }
        }
    }

    // ---------------------------------------------------------------------
    // 静态页面托管
    // ---------------------------------------------------------------------

    private void handleStatic(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        String rawPath = ex.getRequestURI().getPath();
        if ("/".equals(rawPath) || rawPath.isBlank()) {
            rawPath = "/index.html";
        }
        Path resolved = webRoot.resolve(rawPath.substring(1)).normalize();
        if (!resolved.startsWith(webRoot) || !Files.isRegularFile(resolved)) {
            sendError(ex, 404, "资源不存在：" + rawPath);
            return;
        }
        byte[] bytes = Files.readAllBytes(resolved);
        ex.getResponseHeaders().set("Content-Type", contentType(resolved.getFileName().toString()));
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    // ---------------------------------------------------------------------
    // 辅助工具
    // ---------------------------------------------------------------------

    private Map<String, Map<String, Double>> evaluationLimitsFor(String stationCode) {
        Map<String, Map<String, Double>> limits = new LinkedHashMap<>();
        if (module.judgeService() instanceof LocalDemoAdapters.DemoJudgeAdapter demo) {
            WaterQualityStandard std = demo.standardForStation(stationCode);
            for (Indicator ind : Indicator.values()) {
                IndicatorLimit lim = std.evaluationLimit(ind);
                if (lim != null) {
                    Map<String, Double> bounds = new LinkedHashMap<>();
                    if (lim.getLowerBound() != null) {
                        bounds.put("lower", lim.getLowerBound());
                    }
                    if (lim.getUpperBound() != null) {
                        bounds.put("upper", lim.getUpperBound());
                    }
                    limits.put(ind.name(), bounds);
                }
            }
        }
        return limits;
    }

    private RecordQuery parseRecordQuery(Map<String, String> params) {
        RecordQuery q = new RecordQuery();
        if (hasText(params.get("stationCode"))) {
            q.setStationCode(params.get("stationCode").trim());
        }
        if (hasText(params.get("from"))) {
            q.setFrom(parseDateTime(params.get("from")));
        }
        if (hasText(params.get("to"))) {
            q.setTo(parseDateTime(params.get("to")));
        }
        if (hasText(params.get("category"))) {
            q.setCategory(WaterQualityClass.valueOf(params.get("category").trim()));
        }
        if (hasText(params.get("exceeded"))) {
            q.setExceeded(Boolean.parseBoolean(params.get("exceeded").trim()));
        }
        if (hasText(params.get("limit"))) {
            q.setLimit(Integer.parseInt(params.get("limit").trim()));
        }
        if (hasText(params.get("offset"))) {
            q.setOffset(Integer.parseInt(params.get("offset").trim()));
        }
        return q;
    }

    private StatisticsQuery parseStatisticsQuery(Map<String, String> params) {
        String stationCode = hasText(params.get("stationCode")) ? params.get("stationCode").trim() : null;
        LocalDateTime from = hasText(params.get("from")) ? parseDateTime(params.get("from")) : null;
        LocalDateTime to = hasText(params.get("to")) ? parseDateTime(params.get("to")) : null;
        return new StatisticsQuery(stationCode, from, to);
    }

    private static LocalDateTime parseDateTime(String text) {
        String s = text.trim().replace('T', ' ');
        if (s.length() == 16) {
            s = s + ":00";
        }
        return LocalDateTime.parse(s, StorageLayout.DATE_TIME_FORMATTER);
    }

    private JsonNode readJsonBody(HttpExchange ex) throws IOException {
        byte[] bytes = ex.getRequestBody().readAllBytes();
        if (bytes.length == 0) {
            return mapper.createObjectNode();
        }
        return mapper.readTree(bytes);
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        return child == null || child.isNull() ? null : child.asText();
    }

    private static double requireFiniteDouble(JsonNode node, String field) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) {
            throw new IllegalArgumentException("缺少字段：" + field);
        }
        double val = child.isNumber() ? child.asDouble() : Double.parseDouble(child.asText().trim());
        if (!Double.isFinite(val)) {
            throw new IllegalArgumentException(field + " 必须是有限数值");
        }
        return val;
    }

    private static Map<String, String> queryParams(HttpExchange ex) {
        Map<String, String> map = new HashMap<>();
        String query = ex.getRequestURI().getRawQuery();
        if (query == null || query.isBlank()) {
            return map;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                String key = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
                String val = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                map.put(key, val);
            }
        }
        return map;
    }

    private boolean requireMethod(HttpExchange ex, String expected) throws IOException {
        if (!expected.equalsIgnoreCase(ex.getRequestMethod())) {
            sendError(ex, 405, "Method Not Allowed");
            return false;
        }
        return true;
    }

    private void sendJson(HttpExchange ex, int status, Object data) throws IOException {
        byte[] bytes = mapper.writeValueAsBytes(data);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    private void sendError(HttpExchange ex, int status, String message) throws IOException {
        sendJson(ex, status, Map.of("error", message == null ? "请求失败" : message));
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private static String contentType(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html")) {
            return "text/html; charset=utf-8";
        }
        if (lower.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        if (lower.endsWith(".js")) {
            return "application/javascript; charset=utf-8";
        }
        if (lower.endsWith(".svg")) {
            return "image/svg+xml";
        }
        if (lower.endsWith(".json")) {
            return "application/json; charset=utf-8";
        }
        return "application/octet-stream";
    }
}

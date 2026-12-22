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
import com.watermonitor.common.model.WaterBodyType;
import com.watermonitor.common.model.WaterQualityClass;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.common.parse.ParseIssue;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.common.parse.ParseStatus;
import com.watermonitor.common.query.AlertQuery;
import com.watermonitor.common.query.RecordQuery;
import com.watermonitor.common.query.StatisticsQuery;
import com.watermonitor.ingest.DataIngestService;
import com.watermonitor.ingest.DataIngestServiceImpl;
import com.watermonitor.ingest.manual.ManualEntryRequest;
import com.watermonitor.integration.B3CModule;
import com.watermonitor.integration.LocalDemoAdapters;
import com.watermonitor.judge.standard.IndicatorLimit;
import com.watermonitor.judge.standard.StandardConfigService;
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
import java.util.Collections;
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
 * 成员 C 正式汇总展示业务 API 与前端静态托管服务。
 *
 * <p>严格遵循“展示端与模拟发数端解耦”原则：<b>不包含任何模拟器实例或模拟器控制接口</b>，
 * 仅对外提供经过 A（接入解析与在线监控）→ B（档案、标准判定、告警与排名）→ C（持久化、查询、统计、导出、月报）
 * 处理汇总后的业务查询、告警处置、报表导出与 SSE 实时推送接口，并托管 React 构建产物 {@code frontend/dist}。</p>
 */
public final class PortalApiServer {

    private final String bindHost;
    private final int port;
    private final Path staticRoot;
    private final B3CModule module;
    private final StationArchiveService stationArchive;
    private final StandardConfigService standardConfig;
    private final DataIngestService ingest;
    private final ObjectMapper mapper = JsonMapperFactory.create();
    private final List<OutputStream> sseClients = new CopyOnWriteArrayList<>();

    private HttpServer server;

    public PortalApiServer(int port,
                           Path staticRoot,
                           B3CModule module,
                           StationArchiveService stationArchive,
                           DataIngestService ingest) {
        this("127.0.0.1", port, staticRoot, module, stationArchive, null, ingest);
    }

    public PortalApiServer(String bindHost,
                           int port,
                           Path staticRoot,
                           B3CModule module,
                           StationArchiveService stationArchive,
                           DataIngestService ingest) {
        this(bindHost, port, staticRoot, module, stationArchive, null, ingest);
    }

    public PortalApiServer(String bindHost,
                           int port,
                           Path staticRoot,
                           B3CModule module,
                           StationArchiveService stationArchive,
                           StandardConfigService standardConfig,
                           DataIngestService ingest) {
        this.bindHost = (bindHost == null || bindHost.isBlank()) ? "127.0.0.1" : bindHost.trim();
        this.port = port;
        this.staticRoot = Objects.requireNonNull(staticRoot, "staticRoot 不能为空").toAbsolutePath().normalize();
        this.module = Objects.requireNonNull(module, "module 不能为空");
        this.stationArchive = stationArchive;
        this.standardConfig = standardConfig;
        this.ingest = Objects.requireNonNull(ingest, "ingest 不能为空");
        bindRealtimeEvents();
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(bindHost, port), 0);
        server.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "water-portal-http");
            t.setDaemon(true);
            return t;
        }));

        server.createContext("/api/overview", ex -> wrapCors(ex, this::handleOverview));
        server.createContext("/api/stations", ex -> wrapCors(ex, this::handleStations));
        server.createContext("/api/records", ex -> wrapCors(ex, this::handleRecords));
        server.createContext("/api/statistics", ex -> wrapCors(ex, this::handleStatistics));
        server.createContext("/api/alerts", ex -> wrapCors(ex, this::handleAlerts));
        server.createContext("/api/judge/method", ex -> wrapCors(ex, this::handleJudgeMethod));
        server.createContext("/api/standards", ex -> wrapCors(ex, this::handleStandards));
        server.createContext("/api/parse-issues", ex -> wrapCors(ex, this::handleParseIssues));
        server.createContext("/api/manual", ex -> wrapCors(ex, this::handleManualEntry));
        server.createContext("/api/ingest/message", ex -> wrapCors(ex, this::handleIngestMessage));
        server.createContext("/api/export/", ex -> wrapCors(ex, this::handleExport));
        server.createContext("/api/reports/monthly", ex -> wrapCors(ex, this::handleMonthlyReport));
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

    @FunctionalInterface
    private interface ExchangeHandler {
        void handle(HttpExchange ex) throws IOException;
    }

    private void wrapCors(HttpExchange ex, ExchangeHandler handler) throws IOException {
        Headers h = ex.getResponseHeaders();
        h.set("Access-Control-Allow-Origin", "*");
        h.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        h.set("Access-Control-Allow-Headers", "Content-Type, Accept");
        if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
            ex.sendResponseHeaders(204, -1);
            ex.close();
            return;
        }
        handler.handle(ex);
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
    // 业务聚合与只读展示接口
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
        double exceedRate = allRecords.isEmpty() ? 0.0 : (double) exceedCount / allRecords.size();
        double passRate = allRecords.isEmpty() ? 1.0 : 1.0 - exceedRate;
        LocalDateTime lastRecordTime = allRecords.isEmpty() ? null : allRecords.get(0).getCollectTime();

        List<RankingItem> ranking = module.rankingService()
                .rank(module.statisticsService().stationScores(new StatisticsQuery()));
        double avgScore = ranking.isEmpty()
                ? 0.0
                : ranking.stream().mapToDouble(RankingItem::getScore).average().orElse(0.0);
        RankingItem best = ranking.isEmpty() ? null : ranking.get(0);

        List<AlertRecord> allAlerts = module.alarmEngine().query(new AlertQuery());
        long pendingAlerts = allAlerts.stream().filter(a -> a.getStatus() == AlertStatus.PENDING_CONFIRM).count();
        long confirmedAlerts = allAlerts.stream().filter(a -> a.getStatus() == AlertStatus.CONFIRMED).count();
        long activeAlerts = pendingAlerts + confirmedAlerts;
        long severeActiveAlerts = allAlerts.stream()
                .filter(AlertRecord::isActive)
                .filter(a -> a.getLevel() == AlertLevel.SEVERE)
                .count();

        List<ParseIssue> issues = ingest instanceof DataIngestServiceImpl impl
                ? impl.listRecentIssues() : List.of();
        String mqttStatus = ingest instanceof DataIngestServiceImpl impl
                ? impl.getMqttStatusMessage() : (ingest.isMqttConnected() ? "已连接" : "未连接");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("stationTotal", statuses.size());
        body.put("onlineCount", onlineCount);
        body.put("offlineCount", offlineCount);
        body.put("recordTotal", allRecords.size());
        body.put("exceedTotal", exceedCount);
        body.put("passRate", passRate);
        body.put("exceedRate", exceedRate);
        body.put("averageScore", Math.round(avgScore * 100.0) / 100.0);
        body.put("bestStationCode", best == null ? null : best.getStationCode());
        body.put("bestStationName", best == null ? null : best.getStationName());
        body.put("bestStationScore", best == null ? null : best.getScore());
        body.put("alertTotal", allAlerts.size());
        body.put("activeAlertCount", activeAlerts);
        body.put("pendingAlertCount", pendingAlerts);
        body.put("confirmedAlertCount", confirmedAlerts);
        body.put("severeActiveAlertCount", severeActiveAlerts);
        body.put("parseIssueCount", issues.size());
        body.put("mqttConnected", ingest.isMqttConnected());
        body.put("mqttStatus", mqttStatus);
        body.put("judgeMethod", module.judgeService().getJudgeMethod().name());
        body.put("judgeMethodLabel", module.judgeService().getJudgeMethod().getDisplayName());
        body.put("rankingRule", ScoreRankingComparator.RULE_DESCRIPTION);
        body.put("lastRecordTime", lastRecordTime);
        sendJson(ex, 200, body);
    }

    private void handleStations(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        String path = ex.getRequestURI().getPath();
        if (path.startsWith("/api/stations/") && path.endsWith("/detail")) {
            String rawCode = path.substring("/api/stations/".length(), path.length() - "/detail".length());
            String stationCode = URLDecoder.decode(rawCode, StandardCharsets.UTF_8);
            handleStationDetail(ex, stationCode);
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
        List<Map<String, Object>> result = new ArrayList<>(statuses.size());
        for (StationOnlineStatus st : statuses) {
            WaterStation archive = stationByCode.get(st.getStationCode());
            WaterQualityRecord latest = latestByStation.get(st.getStationCode());
            result.add(buildStationRow(st, archive, latest));
        }
        sendJson(ex, 200, result);
    }

    private void handleStationDetail(HttpExchange ex, String stationCode) throws IOException {
        WaterStation archive = stationArchive == null ? null : stationArchive.findByCode(stationCode).orElse(null);
        StationOnlineStatus status = ingest.getOnlineMonitor().getStatus(stationCode).orElse(null);
        if (archive == null && status == null) {
            sendError(ex, 404, "未找到监测站：" + stationCode);
            return;
        }

        RecordQuery rq = new RecordQuery();
        rq.setStationCode(stationCode);
        rq.setLimit(60);
        List<WaterQualityRecord> recentRecords = module.recordQueryService().query(rq);
        WaterQualityRecord latest = recentRecords.isEmpty() ? null : recentRecords.get(0);

        List<WaterQualityRecord> trendAsc = new ArrayList<>(recentRecords);
        Collections.reverse(trendAsc);

        AlertQuery aq = new AlertQuery();
        aq.setStationCode(stationCode);
        List<AlertRecord> stationAlerts = module.alarmEngine().query(aq);

        StatisticsQuery sq = new StatisticsQuery();
        sq.setStationCode(stationCode);
        List<StationStatistics> statsList = module.statisticsService().stationStatistics(sq);
        StationStatistics stats = statsList.isEmpty() ? null : statsList.get(0);

        StationOnlineStatus effectiveStatus = status != null
                ? status
                : new StationOnlineStatus(stationCode,
                        archive != null ? archive.getStationName() : stationCode,
                        latest == null ? null : latest.getCollectTime(),
                        60,
                        false);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("station", buildStationRow(effectiveStatus, archive, latest));
        resp.put("statistics", stats);
        resp.put("trend", trendAsc.stream().map(this::enrichRecord).toList());
        resp.put("recentRecords", recentRecords.stream().limit(25).map(this::enrichRecord).toList());
        resp.put("alerts", stationAlerts);
        resp.put("evaluationLimits", evaluationLimitsFor(stationCode));
        sendJson(ex, 200, resp);
    }

    private Map<String, Object> buildStationRow(StationOnlineStatus st, WaterStation archive, WaterQualityRecord latest) {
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
                ? "待监测" : latest.getCategory().getDisplayName());
        row.put("latestScore", latest == null ? null : latest.getScore());
        row.put("latestExceeded", latest == null ? null : latest.getExceeded());
        row.put("latestRecord", latest == null ? null : enrichRecord(latest));
        row.put("evaluationLimits", evaluationLimitsFor(st.getStationCode()));
        return row;
    }

    private void handleRecords(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        RecordQuery query;
        try {
            query = parseRecordQuery(queryParams(ex));
        } catch (IllegalArgumentException e) {
            sendError(ex, 400, e.getMessage());
            return;
        }
        long total = module.recordQueryService().count(query);
        List<WaterQualityRecord> records = module.recordQueryService().query(query);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("total", total);
        resp.put("records", records.stream().map(this::enrichRecord).toList());
        sendJson(ex, 200, resp);
    }

    private Map<String, Object> enrichRecord(WaterQualityRecord r) {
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
        return item;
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
        long totalRecords = stationStats.stream().mapToLong(StationStatistics::getTotalCount).sum();
        long totalExceeds = stationStats.stream().mapToLong(StationStatistics::getExceedCount).sum();

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("stationStatistics", stationStats);
        resp.put("categoryShares", module.statisticsService().categoryShares(sq));
        resp.put("exceedFactorStatistics", module.statisticsService().exceedFactorStatistics(sq));
        resp.put("ranking", ranking);
        resp.put("rankingRule", ScoreRankingComparator.RULE_DESCRIPTION);
        resp.put("overallRecordCount", totalRecords);
        resp.put("overallExceedCount", totalExceeds);
        resp.put("overallPassRate", totalRecords == 0 ? 1.0 : (double) (totalRecords - totalExceeds) / totalRecords);
        sendJson(ex, 200, resp);
    }

    private void handleAlerts(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();

        if ("GET".equalsIgnoreCase(method) && "/api/alerts".equals(path)) {
            Map<String, String> params = queryParams(ex);
            AlertQuery q = new AlertQuery();
            try {
                if (hasText(params.get("stationCode"))) {
                    q.setStationCode(params.get("stationCode").trim());
                }
                if (hasText(params.get("status"))) {
                    q.setStatus(AlertStatus.valueOf(params.get("status").trim()));
                }
                if (hasText(params.get("level"))) {
                    q.setLevel(AlertLevel.valueOf(params.get("level").trim()));
                }
            } catch (IllegalArgumentException e) {
                sendError(ex, 400, "告警筛选参数无效：" + e.getMessage());
                return;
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

    private void handleStandards(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        Map<Indicator, Double> weights = module.judgeService().getWeights();
        if (weights == null || weights.isEmpty()) {
            weights = new EnumMap<>(Indicator.class);
            weights.put(Indicator.PH, 0.20);
            weights.put(Indicator.DISSOLVED_OXYGEN, 0.25);
            weights.put(Indicator.TURBIDITY, 0.15);
            weights.put(Indicator.AMMONIA_NITROGEN, 0.30);
            weights.put(Indicator.WATER_TEMPERATURE, 0.10);
        }

        Map<WaterBodyType, WaterQualityStandard> standards = standardsByType();
        List<Map<String, Object>> out = new ArrayList<>();
        for (WaterBodyType type : WaterBodyType.values()) {
            WaterQualityStandard std = standards.get(type);
            if (std == null) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("waterBodyType", type.name());
            item.put("waterBodyTypeLabel", type.getDisplayName());
            item.put("evaluationClass", std.getEvaluationClass().name());
            item.put("evaluationClassLabel", std.getEvaluationClass().getDisplayName());
            item.put("weights", weights);
            Map<String, Object> limits = new LinkedHashMap<>();
            for (Indicator ind : Indicator.values()) {
                IndicatorLimit lim = std.evaluationLimit(ind);
                if (lim != null) {
                    Map<String, Object> lv = new LinkedHashMap<>();
                    lv.put("label", ind.getDisplayName());
                    lv.put("unit", ind.getUnit());
                    lv.put("min", lim.getLowerBound());
                    lv.put("max", lim.getUpperBound());
                    limits.put(ind.name(), lv);
                }
            }
            item.put("evaluationLimits", limits);
            out.add(item);
        }
        sendJson(ex, 200, out);
    }

    /** 优先读取 B2 正式标准配置服务；未注入时退回内置演示标准（兼容旧测试构造）。 */
    private Map<WaterBodyType, WaterQualityStandard> standardsByType() {
        Map<WaterBodyType, WaterQualityStandard> map = new EnumMap<>(WaterBodyType.class);
        if (standardConfig != null) {
            for (WaterQualityStandard standard : standardConfig.findAll()) {
                if (standard != null && standard.getWaterBodyType() != null) {
                    map.put(standard.getWaterBodyType(), standard);
                }
            }
        }
        if (map.isEmpty()) {
            map.putAll(LocalDemoAdapters.defaultStandards());
        }
        return map;
    }

    private void handleParseIssues(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        List<ParseIssue> issues = ingest instanceof DataIngestServiceImpl impl
                ? impl.listRecentIssues() : List.of();
        sendJson(ex, 200, issues);
    }

    /**
     * 人工采样监测数据补录（课程任务书规定的正式数据来源之一，严格走 A 的统一解析校验管道）。
     */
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
            req.setSource(DataSource.DEVICE);

            ParseResult result = ingest.submitManual(req);
            sendJson(ex, result.isAccepted() ? 200 : 422, result);
        } catch (RuntimeException e) {
            sendError(ex, 400, "人工补录参数错误：" + e.getMessage());
        }
    }

    /**
     * 外部独立模拟后台（HTTP_RELAY 模式）或测试工具转发入口：
     * 接收与 EMQX 完全一致的 { topic, payload }，送入成员 A 解析器 → B 判定告警 → C 存储汇总管道。
     */
    private void handleIngestMessage(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "POST")) {
            return;
        }
        if (!(ingest instanceof DataIngestServiceImpl impl)) {
            sendError(ex, 501, "当前 DataIngestService 实现不支持原始报文接入");
            return;
        }
        try {
            JsonNode body = readJsonBody(ex);
            String topic = textOrNull(body, "topic");
            String payload = body.has("payload") && !body.get("payload").isNull()
                    ? (body.get("payload").isTextual() ? body.get("payload").asText() : body.get("payload").toString())
                    : "";
            ParseResult result = impl.ingestRawPayload(topic, payload);
            int status = result.isAccepted()
                    ? 200
                    : (result.getStatus() == ParseStatus.DUPLICATE ? 409 : 422);
            sendJson(ex, status, result);
        } catch (RuntimeException e) {
            sendError(ex, 400, "报文接入格式错误：" + e.getMessage());
        }
    }

    private void handleExport(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        String path = ex.getRequestURI().getPath();
        Map<String, String> params = queryParams(ex);
        Path tmp = Files.createTempFile("water-portal-export-", ".csv");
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
            if ("POST".equalsIgnoreCase(method) && "/api/reports/monthly".equals(path)) {
                JsonNode body = readJsonBody(ex);
                int year = body.get("year").asInt();
                int month = body.get("month").asInt();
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
                int year = Integer.parseInt(params.get("year"));
                int month = Integer.parseInt(params.get("month"));
                Path file = module.monthlyReportGenerator().generate(year, month, reportsDir);
                byte[] bytes = Files.readAllBytes(file);
                Headers headers = ex.getResponseHeaders();
                headers.set("Content-Type", "text/markdown; charset=utf-8");
                headers.set("Content-Disposition", "attachment; filename=\"" + file.getFileName() + "\"");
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
        sendError(ex, 404, "未找到月报接口：" + method + " " + path);
    }

    private void handleSse(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendError(ex, 405, "Method Not Allowed");
            return;
        }
        Headers headers = ex.getResponseHeaders();
        headers.set("Access-Control-Allow-Origin", "*");
        headers.set("Content-Type", "text/event-stream; charset=utf-8");
        headers.set("Cache-Control", "no-cache");
        headers.set("Connection", "keep-alive");
        ex.sendResponseHeaders(200, 0);

        OutputStream out = ex.getResponseBody();
        sseClients.add(out);
        try {
            out.write("event: connected\ndata: {\"ok\":true}\n\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            while (server != null) {
                Thread.sleep(20000);
                out.write(": ping\n\n".getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        } catch (Exception ignored) {
            // client closed
        } finally {
            sseClients.remove(out);
            try {
                out.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    private void handleStatic(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendError(ex, 405, "Method Not Allowed");
            return;
        }
        String reqPath = ex.getRequestURI().getPath();
        if (reqPath.startsWith("/api/")) {
            sendError(ex, 404, "接口不存在：" + reqPath);
            return;
        }
        if ("/".equals(reqPath) || reqPath.isBlank()) {
            reqPath = "/index.html";
        }
        Path candidate = staticRoot.resolve(reqPath.substring(1)).normalize();
        if (!candidate.startsWith(staticRoot) || !Files.isRegularFile(candidate)) {
            // SPA 回退到 index.html
            Path indexFile = staticRoot.resolve("index.html");
            if (Files.isRegularFile(indexFile)) {
                candidate = indexFile;
            } else {
                sendError(ex, 503, "前端尚未构建（缺少 " + indexFile + "），请在 frontend/ 执行 npm run build");
                return;
            }
        }
        byte[] bytes = Files.readAllBytes(candidate);
        Headers headers = ex.getResponseHeaders();
        headers.set("Content-Type", contentType(candidate.getFileName().toString()));
        headers.set("Cache-Control", candidate.getFileName().toString().endsWith(".html")
                ? "no-cache" : "public, max-age=31536000, immutable");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    private void broadcast(String event, Map<String, Object> payload) {
        if (sseClients.isEmpty()) {
            return;
        }
        try {
            byte[] bytes = ("event: " + event + "\ndata: " + mapper.writeValueAsString(payload) + "\n\n")
                    .getBytes(StandardCharsets.UTF_8);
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
        } catch (IOException ignored) {
            // ignore
        }
    }

    // ---------------------------------------------------------------------
    // 辅助工具
    // ---------------------------------------------------------------------

    private Map<String, Map<String, Double>> evaluationLimitsFor(String stationCode) {
        Map<String, Map<String, Double>> map = new LinkedHashMap<>();
        if (stationArchive == null) {
            return map;
        }
        WaterStation st = stationArchive.findByCode(stationCode).orElse(null);
        if (st == null || st.getWaterBodyType() == null) {
            return map;
        }
        WaterQualityStandard std = null;
        if (standardConfig != null) {
            std = standardConfig.findStandard(st.getWaterBodyType()).orElse(null);
        }
        if (std == null) {
            std = LocalDemoAdapters.defaultStandards().get(st.getWaterBodyType());
        }
        if (std == null) {
            return map;
        }
        Map<Indicator, IndicatorLimit> classLimits = new EnumMap<>(Indicator.class);
        for (Indicator ind : Indicator.values()) {
            IndicatorLimit lim = std.evaluationLimit(ind);
            if (lim != null) {
                classLimits.put(ind, lim);
            }
        }
        for (Map.Entry<Indicator, IndicatorLimit> e : classLimits.entrySet()) {
            Map<String, Double> bounds = new LinkedHashMap<>();
            if (e.getValue().getLowerBound() != null) bounds.put("min", e.getValue().getLowerBound());
            if (e.getValue().getUpperBound() != null) bounds.put("max", e.getValue().getUpperBound());
            map.put(e.getKey().name(), bounds);
        }
        return map;
    }

    private RecordQuery parseRecordQuery(Map<String, String> p) {
        RecordQuery q = new RecordQuery();
        if (hasText(p.get("stationCode"))) q.setStationCode(p.get("stationCode").trim());
        if (hasText(p.get("startTime"))) q.setFrom(parseDateTime(p.get("startTime")));
        if (hasText(p.get("endTime"))) q.setTo(parseDateTime(p.get("endTime")));
        if (hasText(p.get("exceeded"))) q.setExceeded(Boolean.parseBoolean(p.get("exceeded")));
        if (hasText(p.get("category"))) q.setCategory(WaterQualityClass.valueOf(p.get("category").trim()));
        if (hasText(p.get("limit"))) q.setLimit(Integer.parseInt(p.get("limit").trim()));
        if (hasText(p.get("offset"))) q.setOffset(Integer.parseInt(p.get("offset").trim()));
        return q;
    }

    private StatisticsQuery parseStatisticsQuery(Map<String, String> p) {
        StatisticsQuery q = new StatisticsQuery();
        if (hasText(p.get("startTime"))) q.setFrom(parseDateTime(p.get("startTime")));
        if (hasText(p.get("endTime"))) q.setTo(parseDateTime(p.get("endTime")));
        if (hasText(p.get("stationCode"))) q.setStationCode(p.get("stationCode").trim());
        return q;
    }

    private static LocalDateTime parseDateTime(String raw) {
        String s = raw.trim().replace('T', ' ');
        if (s.length() == 16) s = s + ":00";
        if (s.length() == 10) s = s + " 00:00:00";
        return LocalDateTime.parse(s, StorageLayout.DATE_TIME_FORMATTER);
    }

    private JsonNode readJsonBody(HttpExchange ex) throws IOException {
        byte[] bytes = ex.getRequestBody().readAllBytes();
        if (bytes.length == 0) {
            return mapper.createObjectNode();
        }
        return mapper.readTree(bytes);
    }

    private void sendJson(HttpExchange ex, int status, Object data) throws IOException {
        byte[] bytes = mapper.writeValueAsBytes(data);
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", "application/json; charset=utf-8");
        h.set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    private void sendError(HttpExchange ex, int status, String message) throws IOException {
        sendJson(ex, status, Map.of("error", message == null ? "未知错误" : message));
    }

    private boolean requireMethod(HttpExchange ex, String expected) throws IOException {
        if (!expected.equalsIgnoreCase(ex.getRequestMethod())) {
            sendError(ex, 405, "仅支持 " + expected);
            return false;
        }
        return true;
    }

    private static Map<String, String> queryParams(HttpExchange ex) {
        String raw = ex.getRequestURI().getRawQuery();
        Map<String, String> map = new HashMap<>();
        if (raw == null || raw.isBlank()) {
            return map;
        }
        for (String pair : raw.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                String k = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        return node.get(field).asText();
    }

    private static double requireFiniteDouble(JsonNode node, String field) {
        if (node == null || !node.has(field) || !node.get(field).isNumber()) {
            throw new IllegalArgumentException(field + " 必须为数字");
        }
        double v = node.get(field).asDouble();
        if (!Double.isFinite(v)) {
            throw new IllegalArgumentException(field + " 必须为有限数字");
        }
        return v;
    }

    private static String contentType(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html")) return "text/html; charset=utf-8";
        if (lower.endsWith(".css")) return "text/css; charset=utf-8";
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "application/javascript; charset=utf-8";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".json")) return "application/json; charset=utf-8";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".ico")) return "image/x-icon";
        if (lower.endsWith(".woff2")) return "font/woff2";
        return "application/octet-stream";
    }
}

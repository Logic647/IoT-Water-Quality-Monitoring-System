package com.watermonitor.sim;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * 水质模拟发数后台 HTTP 服务（独立部署，仅提供模拟器运维控制与发包流监控）。
 */
public final class SimAdminServer {

    private final SimEngine engine;
    private final Path webRoot;
    private final ObjectMapper mapper = new ObjectMapper();
    private final List<OutputStream> sseClients = new CopyOnWriteArrayList<>();

    private HttpServer server;

    public SimAdminServer(SimEngine engine, Path webRoot) {
        this.engine = Objects.requireNonNull(engine, "engine 不能为空");
        this.webRoot = Objects.requireNonNull(webRoot, "webRoot 不能为空").toAbsolutePath().normalize();
        this.engine.addLogListener(entry -> broadcast("packet", entry));
    }

    public void start() throws IOException {
        SimConfig cfg = engine.getConfig();
        server = HttpServer.create(new InetSocketAddress(cfg.getBindHost(), cfg.getPort()), 0);
        server.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "water-sim-http");
            t.setDaemon(true);
            return t;
        }));

        server.createContext("/api/sim/status", this::handleStatus);
        server.createContext("/api/sim/start", this::handleStart);
        server.createContext("/api/sim/stop", this::handleStop);
        server.createContext("/api/sim/transport", this::handleTransport);
        server.createContext("/api/sim/interval", this::handleInterval);
        server.createContext("/api/sim/stations", this::handleStations);
        server.createContext("/api/sim/scenario", this::handleScenario);
        server.createContext("/api/sim/publish-once", this::handlePublishOnce);
        server.createContext("/api/sim/publish-all", this::handlePublishAll);
        server.createContext("/api/sim/custom", this::handleCustom);
        server.createContext("/api/sim/preset", this::handlePreset);
        server.createContext("/api/sim/logs", this::handleLogs);
        server.createContext("/api/sim/events", this::handleSse);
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
        return server == null ? engine.getConfig().getPort() : server.getAddress().getPort();
    }

    private void handleStatus(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        SimConfig cfg = engine.getConfig();
        List<Map<String, String>> scenarios = new ArrayList<>();
        for (SimScenario s : SimScenario.values()) {
            scenarios.add(Map.of("code", s.name(), "label", s.getLabel(), "description", s.getDescription()));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("running", engine.isRunning());
        body.put("transportMode", cfg.getTransportMode().name());
        body.put("mqttBrokerUrl", cfg.getMqttBrokerUrl());
        body.put("mqttUsername", cfg.getMqttUsername());
        body.put("mqttPasswordConfigured", cfg.getMqttPassword() != null && !cfg.getMqttPassword().isBlank());
        body.put("httpRelayUrl", cfg.getHttpRelayUrl());
        body.put("reportIntervalSeconds", cfg.getDefaultIntervalSeconds());
        body.put("totalSent", engine.getTotalSent());
        body.put("totalFailed", engine.getTotalFailed());
        body.put("stationSentCounts", engine.stationSentCounts());
        body.put("stations", engine.listStations());
        body.put("scenarios", scenarios);
        sendJson(ex, 200, body);
    }

    private void handleStart(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "POST")) {
            return;
        }
        engine.start();
        broadcast("state", Map.of("running", true));
        sendJson(ex, 200, Map.of("running", true));
    }

    private void handleStop(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "POST")) {
            return;
        }
        engine.stop();
        broadcast("state", Map.of("running", false));
        sendJson(ex, 200, Map.of("running", false));
    }

    private void handleTransport(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "POST")) {
            return;
        }
        try {
            JsonNode body = readJson(ex);
            SimConfig cfg = engine.getConfig();
            if (hasText(body, "transportMode")) {
                cfg.setTransportMode(SimConfig.TransportMode.valueOf(body.get("transportMode").asText().trim()));
            }
            if (hasText(body, "mqttBrokerUrl")) {
                cfg.setMqttBrokerUrl(body.get("mqttBrokerUrl").asText().trim());
            }
            if (hasText(body, "mqttUsername")) {
                cfg.setMqttUsername(body.get("mqttUsername").asText().trim());
            }
            if (body.has("mqttPassword") && !body.get("mqttPassword").isNull()) {
                String p = body.get("mqttPassword").asText();
                if (!p.isEmpty()) {
                    cfg.setMqttPassword(p);
                }
            }
            if (hasText(body, "httpRelayUrl")) {
                cfg.setHttpRelayUrl(body.get("httpRelayUrl").asText().trim());
            }
            broadcast("state", Map.of("transportMode", cfg.getTransportMode().name()));
            sendJson(ex, 200, Map.of(
                    "transportMode", cfg.getTransportMode().name(),
                    "mqttBrokerUrl", cfg.getMqttBrokerUrl(),
                    "httpRelayUrl", cfg.getHttpRelayUrl()));
        } catch (RuntimeException e) {
            sendError(ex, 400, "传输配置无效：" + e.getMessage());
        }
    }

    private void handleInterval(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "POST")) {
            return;
        }
        try {
            JsonNode body = readJson(ex);
            if (!body.has("reportIntervalSeconds") || !body.get("reportIntervalSeconds").isIntegralNumber()) {
                throw new IllegalArgumentException("reportIntervalSeconds 必须为整数");
            }
            int applied = engine.setReportIntervalSeconds(body.get("reportIntervalSeconds").asInt());
            broadcast("state", Map.of("reportIntervalSeconds", applied));
            sendJson(ex, 200, Map.of("ok", true, "reportIntervalSeconds", applied));
        } catch (RuntimeException e) {
            sendError(ex, 400, "设置上报间隔失败：" + e.getMessage());
        }
    }

    private void handleStations(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();

        if ("GET".equalsIgnoreCase(method) && "/api/sim/stations".equals(path)) {
            sendJson(ex, 200, engine.listStations());
            return;
        }
        if ("POST".equalsIgnoreCase(method) && "/api/sim/stations".equals(path)) {
            try {
                JsonNode b = readJson(ex);
                String code = text(b, "stationCode");
                String name = text(b, "stationName");
                String hint = text(b, "waterBodyHint");
                int interval = b.has("reportIntervalSeconds") ? b.get("reportIntervalSeconds").asInt(10) : 10;
                SimScenario scenario = hasText(b, "scenario")
                        ? SimScenario.valueOf(b.get("scenario").asText().trim())
                        : SimScenario.NORMAL;
                List<String> devices = new ArrayList<>();
                if (b.has("deviceCodes") && b.get("deviceCodes").isArray()) {
                    for (JsonNode node : b.get("deviceCodes")) {
                        if (node != null && node.isTextual()) {
                            String d = node.asText().trim();
                            if (!d.isEmpty()) {
                                if (devices.contains(d)) {
                                    throw new IllegalArgumentException("设备编号不能重复：" + d);
                                }
                                devices.add(d);
                            }
                        }
                    }
                } else if (hasText(b, "deviceCode")) {
                    devices.add(text(b, "deviceCode"));
                }
                if (devices.isEmpty()) {
                    throw new IllegalArgumentException("站点至少需要一台采样设备");
                }
                SimStation station = new SimStation(code, name, devices, hint, interval, scenario);
                if (b.has("enabled") && b.get("enabled").isBoolean()) {
                    station.setEnabled(b.get("enabled").asBoolean());
                }
                engine.upsertStation(station);
                broadcast("state", Map.of("stationsUpdated", true));
                sendJson(ex, 200, engine.listStations());
            } catch (RuntimeException e) {
                sendError(ex, 400, "站点参数无效：" + e.getMessage());
            }
            return;
        }
        if ("DELETE".equalsIgnoreCase(method) && path.startsWith("/api/sim/stations/")) {
            String code = path.substring("/api/sim/stations/".length()).trim();
            engine.removeStation(code);
            broadcast("state", Map.of("stationsUpdated", true));
            sendJson(ex, 200, engine.listStations());
            return;
        }
        sendError(ex, 405, "不支持的请求：" + method + " " + path);
    }

    private void handleScenario(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "POST")) {
            return;
        }
        try {
            JsonNode b = readJson(ex);
            String stationCode = text(b, "stationCode");
            SimScenario scenario = SimScenario.valueOf(text(b, "scenario"));
            engine.setScenario(stationCode, scenario);
            broadcast("state", Map.of("stationCode", stationCode, "scenario", scenario.name()));
            sendJson(ex, 200, Map.of("ok", true, "stations", engine.listStations()));
        } catch (RuntimeException e) {
            sendError(ex, 400, "切换场景失败：" + e.getMessage());
        }
    }

    private void handlePublishOnce(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "POST")) {
            return;
        }
        try {
            JsonNode b = readJson(ex);
            List<PacketLogEntry> entries = engine.publishStationRound(text(b, "stationCode"));
            sendJson(ex, 200, entries);
        } catch (RuntimeException e) {
            sendError(ex, 400, "触发站点发数失败：" + e.getMessage());
        }
    }

    private void handlePublishAll(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "POST")) {
            return;
        }
        sendJson(ex, 200, engine.publishAllOnce());
    }

    private void handleCustom(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "POST")) {
            return;
        }
        try {
            JsonNode b = readJson(ex);
            PacketLogEntry entry = engine.publishCustom(
                    text(b, "stationCode"),
                    text(b, "deviceCode"),
                    text(b, "source"),
                    requireFinite(b, "ph"),
                    requireFinite(b, "dissolvedOxygen"),
                    requireFinite(b, "turbidity"),
                    requireFinite(b, "ammoniaNitrogen"),
                    requireFinite(b, "waterTemperature"));
            sendJson(ex, 200, entry);
        } catch (RuntimeException e) {
            sendError(ex, 400, "发送自定义报文失败：" + e.getMessage());
        }
    }

    private void handlePreset(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "POST")) {
            return;
        }
        try {
            JsonNode b = readJson(ex);
            String preset = text(b, "preset");
            String stationCode = text(b, "stationCode");
            String deviceCode = text(b, "deviceCode");
            PacketLogEntry entry = engine.publishPreset(preset, stationCode, deviceCode);
            sendJson(ex, 200, entry);
        } catch (RuntimeException e) {
            sendError(ex, 400, "注入预设报文失败：" + e.getMessage());
        }
    }

    private void handleLogs(HttpExchange ex) throws IOException {
        if ("GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 200, engine.listRecentLogs());
            return;
        }
        if ("DELETE".equalsIgnoreCase(ex.getRequestMethod())) {
            engine.clearLogs();
            broadcast("state", Map.of("logsCleared", true));
            sendJson(ex, 200, Map.of("ok", true));
            return;
        }
        sendError(ex, 405, "Method Not Allowed");
    }

    private void handleSse(HttpExchange ex) throws IOException {
        if (!requireMethod(ex, "GET")) {
            return;
        }
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", "text/event-stream; charset=utf-8");
        h.set("Cache-Control", "no-cache");
        h.set("Connection", "keep-alive");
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
        if ("/".equals(reqPath) || reqPath.isBlank()) {
            reqPath = "/index.html";
        }
        Path target = webRoot.resolve(reqPath.substring(1)).normalize();
        if (!target.startsWith(webRoot) || !Files.isRegularFile(target)) {
            sendError(ex, 404, "资源不存在：" + reqPath);
            return;
        }
        byte[] bytes = Files.readAllBytes(target);
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", contentType(target.getFileName().toString()));
        h.set("Cache-Control", "no-cache");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    private void broadcast(String event, Object payload) {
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

    private JsonNode readJson(HttpExchange ex) throws IOException {
        byte[] raw = ex.getRequestBody().readAllBytes();
        if (raw.length == 0) {
            return mapper.createObjectNode();
        }
        return mapper.readTree(raw);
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

    private static boolean hasText(JsonNode node, String field) {
        return node != null && node.has(field) && !node.get(field).isNull() && !node.get(field).asText().isBlank();
    }

    private static String text(JsonNode node, String field) {
        return (node != null && node.has(field) && !node.get(field).isNull()) ? node.get(field).asText().trim() : "";
    }

    private static double requireFinite(JsonNode node, String field) {
        if (node == null || !node.has(field) || !node.get(field).isNumber()) {
            throw new IllegalArgumentException(field + " 必须为数字");
        }
        double v = node.get(field).asDouble();
        if (!Double.isFinite(v)) {
            throw new IllegalArgumentException(field + " 必须为有限数字");
        }
        return v;
    }

    private static String contentType(String name) {
        if (name.endsWith(".html")) return "text/html; charset=utf-8";
        if (name.endsWith(".css")) return "text/css; charset=utf-8";
        if (name.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (name.endsWith(".svg")) return "image/svg+xml";
        if (name.endsWith(".json")) return "application/json; charset=utf-8";
        return "application/octet-stream";
    }
}

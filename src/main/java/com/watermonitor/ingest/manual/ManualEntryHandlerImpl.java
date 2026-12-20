package com.watermonitor.ingest.manual;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.watermonitor.common.model.DataSource;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.parse.ParseIssue;
import com.watermonitor.common.parse.ParseIssueLevel;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.ingest.parse.MessageParser;
import com.watermonitor.presentation.storage.StorageLayout;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * {@link ManualEntryHandler} 默认实现（任务书功能 3）。
 *
 * <p>将界面/接口提交的 {@link ManualEntryRequest} 编码为与 MQTT 报文同构的 JSON 后，
 * 交由 {@link MessageParser} 统一执行量程校验(E04)、站点校验(E07)和幂等去重(D01)。</p>
 */
public final class ManualEntryHandlerImpl implements ManualEntryHandler {

    private final MessageParser parser;
    private final ObjectMapper mapper = new ObjectMapper();

    public ManualEntryHandlerImpl(MessageParser parser) {
        this.parser = Objects.requireNonNull(parser, "parser 不能为空");
    }

    @Override
    public ParseResult submit(ManualEntryRequest request) {
        if (request == null) {
            return ParseResult.rejected(List.of(new ParseIssue(
                    "E02", ParseIssueLevel.ERROR, "手动录入请求不能为空", "manual", "")));
        }

        String stationCode = request.getStationCode() == null ? "" : request.getStationCode().trim();
        String topic = stationCode.isEmpty() ? "water/unknown/quality" : "water/" + stationCode + "/quality";

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("msgId", "manual-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        body.put("version", "1.0");
        if (!stationCode.isEmpty()) {
            body.put("stationCode", stationCode);
        }
        if (request.getDeviceCode() != null && !request.getDeviceCode().isBlank()) {
            body.put("deviceCode", request.getDeviceCode().trim());
        }
        if (request.getCollectTime() != null) {
            body.put("collectTime", StorageLayout.DATE_TIME_FORMATTER.format(request.getCollectTime()));
        }
        DataSource source = request.getSource() == null ? DataSource.SIM : request.getSource();
        body.put("source", source.getCode());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put(Indicator.PH.getJsonField(), request.getPh());
        data.put(Indicator.DISSOLVED_OXYGEN.getJsonField(), request.getDissolvedOxygen());
        data.put(Indicator.TURBIDITY.getJsonField(), request.getTurbidity());
        data.put(Indicator.AMMONIA_NITROGEN.getJsonField(), request.getAmmoniaNitrogen());
        data.put(Indicator.WATER_TEMPERATURE.getJsonField(), request.getWaterTemperature());
        body.put("data", data);

        String json;
        try {
            json = mapper.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            return ParseResult.rejected(List.of(new ParseIssue(
                    "E01", ParseIssueLevel.ERROR, "序列化手动录入请求失败：" + e.getMessage(), topic, "")));
        }
        return parser.parse(topic, json);
    }
}

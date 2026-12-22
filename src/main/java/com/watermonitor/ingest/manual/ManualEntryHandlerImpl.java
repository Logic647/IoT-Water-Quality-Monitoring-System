package com.watermonitor.ingest.manual;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.watermonitor.common.model.DataSource;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.ingest.parse.MessageParser;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * 手动数据录入处理器实现（成员 A）。
 *
 * <p>把界面录入值组装成与 MQTT 报文<b>同构</b>的 JSON 后交给 {@link MessageParser}，
 * 从而保证校验规则（E01–E07/W01–W03）、去重（D01）与站点绑定完全一致，不允许绕过量程校验。</p>
 *
 * @since 1.0
 */
public class ManualEntryHandlerImpl implements ManualEntryHandler {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ObjectMapper mapper = new ObjectMapper();
    private final MessageParser parser;

    public ManualEntryHandlerImpl(MessageParser parser) {
        if (parser == null) {
            throw new IllegalArgumentException("MessageParser 不能为空");
        }
        this.parser = parser;
    }

    @Override
    public ParseResult submit(ManualEntryRequest request) {
        if (request == null || request.getStationCode() == null) {
            throw new IllegalArgumentException("手动录入请求不能为空且必须包含站点编号");
        }
        DataSource source = request.getSource() == null ? DataSource.SIM : request.getSource();
        LocalDateTime collectTime = request.getCollectTime() == null
                ? LocalDateTime.now() : request.getCollectTime();

        ObjectNode root = mapper.createObjectNode();
        root.put("msgId", UUID.randomUUID().toString());
        root.put("version", "1.0");
        root.put("stationCode", request.getStationCode());
        if (request.getDeviceCode() != null && !request.getDeviceCode().isBlank()) {
            root.put("deviceCode", request.getDeviceCode());
        }
        root.put("collectTime", collectTime.format(TIME_FORMAT));
        root.put("source", source.getCode());

        ObjectNode data = root.putObject("data");
        data.put("ph", request.getPh());
        data.put("dissolvedOxygen", request.getDissolvedOxygen());
        data.put("turbidity", request.getTurbidity());
        data.put("ammoniaNitrogen", request.getAmmoniaNitrogen());
        data.put("waterTemperature", request.getWaterTemperature());

        String topic = "water/" + request.getStationCode() + "/quality";
        return parser.parse(topic, mapper.valueToTree(root).toString());
    }
}

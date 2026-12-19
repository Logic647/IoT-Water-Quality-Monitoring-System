package com.watermonitor.ingest.simulate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.watermonitor.common.model.Indicator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 仿真报文生成器（成员 A）。
 *
 * <p>按《报文格式规范》§3 生成与真实硬件一致的 JSON 报文：五指标齐全、来源
 * {@code SIM}、采集时间为东八区当前时间。场景值域与规范 §7 示例对齐：</p>
 * <ul>
 *     <li>正常：pH 6.5–8.5、溶解氧 5.5–9.0、浊度 5–25、氨氮 0.1–0.9（均达Ⅲ类）；</li>
 *     <li>单因子超标：仅氨氮 &gt;1.0，其余正常；</li>
 *     <li>多因子超标：pH &gt;9、溶解氧 &lt;5、浊度 &gt;100、氨氮 &gt;1.0；</li>
 *     <li>连续超标后恢复：按“正常→超标×3→正常”循环；</li>
 *     <li>超量程非法：pH &gt;14（超出物理量程，用于验证 E04 丢弃）。</li>
 * </ul>
 *
 * <p>温度不设类别界限，各场景均保持在 -5–60 的正常区间内。</p>
 *
 * @since 1.0
 */
public class MessageGenerator {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 连续超标场景的步进序列：0 正常，1–3 超标，4 正常，随后循环。 */
    private static final SimulationScenario[] CONTINUOUS_PATTERN = {
            SimulationScenario.NORMAL,
            SimulationScenario.MULTI_FACTOR_EXCEED,
            SimulationScenario.MULTI_FACTOR_EXCEED,
            SimulationScenario.MULTI_FACTOR_EXCEED,
            SimulationScenario.NORMAL
    };

    private final ObjectMapper mapper = new ObjectMapper();
    private final Random random;
    private final Map<String, Integer> stationStep = new ConcurrentHashMap<>();

    public MessageGenerator() {
        this(new Random());
    }

    /** 注入随机源，便于测试用固定种子复现。 */
    public MessageGenerator(Random random) {
        this.random = random == null ? new Random() : random;
    }

    /** 按站点配置生成一条报文，采集时间取当前时钟。 */
    public String generate(SimulationStationConfig config) {
        return generate(config.getStationCode(), config.getDeviceCode(),
                config.getScenario(), LocalDateTime.now());
    }

    public String generate(String stationCode, String deviceCode,
                           SimulationScenario scenario, LocalDateTime collectTime) {
        SimulationScenario effective = effectiveScenario(stationCode, scenario);
        ObjectNode root = mapper.createObjectNode();
        root.put("msgId", UUID.randomUUID().toString());
        root.put("version", "1.0");
        root.put("stationCode", stationCode);
        if (deviceCode != null && !deviceCode.isBlank()) {
            root.put("deviceCode", deviceCode);
        }
        root.put("collectTime", collectTime.format(TIME_FORMAT));
        root.put("source", "SIM");

        ObjectNode data = root.putObject("data");
        for (Indicator indicator : Indicator.values()) {
            data.put(indicator.getJsonField(), valueOf(indicator, effective));
        }
        return mapper.valueToTree(root).toString();
    }

    /** 把单站场景解析为“这一条该用哪个场景”，处理连续超标的状态机。 */
    private SimulationScenario effectiveScenario(String stationCode, SimulationScenario scenario) {
        if (scenario != SimulationScenario.CONTINUOUS_EXCEED) {
            return scenario;
        }
        int step = stationStep.getOrDefault(stationCode, 0);
        SimulationScenario resolved = CONTINUOUS_PATTERN[step];
        stationStep.put(stationCode, (step + 1) % CONTINUOUS_PATTERN.length);
        return resolved;
    }

    private double valueOf(Indicator indicator, SimulationScenario scenario) {
        return switch (scenario) {
            case NORMAL, STOP_REPORTING -> normalValue(indicator);
            case SINGLE_FACTOR_EXCEED -> indicator == Indicator.AMMONIA_NITROGEN
                    ? exceedValue(indicator) : normalValue(indicator);
            case MULTI_FACTOR_EXCEED -> multiExceedValue(indicator);
            case OUT_OF_RANGE -> indicator == Indicator.PH
                    ? round(15.0 + random.nextDouble() * 1.0, indicator.getScale())
                    : normalValue(indicator);
            case CONTINUOUS_EXCEED -> normalValue(indicator);
        };
    }

    private double normalValue(Indicator indicator) {
        return switch (indicator) {
            case PH -> round(6.5 + random.nextDouble() * 2.0, indicator.getScale());
            case DISSOLVED_OXYGEN -> round(5.5 + random.nextDouble() * 3.5, indicator.getScale());
            case TURBIDITY -> round(5.0 + random.nextDouble() * 20.0, indicator.getScale());
            case AMMONIA_NITROGEN -> round(0.1 + random.nextDouble() * 0.8, indicator.getScale());
            case WATER_TEMPERATURE -> round(10.0 + random.nextDouble() * 20.0, indicator.getScale());
        };
    }

    private double exceedValue(Indicator indicator) {
        return switch (indicator) {
            case PH -> round(9.0 + random.nextDouble() * 2.0, indicator.getScale());
            case DISSOLVED_OXYGEN -> round(2.0 + random.nextDouble() * 2.5, indicator.getScale());
            case TURBIDITY -> round(150.0 + random.nextDouble() * 250.0, indicator.getScale());
            case AMMONIA_NITROGEN -> round(1.5 + random.nextDouble() * 3.5, indicator.getScale());
            case WATER_TEMPERATURE -> normalValue(indicator);
        };
    }

    private double multiExceedValue(Indicator indicator) {
        return switch (indicator) {
            case PH, DISSOLVED_OXYGEN, TURBIDITY, AMMONIA_NITROGEN -> exceedValue(indicator);
            case WATER_TEMPERATURE -> normalValue(indicator);
        };
    }

    private static double round(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP).doubleValue();
    }
}

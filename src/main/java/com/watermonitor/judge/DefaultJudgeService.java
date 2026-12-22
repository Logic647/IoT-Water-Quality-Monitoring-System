package com.watermonitor.judge;

import com.watermonitor.archive.StationArchiveService;
import com.watermonitor.common.exception.StandardNotConfiguredException;
import com.watermonitor.common.exception.StationNotFoundException;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeMethod;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.judge.rule.SingleFactorRule;
import com.watermonitor.judge.rule.WaterJudgeRule;
import com.watermonitor.judge.rule.WeightedScoreRule;
import com.watermonitor.judge.standard.StandardConfigService;
import com.watermonitor.judge.standard.WaterQualityStandard;

import java.util.EnumMap;
import java.util.Map;

/**
 * 判定服务默认实现（成员 B2）。
 *
 * <p>职责：按站点水体类型选择标准 → 按当前判定方式选择策略 → 返回 {@link JudgeResult}。
 * 这是 B2 对外的唯一入口实现，B3/C 只依赖 {@link JudgeService} 接口，看不到本类的存在。</p>
 *
 * <p><b>设计要点：</b></p>
 * <ul>
 *     <li>两个策略实例（单因子 / 综合评分）在构造时就建好，按 {@code judgeMethod} 分派；</li>
 *     <li>{@code stationArchive} 与 {@code standardConfig} 通过 setter 注入，方便单测与主程序装配；</li>
 *     <li>纯函数入口 {@code judge(record, standard, method)} 不依赖外部服务，最适合单元测试。</li>
 * </ul>
 *
 * @since 1.0
 */
public class DefaultJudgeService implements JudgeService {

    /** 当前判定方式，默认单因子（功能7：可切换，界面需显示当前方式）。 */
    private JudgeMethod judgeMethod = JudgeMethod.SINGLE_FACTOR;

    /** 综合评分权重：默认五项等权，各 1/5（值之和为 1）。 */
    private Map<Indicator, Double> weights = defaultWeights();

    /** 单因子策略实例（无状态，可复用）。 */
    private final WaterJudgeRule singleFactorRule = new SingleFactorRule();

    /** 综合评分策略实例（无状态，可复用）。 */
    private final WeightedScoreRule weightedScoreRule = new WeightedScoreRule();

    /** 站点档案服务（B1），用于 judge(record) 时取站点水体类型；可延迟注入。 */
    private StationArchiveService stationArchive;

    /** 标准配置服务（B2），用于按水体类型取对应标准；可延迟注入。 */
    private StandardConfigService standardConfig;

    // ---------- 装配（依赖注入） ----------

    /** 注入站点档案服务（B1 提供）。 */
    public void setStationArchive(StationArchiveService stationArchive) {
        this.stationArchive = stationArchive;
    }

    /** 注入标准配置服务（B2 提供）。 */
    public void setStandardConfig(StandardConfigService standardConfig) {
        this.standardConfig = standardConfig;
    }

    // ---------- JudgeService 接口实现 ----------

    /** 用当前判定方式判定：先按站点水体类型取标准，再分派策略。 */
    @Override
    public JudgeResult judge(WaterQualityRecord record) {
        return judge(record, judgeMethod);   // 走"临时指定方式"的重载，方式=当前方式
    }

    /** 临时指定判定方式判定（用于两种方式对比测试），标准按站点水体类型自动获取。 */
    @Override
    public JudgeResult judge(WaterQualityRecord record, JudgeMethod method) {
        requireInjected();   // 确保依赖已注入
        // 1) 取站点：站点不存在抛 StationNotFoundException
        WaterStation station = stationArchive.findByCode(record.getStationCode())
                .orElseThrow(() -> new StationNotFoundException(record.getStationCode()));
        // 2) 按站点水体类型取标准：未配置抛 StandardNotConfiguredException
        WaterQualityStandard standard = standardConfig.findStandard(station.getWaterBodyType())
                .orElseThrow(() -> new StandardNotConfiguredException(station.getWaterBodyType()));
        // 3) 用指定方式判定
        return judge(record, standard, method);
    }

    /** 完全指定标准与方式，纯函数式入口（不依赖外部服务，便于单测）。 */
    @Override
    public JudgeResult judge(WaterQualityRecord record, WaterQualityStandard standard, JudgeMethod method) {
        if (record == null) {
            throw new IllegalArgumentException("record 不能为 null");
        }
        if (standard == null) {
            throw new IllegalArgumentException("standard 不能为 null");
        }
        JudgeMethod useMethod = method == null ? judgeMethod : method;   // 未指定则用当前方式
        return ruleOf(useMethod).judge(record, standard);               // 分派到对应策略
    }

    @Override
    public JudgeMethod getJudgeMethod() {
        return judgeMethod;
    }

    /** 切换判定方式：只改字段，仅对之后到达的数据生效，历史记录结论保持不变。 */
    @Override
    public void setJudgeMethod(JudgeMethod method) {
        if (method == null) {
            throw new IllegalArgumentException("判定方式不能为 null");
        }
        this.judgeMethod = method;
    }

    @Override
    public Map<Indicator, Double> getWeights() {
        return weights;
    }

    /** 设置综合评分权重；会做基本校验（非空、五项齐全、和接近 1）。 */
    @Override
    public void setWeights(Map<Indicator, Double> weights) {
        if (weights == null) {
            throw new IllegalArgumentException("权重不能为 null");
        }
        Map<Indicator, Double> copy = new EnumMap<>(Indicator.class);
        double sum = 0.0;
        for (Indicator indicator : Indicator.values()) {
            Double w = weights.get(indicator);
            if (w == null) {
                throw new IllegalArgumentException("缺少指标权重：" + indicator);
            }
            copy.put(indicator, w);
            sum += w;
        }
        if (Math.abs(sum - 1.0) > 1e-6) {   // 权重之和必须为 1（允许浮点误差）
            throw new IllegalArgumentException("权重之和必须为 1，当前为 " + sum);
        }
        this.weights = copy;
        // 把权重同步给综合评分策略，否则 setWeights 对评分毫无影响（缺陷修复）
        weightedScoreRule.setWeights(copy);
    }

    // ---------- 内部辅助 ----------

    /** 按判定方式返回对应策略实例。 */
    private WaterJudgeRule ruleOf(JudgeMethod method) {
        return switch (method) {
            case SINGLE_FACTOR -> singleFactorRule;    // 单因子
            case WEIGHTED_SCORE -> weightedScoreRule;  // 综合评分
        };
    }

    /** 检查 judge(record)/judge(record,method) 所需的依赖是否已注入。 */
    private void requireInjected() {
        if (stationArchive == null) {
            throw new IllegalStateException("未注入 StationArchiveService，请先 setStationArchive(...)");
        }
        if (standardConfig == null) {
            throw new IllegalStateException("未注入 StandardConfigService，请先 setStandardConfig(...)");
        }
    }

    /** 默认权重：五项等权，各 1/5。 */
    private static Map<Indicator, Double> defaultWeights() {
        Map<Indicator, Double> map = new EnumMap<>(Indicator.class);
        double each = 1.0 / Indicator.values().length;
        for (Indicator indicator : Indicator.values()) {
            map.put(indicator, each);
        }
        return map;
    }
}

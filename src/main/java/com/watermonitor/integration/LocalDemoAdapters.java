package com.watermonitor.integration;

import com.watermonitor.archive.ArchiveChangeListener;
import com.watermonitor.archive.StationArchiveService;
import com.watermonitor.archive.StationDeleteImpact;
import com.watermonitor.common.exception.DuplicateStationCodeException;
import com.watermonitor.common.exception.StationNotFoundException;
import com.watermonitor.common.model.ExceedItem;
import com.watermonitor.common.model.Indicator;
import com.watermonitor.common.model.JudgeMethod;
import com.watermonitor.common.model.JudgeResult;
import com.watermonitor.common.model.WaterBodyType;
import com.watermonitor.common.model.WaterQualityClass;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.judge.JudgeService;
import com.watermonitor.judge.standard.IndicatorLimit;
import com.watermonitor.judge.standard.WaterQualityStandard;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 在 B1/B2 正式实现接入前用于整机联调与演示的内置适配实现（遵循 B1/B2 冻结接口，可随时一键替换）。
 *
 * <p>位于 {@code integration} 包而非 {@code archive}/{@code judge} 包，
 * 避免与负责 B1、B2 同学的实现类名冲突。</p>
 */
public final class LocalDemoAdapters {

    private LocalDemoAdapters() {
    }

    /** 默认演示站点清单（覆盖任务书全部 4 类水体）。 */
    public static List<WaterStation> defaultStations() {
        return List.of(
                new WaterStation("ST-RV-001", "清河河道1号站", "清河桥东断面",
                        WaterBodyType.RIVER, "太湖流域", "张明"),
                new WaterStation("ST-LK-002", "太湖生态2号站", "梅梁湾湖心浮标",
                        WaterBodyType.LAKE, "太湖流域", "李雪"),
                new WaterStation("ST-RS-003", "云山水库3号站", "大坝取水口北侧",
                        WaterBodyType.RESERVOIR, "长江下游流域", "王磊"),
                new WaterStation("ST-DW-001", "锡南水源地1号站", "一级保护区取水口",
                        WaterBodyType.DRINKING_WATER_SOURCE, "太湖流域", "赵敏"));
    }

    /** 按 GB 3838 地表水环境质量标准构建四类水体的内置参考标准。 */
    public static Map<WaterBodyType, WaterQualityStandard> defaultStandards() {
        Map<WaterBodyType, WaterQualityStandard> map = new EnumMap<>(WaterBodyType.class);
        map.put(WaterBodyType.RIVER, buildStandard(WaterBodyType.RIVER,
                "地表水环境质量标准（河道·对照Ⅲ类）", WaterQualityClass.III,
                new double[]{1.0, 1.5, 2.0}, new double[]{6.0, 9.0}));
        map.put(WaterBodyType.LAKE, buildStandard(WaterBodyType.LAKE,
                "地表水环境质量标准（湖泊·对照Ⅲ类）", WaterQualityClass.III,
                new double[]{0.8, 1.2, 1.8}, new double[]{6.0, 8.8}));
        map.put(WaterBodyType.RESERVOIR, buildStandard(WaterBodyType.RESERVOIR,
                "地表水环境质量标准（水库·对照Ⅱ类）", WaterQualityClass.II,
                new double[]{0.5, 1.0, 1.5}, new double[]{6.5, 8.5}));
        map.put(WaterBodyType.DRINKING_WATER_SOURCE, buildStandard(WaterBodyType.DRINKING_WATER_SOURCE,
                "饮用水源地水质标准（对照Ⅱ类）", WaterQualityClass.II,
                new double[]{0.5, 0.8, 1.2}, new double[]{6.5, 8.5}));
        return map;
    }

    private static WaterQualityStandard buildStandard(WaterBodyType type, String name,
                                                      WaterQualityClass evalClass,
                                                      double[] nhIIItoV, double[] phRange) {
        WaterQualityStandard std = new WaterQualityStandard(type, name);
        std.setEvaluationClass(evalClass);

        // Ⅰ类
        setClass(std, WaterQualityClass.I, phRange[0], phRange[1], 7.5, 10.0, 0.15, 20.0);
        // Ⅱ类
        setClass(std, WaterQualityClass.II, phRange[0], phRange[1], 6.0, 25.0, nhIIItoV[0], 24.0);
        // Ⅲ类
        setClass(std, WaterQualityClass.III, phRange[0], phRange[1], 5.0, 50.0, nhIIItoV[1], 28.0);
        // Ⅳ类
        setClass(std, WaterQualityClass.IV, 5.5, 9.2, 3.0, 100.0, nhIIItoV[2], 32.0);
        // Ⅴ类
        setClass(std, WaterQualityClass.V, 5.0, 9.5, 2.0, 200.0, 3.0, 35.0);
        // 劣Ⅴ类（兜底边界）
        setClass(std, WaterQualityClass.INFERIOR_V, 0.0, 14.0, 0.0, 1000.0, 50.0, 60.0);
        return std;
    }

    private static void setClass(WaterQualityStandard std, WaterQualityClass cls,
                                 double phLow, double phHigh, double doLow,
                                 double turbidityHigh, double ammoniaHigh, double tempHigh) {
        std.setLimit(cls, Indicator.PH, IndicatorLimit.range(phLow, phHigh));
        std.setLimit(cls, Indicator.DISSOLVED_OXYGEN, IndicatorLimit.lower(doLow));
        std.setLimit(cls, Indicator.TURBIDITY, IndicatorLimit.upper(turbidityHigh));
        std.setLimit(cls, Indicator.AMMONIA_NITROGEN, IndicatorLimit.upper(ammoniaHigh));
        std.setLimit(cls, Indicator.WATER_TEMPERATURE, IndicatorLimit.upper(tempHigh));
    }

    /** 内存站点档案适配器（B1 接入前用于整机联调）。 */
    public static final class DemoStationArchive implements StationArchiveService {

        private final Map<String, WaterStation> stations = new ConcurrentHashMap<>();
        private final List<ArchiveChangeListener> listeners = new CopyOnWriteArrayList<>();

        public void restore(Collection<WaterStation> loaded) {
            stations.clear();
            if (loaded != null) {
                for (WaterStation s : loaded) {
                    if (s != null && s.getStationCode() != null) {
                        stations.put(s.getStationCode(), s);
                    }
                }
            }
        }

        @Override
        public WaterStation addStation(WaterStation station) {
            Objects.requireNonNull(station, "station 不能为空");
            if (stations.putIfAbsent(station.getStationCode(), station) != null) {
                throw new DuplicateStationCodeException(station.getStationCode());
            }
            listeners.forEach(l -> l.onStationChanged(station));
            return station;
        }

        @Override
        public WaterStation updateStation(WaterStation station) {
            Objects.requireNonNull(station, "station 不能为空");
            if (!stations.containsKey(station.getStationCode())) {
                throw new StationNotFoundException(station.getStationCode());
            }
            stations.put(station.getStationCode(), station);
            listeners.forEach(l -> l.onStationChanged(station));
            return station;
        }

        @Override
        public StationDeleteImpact previewDelete(String stationCode) {
            if (!stations.containsKey(stationCode)) {
                throw new StationNotFoundException(stationCode);
            }
            return new StationDeleteImpact(stationCode, List.of());
        }

        @Override
        public void deleteStation(String stationCode, boolean cascade) {
            if (stations.remove(stationCode) == null) {
                throw new StationNotFoundException(stationCode);
            }
            listeners.forEach(l -> l.onStationDeleted(stationCode));
        }

        @Override
        public Optional<WaterStation> findByCode(String stationCode) {
            return stationCode == null ? Optional.empty() : Optional.ofNullable(stations.get(stationCode));
        }

        @Override
        public List<WaterStation> findAll() {
            List<WaterStation> list = new ArrayList<>(stations.values());
            list.sort((a, b) -> String.valueOf(a.getStationCode()).compareTo(String.valueOf(b.getStationCode())));
            return list;
        }

        @Override
        public boolean exists(String stationCode) {
            return stationCode != null && stations.containsKey(stationCode);
        }

        @Override
        public void addListener(ArchiveChangeListener listener) {
            if (listener != null) {
                listeners.add(listener);
            }
        }
    }

    /** 判定服务适配器（支持单因子/综合评分双策略实时切换，B2 接入前用于联调演示）。 */
    public static final class DemoJudgeAdapter implements JudgeService {

        private final StationArchiveService stationArchive;
        private final Map<WaterBodyType, WaterQualityStandard> standards;
        private volatile JudgeMethod judgeMethod = JudgeMethod.SINGLE_FACTOR;
        private volatile Map<Indicator, Double> weights = defaultWeights();

        public DemoJudgeAdapter(StationArchiveService stationArchive,
                                Map<WaterBodyType, WaterQualityStandard> standards) {
            this.stationArchive = Objects.requireNonNull(stationArchive);
            this.standards = new EnumMap<>(WaterBodyType.class);
            this.standards.putAll(standards == null || standards.isEmpty() ? defaultStandards() : standards);
        }

        private static Map<Indicator, Double> defaultWeights() {
            Map<Indicator, Double> w = new EnumMap<>(Indicator.class);
            w.put(Indicator.PH, 0.20);
            w.put(Indicator.DISSOLVED_OXYGEN, 0.28);
            w.put(Indicator.TURBIDITY, 0.17);
            w.put(Indicator.AMMONIA_NITROGEN, 0.25);
            w.put(Indicator.WATER_TEMPERATURE, 0.10);
            return w;
        }

        public WaterQualityStandard standardForStation(String stationCode) {
            WaterBodyType type = stationArchive.findByCode(stationCode)
                    .map(WaterStation::getWaterBodyType)
                    .orElse(WaterBodyType.RIVER);
            return standards.getOrDefault(type, standards.values().iterator().next());
        }

        @Override
        public JudgeResult judge(WaterQualityRecord record) {
            return judge(record, standardForStation(record.getStationCode()), judgeMethod);
        }

        @Override
        public JudgeResult judge(WaterQualityRecord record, JudgeMethod method) {
            return judge(record, standardForStation(record.getStationCode()), method);
        }

        @Override
        public JudgeResult judge(WaterQualityRecord record, WaterQualityStandard standard, JudgeMethod method) {
            JudgeMethod activeMethod = method == null ? JudgeMethod.SINGLE_FACTOR : method;
            WaterQualityClass evalClass = standard.getEvaluationClass() == null
                    ? WaterQualityClass.III : standard.getEvaluationClass();

            // 1. 逐项计算单指标类别 + 归一化得分 + 超标因子
            WaterQualityClass worstClass = WaterQualityClass.I;
            double weightedScore = 0.0;
            double totalWeight = 0.0;
            List<ExceedItem> exceedItems = new ArrayList<>();

            for (Indicator indicator : Indicator.values()) {
                double val = record.valueOf(indicator);
                WaterQualityClass cls = classifyIndicator(indicator, val, standard);
                if (cls.isWorseThan(worstClass)) {
                    worstClass = cls;
                }
                double subScore = scoreForClass(cls, indicator, val, standard);
                double w = weights.getOrDefault(indicator, 0.20);
                weightedScore += subScore * w;
                totalWeight += w;

                IndicatorLimit evalLimit = standard.evaluationLimit(indicator);
                if (evalLimit != null && evalLimit.isExceeded(val)) {
                    exceedItems.add(new ExceedItem(
                            indicator,
                            val,
                            evalLimit.violatedLimit(val),
                            evalLimit.exceedMultiple(val),
                            evalClass));
                }
            }

            double finalScore = totalWeight <= 0.0 ? 0.0 : Math.round((weightedScore / totalWeight) * 100.0) / 100.0;
            WaterQualityClass finalCategory = activeMethod == JudgeMethod.SINGLE_FACTOR
                    ? worstClass
                    : mapScoreToClass(finalScore);
            boolean exceeded = finalCategory.isWorseThan(evalClass) || !exceedItems.isEmpty();

            return new JudgeResult(
                    record.getStationCode(),
                    record.getCollectTime(),
                    activeMethod,
                    finalCategory,
                    exceeded,
                    exceedItems,
                    finalScore,
                    standard.getStandardName(),
                    evalClass);
        }

        private WaterQualityClass classifyIndicator(Indicator indicator, double val, WaterQualityStandard std) {
            WaterQualityClass[] ordered = {
                    WaterQualityClass.I, WaterQualityClass.II, WaterQualityClass.III,
                    WaterQualityClass.IV, WaterQualityClass.V
            };
            for (WaterQualityClass cls : ordered) {
                IndicatorLimit limit = std.getLimit(cls, indicator);
                if (limit != null && !limit.isExceeded(val)) {
                    return cls;
                }
            }
            return WaterQualityClass.INFERIOR_V;
        }

        private double scoreForClass(WaterQualityClass cls, Indicator indicator,
                                     double val, WaterQualityStandard std) {
            double base = switch (cls) {
                case I -> 96.0;
                case II -> 86.0;
                case III -> 74.0;
                case IV -> 58.0;
                case V -> 42.0;
                case INFERIOR_V -> 20.0;
            };
            IndicatorLimit evalLimit = std.evaluationLimit(indicator);
            if (evalLimit != null && evalLimit.isExceeded(val)) {
                double penalty = Math.min(20.0, evalLimit.exceedMultiple(val) * 15.0);
                return Math.max(0.0, base - penalty);
            }
            return base;
        }

        private WaterQualityClass mapScoreToClass(double score) {
            if (score >= 90.0) {
                return WaterQualityClass.I;
            }
            if (score >= 80.0) {
                return WaterQualityClass.II;
            }
            if (score >= 70.0) {
                return WaterQualityClass.III;
            }
            if (score >= 55.0) {
                return WaterQualityClass.IV;
            }
            if (score >= 40.0) {
                return WaterQualityClass.V;
            }
            return WaterQualityClass.INFERIOR_V;
        }

        @Override
        public JudgeMethod getJudgeMethod() {
            return judgeMethod;
        }

        @Override
        public void setJudgeMethod(JudgeMethod method) {
            if (method != null) {
                this.judgeMethod = method;
            }
        }

        @Override
        public Map<Indicator, Double> getWeights() {
            return new EnumMap<>(weights);
        }

        @Override
        public void setWeights(Map<Indicator, Double> weights) {
            if (weights != null && !weights.isEmpty()) {
                this.weights = new EnumMap<>(weights);
            }
        }
    }
}

package com.watermonitor.common.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 判定结果，是 B2→B3/C 的唯一下行数据结构。
 *
 * <p>B2 冻结本结构与 {@code JudgeService} API；B3 只消费本结构生成告警，
 * C 只消费本结构展示类别、超标因子与评分。</p>
 *
 * @since 1.0
 */
public class JudgeResult {

    private String stationCode;
    private LocalDateTime collectTime;
    private JudgeMethod judgeMethod;
    private WaterQualityClass category;
    private boolean exceeded;
    private List<ExceedItem> exceedItems = new ArrayList<>();
    private Double score;
    private String standardName;
    private WaterQualityClass evaluationClass;
    private LocalDateTime judgeTime;

    public JudgeResult() {
    }

    public JudgeResult(String stationCode, LocalDateTime collectTime, JudgeMethod judgeMethod,
                       WaterQualityClass category, boolean exceeded,
                       List<ExceedItem> exceedItems, Double score,
                       String standardName, WaterQualityClass evaluationClass) {
        this.stationCode = stationCode;
        this.collectTime = collectTime;
        this.judgeMethod = judgeMethod;
        this.category = category;
        this.exceeded = exceeded;
        this.exceedItems = exceedItems == null ? new ArrayList<>() : new ArrayList<>(exceedItems);
        this.score = score;
        this.standardName = standardName;
        this.evaluationClass = evaluationClass;
        this.judgeTime = LocalDateTime.now();
    }

    public String getStationCode() {
        return stationCode;
    }

    public void setStationCode(String stationCode) {
        this.stationCode = stationCode;
    }

    public LocalDateTime getCollectTime() {
        return collectTime;
    }

    public void setCollectTime(LocalDateTime collectTime) {
        this.collectTime = collectTime;
    }

    public JudgeMethod getJudgeMethod() {
        return judgeMethod;
    }

    public void setJudgeMethod(JudgeMethod judgeMethod) {
        this.judgeMethod = judgeMethod;
    }

    /** 计算得到的水质类别。 */
    public WaterQualityClass getCategory() {
        return category;
    }

    public void setCategory(WaterQualityClass category) {
        this.category = category;
    }

    /** 是否劣于标准配置的评价类别。 */
    public boolean isExceeded() {
        return exceeded;
    }

    public void setExceeded(boolean exceeded) {
        this.exceeded = exceeded;
    }

    /** 超标因子列表；未超标时为空列表，不会返回 {@code null}。 */
    public List<ExceedItem> getExceedItems() {
        return exceedItems;
    }

    public void setExceedItems(List<ExceedItem> exceedItems) {
        this.exceedItems = exceedItems == null ? new ArrayList<>() : new ArrayList<>(exceedItems);
    }

    /**
     * 综合评分，0–100，越高越好。
     *
     * <p>无论当前采用单因子还是综合评分方式都必须计算：单因子方式下它不参与类别判定，
     * 但仍用于站点排名与趋势统计。</p>
     */
    public Double getScore() {
        return score;
    }

    public void setScore(Double score) {
        this.score = score;
    }

    /** 适用的标准名称，如“地表水环境质量标准（河道）”。 */
    public String getStandardName() {
        return standardName;
    }

    public void setStandardName(String standardName) {
        this.standardName = standardName;
    }

    /** 判定超标时对照的评价类别，如 Ⅲ类。 */
    public WaterQualityClass getEvaluationClass() {
        return evaluationClass;
    }

    public void setEvaluationClass(WaterQualityClass evaluationClass) {
        this.evaluationClass = evaluationClass;
    }

    public LocalDateTime getJudgeTime() {
        return judgeTime;
    }

    public void setJudgeTime(LocalDateTime judgeTime) {
        this.judgeTime = judgeTime;
    }

    @Override
    public String toString() {
        return "JudgeResult{" + stationCode + " @ " + collectTime
                + ", method=" + judgeMethod + ", category=" + category
                + ", exceeded=" + exceeded + ", score=" + score + '}';
    }
}

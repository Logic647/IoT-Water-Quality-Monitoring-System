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

    private String stationCode;                       // 站点编号
    private LocalDateTime collectTime;                // 采集时间（与原始记录对应）
    private JudgeMethod judgeMethod;                  // 采用的判定方式（单因子 / 综合评分）
    private WaterQualityClass category;               // 计算得到的水质类别
    private boolean exceeded;                         // 是否超标（劣于评价类别）
    private List<ExceedItem> exceedItems = new ArrayList<>(); // 超标因子明细（不超标时为空）
    private Double score;                             // 综合评分 0~100，越高越好
    private String standardName;                      // 适用的标准名称
    private WaterQualityClass evaluationClass;        // 超标时对照的评价类别
    private LocalDateTime judgeTime;                  // 判定发生的时间

    /** 无参构造：供反序列化创建空对象用。 */
    public JudgeResult() {
    }

    /** 全参构造：一次性填充一个完整判定结果，并记录判定时间。 */
    public JudgeResult(String stationCode, LocalDateTime collectTime, JudgeMethod judgeMethod,
                       WaterQualityClass category, boolean exceeded,
                       List<ExceedItem> exceedItems, Double score,
                       String standardName, WaterQualityClass evaluationClass) {
        this.stationCode = stationCode;        // 站点编号
        this.collectTime = collectTime;        // 采集时间
        this.judgeMethod = judgeMethod;        // 判定方式
        this.category = category;              // 水质类别
        this.exceeded = exceeded;              // 是否超标
        this.exceedItems = exceedItems == null ? new ArrayList<>() : new ArrayList<>(exceedItems); // 空则给空列表
        this.score = score;                    // 综合评分
        this.standardName = standardName;      // 标准名称
        this.evaluationClass = evaluationClass;// 评价类别
        this.judgeTime = LocalDateTime.now();  // 记录当前时间为判定时间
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

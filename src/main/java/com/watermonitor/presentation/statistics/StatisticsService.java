package com.watermonitor.presentation.statistics;

import com.watermonitor.common.model.CategoryShare;
import com.watermonitor.common.model.ExceedFactorStatistic;
import com.watermonitor.common.model.StationScore;
import com.watermonitor.common.model.StationStatistics;
import com.watermonitor.common.query.StatisticsQuery;

import java.util.List;

/**
 * 统计服务（成员 C，任务书功能 10）。
 *
 * <h2>它负责什么</h2>
 * <p>对查询范围内的记录做聚合，输出四类结果：单站点统计、类别占比、
 * 超标因子分布、站点评分。它只读记录，不生成告警、不排名；名次由 B3 的
 * {@code RankingService} 负责。</p>
 *
 * <h2>统计口径（冻结，报告里要写清楚）</h2>
 * <table border="1">
 *     <caption>各项指标的分母</caption>
 *     <tr><th>指标</th><th>分子</th><th>分母</th></tr>
 *     <tr><td>监测次数 totalCount</td><td>范围内全部记录</td><td>—</td></tr>
 *     <tr><td>超标次数 exceedCount</td><td>{@code exceeded == TRUE} 的记录</td><td>—</td></tr>
 *     <tr><td>超标率 exceedRate</td><td>超标次数</td><td>监测次数；0 条时为 0</td></tr>
 *     <tr><td>指标均值/最大值</td><td>该指标全部实测值</td><td>有值的记录数（本系统五项必填，通常等于总条数）</td></tr>
 *     <tr><td>类别占比</td><td>该类别记录数</td><td>{@code category != null} 的记录数</td></tr>
 *     <tr><td>超标因子占比</td><td>含该因子的超标记录数</td><td>超标记录数</td></tr>
 *     <tr><td>站点综合评分</td><td>{@code score} 非空记录的算术平均</td><td>参与评分的记录数</td></tr>
 * </table>
 *
 * <h2>一个算例</h2>
 * <p>假设查询范围内只有 3 条记录：</p>
 * <pre>
 * 记录1：exceeded=true,  category=Ⅳ类, score=60, pH=8.5, DO=4.0
 * 记录2：exceeded=false, category=Ⅱ类, score=90, pH=7.2, DO=7.0
 * 记录3：exceeded=null,  category=null, score=null, pH=7.6, DO=6.5（未判定）
 * </pre>
 * <ul>
 *     <li>监测次数 = 3；超标次数 = 1；超标率 = 1/3 ≈ 33.3%；</li>
 *     <li>类别占比分母 = 2（记录3 未判定，不参与），Ⅳ类 50%、Ⅱ类 50%；</li>
 *     <li>超标因子占比分母 = 1（只统计超标记录），每个因子最多计 1 次；</li>
 *     <li>站点综合评分 = (60 + 90) / 2 = 75；参与评分样本数 = 2；</li>
 *     <li>指标均值用 3 条记录算，因为五项指标都有实测值。</li>
 * </ul>
 *
 * <h2>返回值约定</h2>
 * <ul>
 *     <li>{@link #categoryShares} 固定返回 6 个类别（Ⅰ–劣Ⅴ），没有数据的类别 count=0、
 *         ratio=0，保证饼图图例稳定；</li>
 *     <li>{@link #exceedFactorStatistics} 固定返回 5 个指标，按
 *         {@code Indicator} 声明顺序，没有超标时 count=0、ratio=0；</li>
 *     <li>所有 ratio 都是 0–1 的小数，界面显示百分比时再乘 100；</li>
 *     <li>无数据时返回空列表或全 0 结构，不返回 {@code null}。</li>
 * </ul>
 *
 * <h2>推荐实现步骤</h2>
 * <ol>
 *     <li>用 {@code RecordQueryService.query} 或内存缓存拿到范围内记录；</li>
 *     <li>先按 stationCode 分组（{@code Collectors.groupingBy}）；</li>
 *     <li>每组一次遍历同时累加 total、exceed、五项指标的 sum/max/count；</li>
 *     <li>类别占比、超标因子各自单独遍历一次，逻辑更清楚；</li>
 *     <li>评分用 {@code mapToDouble(WaterQualityRecord::getScore)} 前先过滤 null。</li>
 * </ol>
 *
 * <h2>常见错误</h2>
 * <ul>
 *     <li>{@code exceedCount / totalCount} 两个 int 直接相除，得到 0；要先转 double；</li>
 *     <li>把未判定记录算进类别占比分母，导致百分比偏小；</li>
 *     <li>同一条记录有多个超标因子时，因子 count 重复累加；应按“记录”去重；</li>
 *     <li>用 {@code record.getExceeded() == true} 判断，未判定记录会 NPE；用
 *         {@code Boolean.TRUE.equals(...)}；</li>
 *     <li>把 {@code score == null} 当 0 参与平均，拉低站点排名。</li>
 * </ul>
 *
 * @since 1.0
 */
public interface StatisticsService {

    /**
     * 单站点统计：监测次数、超标次数/率、五项指标均值与最大值。
     *
     * <p>只返回查询范围内有记录的站点，按站点编号升序；指定了
     * {@code query.stationCode} 但无记录时返回空列表。</p>
     *
     * @param query 统计范围；不得为 {@code null}
     * @return 每站一行；无数据返回空列表
     */
    List<StationStatistics> stationStatistics(StatisticsQuery query);

    /**
     * 水质类别占比，用于饼图。
     *
     * <p>固定返回 Ⅰ–劣Ⅴ 六项，按枚举顺序；分母是已判定记录数。
     * 未判定记录不参与，避免把“还没算”误当成某一类。</p>
     *
     * @param query 统计范围
     * @return 6 个类别；无已判定记录时全部 count=0、ratio=0
     */
    List<CategoryShare> categoryShares(StatisticsQuery query);

    /**
     * 超标因子分布，用于柱状图。
     *
     * <p>固定返回 5 个指标，按 {@code Indicator} 声明顺序；分母是超标记录数。
     * 同一条记录即使重复列出同一因子，也只计 1 次。</p>
     *
     * @param query 统计范围
     * @return 5 个指标；无超标记录时全部 count=0、ratio=0
     */
    List<ExceedFactorStatistic> exceedFactorStatistics(StatisticsQuery query);

    /**
     * 站点综合评分，供 B3 的 {@code RankingService} 排序，C 不自行决定名次。
     *
     * <p>每个有记录的站点一行：</p>
     * <ul>
     *     <li>{@code score}：该站点查询范围内非空 score 的算术平均；全部为空则为 {@code null}；</li>
     *     <li>{@code sampleCount}：参与评分的记录数（score 非空），不是总记录数；</li>
     *     <li>{@code category}：该站点最后一条已判定记录的类别（collectTime 最大）；</li>
     *     <li>返回列表无需排序，B3 会用 {@code ScoreRankingComparator} 排序。</li>
     * </ul>
     *
     * @param query 统计范围
     * @return 站点评分；无记录返回空列表
     */
    List<StationScore> stationScores(StatisticsQuery query);
}

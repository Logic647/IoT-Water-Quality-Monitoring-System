package com.watermonitor.alert.rank;

import com.watermonitor.common.model.RankingItem;
import com.watermonitor.common.model.StationScore;

import java.util.Collection;
import java.util.List;

/**
 * 站点排名服务（成员 B3）。
 *
 * <p>输入 C 统计出的 {@link StationScore} 列表，按
 * {@link ScoreRankingComparator} 排序并生成名次。并列规则采用竞赛排名：
 * 1、2、2、4；评分缺失的站点排在最后且不参与并列名次。</p>
 *
 * @since 1.0
 */
public interface RankingService {

    List<RankingItem> rank(Collection<StationScore> scores);
}

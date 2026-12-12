package com.watermonitor.common.pipeline;

import com.watermonitor.common.model.ProcessedRecord;
import com.watermonitor.common.model.WaterQualityRecord;

/**
 * 记录处理管道，由集成层实现，把 B2 判定与 B3 告警串起来。
 *
 * <p>约定实现顺序固定为：</p>
 * <ol>
 *     <li>{@code JudgeService.judge(record)} 得到 {@code JudgeResult}；</li>
 *     <li>{@code AlarmEngine.handle(record, result)} 得到新告警；</li>
 *     <li>把判定结论回填到记录（category/exceeded/exceedItems）；</li>
 *     <li>组装 {@link ProcessedRecord} 返回。</li>
 * </ol>
 *
 * <p>A 不直接依赖 B2/B3；C 只消费返回的 {@link ProcessedRecord}。</p>
 *
 * @since 1.0
 */
@FunctionalInterface
public interface RecordProcessor {

    ProcessedRecord process(WaterQualityRecord record);
}

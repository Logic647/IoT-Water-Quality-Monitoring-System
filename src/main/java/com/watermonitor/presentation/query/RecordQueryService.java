package com.watermonitor.presentation.query;

import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.query.RecordQuery;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 监测记录查询服务（成员 C，任务书功能 5/6）。
 *
 * <p>组合条件全部为“与”关系；无匹配时返回空列表，由界面提示“未找到匹配记录”。
 * 结果按采集时间倒序。</p>
 *
 * @since 1.0
 */
public interface RecordQueryService {

    List<WaterQualityRecord> query(RecordQuery query);

    Optional<WaterQualityRecord> findByKey(String stationCode, LocalDateTime collectTime);

    long count(RecordQuery query);
}

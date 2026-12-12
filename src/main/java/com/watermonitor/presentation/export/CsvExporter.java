package com.watermonitor.presentation.export;

import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.RankingItem;
import com.watermonitor.common.model.StationStatistics;
import com.watermonitor.common.model.WaterQualityRecord;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * CSV 导出服务（成员 C，任务书功能 12）。
 *
 * <p>编码 UTF-8（带 BOM，便于 Excel 直接打开中文）；记录导出列顺序与
 * 《报文格式规范》§8.3 一致，并在末尾追加“综合评分”。</p>
 *
 * @since 1.0
 */
public interface CsvExporter {

    void exportRecords(Path file, List<WaterQualityRecord> records) throws IOException;

    void exportStatistics(Path file, List<StationStatistics> statistics) throws IOException;

    void exportAlerts(Path file, List<AlertRecord> alerts) throws IOException;

    void exportRanking(Path file, List<RankingItem> ranking) throws IOException;
}

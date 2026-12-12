package com.watermonitor.presentation.report;

import java.io.IOException;
import java.nio.file.Path;

/**
 * 水质监测月报生成器（成员 C，任务书功能 12）。
 *
 * <p>月报至少包含：监测概况（站点数、记录数、超标数/率）、各站点排名、
 * 类别占比、主要超标因子、告警与处置汇总、典型异常记录。</p>
 *
 * @since 1.0
 */
public interface MonthlyReportGenerator {

    /**
     * 生成指定月份的月报文件。
     *
     * @param year            年份
     * @param month           月份 1–12
     * @param outputDirectory 输出目录
     * @return 实际生成的文件路径
     */
    Path generate(int year, int month, Path outputDirectory) throws IOException;
}

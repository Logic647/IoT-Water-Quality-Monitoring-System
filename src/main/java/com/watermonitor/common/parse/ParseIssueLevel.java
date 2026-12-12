package com.watermonitor.common.parse;

/**
 * 解析问题级别。
 *
 * @since 1.0
 */
public enum ParseIssueLevel {

    /** 丢弃报文（E01–E07）。 */
    ERROR,

    /** 入库但记录警告（W01–W03）。 */
    WARN,

    /** 普通日志（如 D01 去重）。 */
    INFO
}

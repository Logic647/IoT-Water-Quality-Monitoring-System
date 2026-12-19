package com.watermonitor.common.parse;

/**
 * 解析结果状态，对应报文规范 §4 的三级处理。
 *
 * @since 1.0
 */
public enum ParseStatus {

    /** 校验通过，无警告。 */
    ACCEPTED,

    /** 校验通过但存在时钟异常、补传数据等警告，已入库。 */
    ACCEPTED_WITH_WARNING,

    /** 重复报文，静默去重，不重复入库。 */
    DUPLICATE,

    /** 校验失败，报文被丢弃。 */
    REJECTED
}

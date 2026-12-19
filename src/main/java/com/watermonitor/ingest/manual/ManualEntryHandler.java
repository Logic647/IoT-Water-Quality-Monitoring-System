package com.watermonitor.ingest.manual;

import com.watermonitor.common.parse.ParseResult;

/**
 * 手动数据录入处理器（成员 A）。
 *
 * <p>把界面录入值组装成与 MQTT 报文同构的 JSON 后交给 {@code MessageParser}，
 * 保证校验规则、去重、站点绑定完全一致。</p>
 *
 * @since 1.0
 */
public interface ManualEntryHandler {

    /**
     * 提交一条手动数据。
     *
     * @return 与 MQTT 解析相同的三态结果；校验失败时 {@code ParseResult.getRecord()} 为 null
     */
    ParseResult submit(ManualEntryRequest request);
}

/**
 * B3 与 C 的组装层。
 *
 * <h2>为什么单独一个包</h2>
 * <p>B3 只依赖 B2 的判定结果，C 只依赖记录/告警数据；如果让 B3 直接 new
 * C 的持久化类，就会形成反向依赖。{@link com.watermonitor.integration.B3CModule}
 * 是唯一同时认识两边实现的地方，A 只需把记录交给它，UI 只从它取服务。</p>
 *
 * <h2>接线</h2>
 * <pre>{@code
 * B3CModule module = new B3CModule(judgeService, code -> name(code), Path.of("data"));
 * module.load();
 *
 * ingest.setRecordProcessor(module);       // B2 判定 → B3 告警
 * ingest.addProcessedListener(module);     // 记录入库 + 写 records.jsonl
 * module.addProcessedListener(processed -> SwingUtilities.invokeLater(ui::refresh));
 *
 * mainFrame = new MainFrame(module, onlineMonitor, stationArchive, ingest);
 * }</pre>
 *
 * @since 1.0
 */
package com.watermonitor.integration;

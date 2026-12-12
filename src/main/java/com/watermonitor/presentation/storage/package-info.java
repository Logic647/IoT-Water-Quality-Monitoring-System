/**
 * 成员 C 的本地文件存储层。
 *
 * <h2>文件与格式</h2>
 * <pre>
 * data/stations.json    JSON 数组
 * data/devices.json     JSON 数组
 * data/records.jsonl    JSON Lines，一行一条，只追加
 * data/standards.json   JSON 数组
 * data/alerts.json      JSON 数组（含快照与升级链）
 * data/disposals.json   JSON 数组
 * </pre>
 *
 * <h2>读写原则</h2>
 * <ul>
 *     <li>启动 {@code loadAll()}：缺文件返回空列表，坏文件抛 PersistenceException；</li>
 *     <li>实时记录 {@code appendRecord()}：只追加一行，不重写全文件；</li>
 *     <li>档案/标准/告警 {@code saveXxx()}：临时文件 + 原子替换；</li>
 *     <li>所有写操作串行化，避免 MQTT 线程与界面线程同时写；</li>
 *     <li>时间统一 {@code yyyy-MM-dd HH:mm:ss}，编码 UTF-8 无 BOM。</li>
 * </ul>
 *
 * <h2>加载顺序</h2>
 * <pre>
 * standards → stations → devices → records → alerts → disposals
 * </pre>
 * <p>disposals 最后加载，按 alertId 挂回告警。</p>
 *
 * @since 1.0
 */
package com.watermonitor.presentation.storage;

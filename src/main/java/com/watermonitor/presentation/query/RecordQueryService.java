package com.watermonitor.presentation.query;

import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.query.RecordQuery;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 监测记录查询服务（成员 C，任务书功能 5/6）。
 *
 * <h2>它负责什么</h2>
 * <p>把 {@link com.watermonitor.presentation.storage.PersistenceService} 加载到内存的记录按用户条件过滤，供中部数据表、
 * 趋势图、CSV 导出和月报使用。它只读，不修改记录。</p>
 *
 * <h2>查询条件（全部为“与”关系）</h2>
 * <table border="1">
 *     <caption>RecordQuery 字段语义</caption>
 *     <tr><th>字段</th><th>为 null 时</th><th>有值时</th></tr>
 *     <tr><td>stationCode</td><td>全部站点</td><td>精确匹配</td></tr>
 *     <tr><td>from / to</td><td>不限</td><td>按 collectTime 闭区间</td></tr>
 *     <tr><td>category</td><td>全部类别</td><td>精确匹配水质类别</td></tr>
 *     <tr><td>exceeded</td><td>全部</td><td>true=仅超标，false=仅达标</td></tr>
 *     <tr><td>offset / limit</td><td>offset 默认 0，limit=null 不限</td><td>先跳过 offset 条，再取 limit 条</td></tr>
 * </table>
 *
 * <p><b>注意：</b>{@code exceeded} 是 {@link Boolean}，记录里的值也可能是
 * {@code null}（未判定）。判断时用 {@code Boolean.TRUE.equals(record.getExceeded())}，
 * 不要写 {@code record.getExceeded() == true}，否则未判定记录会抛 NPE。</p>
 *
 * <h2>排序与空结果</h2>
 * <ul>
 *     <li>按 {@code collectTime} 倒序，最近的数据在第一行；</li>
 *     <li>时间相同再按站点编号升序，保证分页稳定；</li>
 *     <li>无匹配返回空列表，不返回 {@code null}；界面据此提示“未找到匹配记录”。</li>
 * </ul>
 *
 * <h2>推荐实现</h2>
 * <pre>{@code
 * public List<WaterQualityRecord> query(RecordQuery q) {
 *     Stream<WaterQualityRecord> stream = records.stream();
 *     if (q.getStationCode() != null) {
 *         stream = stream.filter(r -> q.getStationCode().equals(r.getStationCode()));
 *     }
 *     if (q.getFrom() != null) {
 *         stream = stream.filter(r -> !r.getCollectTime().isBefore(q.getFrom()));
 *     }
 *     if (q.getTo() != null) {
 *         stream = stream.filter(r -> !r.getCollectTime().isAfter(q.getTo()));
 *     }
 *     if (q.getCategory() != null) {
 *         stream = stream.filter(r -> r.getCategory() == q.getCategory());
 *     }
 *     if (q.getExceeded() != null) {
 *         stream = stream.filter(r -> q.getExceeded().equals(r.getExceeded()));
 *     }
 *     List<WaterQualityRecord> result = stream
 *             .sorted(Comparator.comparing(WaterQualityRecord::getCollectTime).reversed()
 *                     .thenComparing(WaterQualityRecord::getStationCode))
 *             .toList();
 *     int from = Math.max(0, q.getOffset());
 *     int to = q.getLimit() == null ? result.size() : Math.min(result.size(), from + q.getLimit());
 *     return from >= result.size() ? List.of() : result.subList(from, to);
 * }
 * }</pre>
 *
 * <h2>常见错误</h2>
 * <ul>
 *     <li>把时间过滤写成开区间，漏掉正好等于起止时间的记录；</li>
 *     <li>先分页再排序，导致每页内容乱序；</li>
 *     <li>每次查询都重新读一遍文件，实时数据多了以后界面卡顿；应在启动时缓存，
 *         收到 {@code ProcessedRecordListener} 后追加到内存列表。</li>
 * </ul>
 *
 * @since 1.0
 */
public interface RecordQueryService {

    /**
     * 按组合条件查询记录。
     *
     * @param query 查询条件；不得为 {@code null}，无字段限制时传空对象
     * @return 按采集时间倒序的记录；无匹配返回空列表
     */
    List<WaterQualityRecord> query(RecordQuery query);

    /**
     * 按去重键 {@code (stationCode, collectTime)} 查单条记录。
     *
     * @return 找到则返回记录，否则 {@link Optional#empty()}
     */
    Optional<WaterQualityRecord> findByKey(String stationCode, LocalDateTime collectTime);

    /**
     * 统计满足条件的记录条数（忽略 offset/limit）。
     *
     * <p>界面分页时先调它算总页数，再调 {@link #query} 取当前页。</p>
     */
    long count(RecordQuery query);
}

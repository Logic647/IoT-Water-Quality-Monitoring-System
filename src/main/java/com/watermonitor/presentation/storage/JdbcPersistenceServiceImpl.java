package com.watermonitor.presentation.storage;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.watermonitor.common.exception.PersistenceException;
import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.judge.standard.WaterQualityStandard;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 基于 MySQL 的持久化实现（成员 C，任务书功能 12 的数据库方案）。
 *
 * <h2>与 {@link PersistenceServiceImpl} 的关系</h2>
 * <p>两者实现同一个 {@link PersistenceService} 接口，业务层（B3/C/UI）无需改动。
 * 默认使用本地文件，设置 {@code db.enabled=true}（或环境变量 {@code WATER_DB_ENABLED=true}）
 * 后改由本类把六类业务数据写入 MySQL 的 {@code water} 数据库。</p>
 *
 * <h2>表结构</h2>
 * <p>启动时自动执行 {@code CREATE TABLE IF NOT EXISTS}，共 6 张表（统一 {@code wm_} 前缀）：</p>
 * <table border="1">
 *     <caption>数据表</caption>
 *     <tr><th>表名</th><th>业务含义</th><th>主要查询列</th></tr>
 *     <tr><td>{@code wm_station}</td><td>监测站点档案</td><td>station_code、water_body_type</td></tr>
 *     <tr><td>{@code wm_device}</td><td>采样设备档案</td><td>device_code、station_code</td></tr>
 *     <tr><td>{@code wm_standard}</td><td>四类水体水质标准</td><td>water_body_type</td></tr>
 *     <tr><td>{@code wm_record}</td><td>监测记录（含判定结果）</td><td>station_code + collect_time 索引</td></tr>
 *     <tr><td>{@code wm_alert}</td><td>告警记录（含升级链与快照）</td><td>alert_id 唯一、station_code + trigger_time 索引</td></tr>
 *     <tr><td>{@code wm_disposal}</td><td>告警处置记录</td><td>alert_id 索引</td></tr>
 * </table>
 *
 * <h2>列设计与 payload_json</h2>
 * <p>每张表既有可直接 SQL 查询/统计的核心列（站点、时间、指标值、类别、是否超标、告警状态等），
 * 又保留一份 {@code payload_json}（Jackson 按 {@link JsonMapperFactory} 规则序列化的完整对象）。
 * 这样：</p>
 * <ul>
 *     <li>关系型列用于索引与统计查询；</li>
 *     <li>payload_json 保证嵌套结构（超标因子、判定快照、告警升级链、标准分级限值）无损还原，
 *         避免在模型里新增字段时漏改表结构；</li>
 *     <li>启动时按表读取 payload_json 反序列化，语义与文件版完全一致。</li>
 * </ul>
 *
 * <h2>事务与并发</h2>
 * <p>所有写操作共用一把 {@code writeLock} 串行化，并在单个 JDBC 事务内完成
 * “删除旧数据 + 批量插入”（全量保存）或单条 upsert（实时追加/告警更新）；
 * 失败自动回滚并抛出 {@link PersistenceException}。
 * 每次操作独立获取连接，适合本系统“每 10 秒一条记录 + 低频告警/档案变更”的访问量。</p>
 *
 * <h2>与文件版的方法语义映射</h2>
 * <ul>
 *     <li>{@code appendRecord} / {@code saveRecords}：对应 {@code INSERT} 与事务内全量重写；</li>
 *     <li>{@code appendAlert} / {@code updateAlert}：按 {@code alert_id} 唯一键 upsert，
 *         找不到就插入，符合契约“更新失败按新增处理”；</li>
 *     <li>{@code saveStations/devices/standards/alerts/disposals}：事务内先清空表再插入，
 *         与文件版“全量重写”一致；</li>
 *     <li>{@code getDataDirectory}：数据库模式下仍返回本地数据目录，仅用于月报等文件产物输出。</li>
 * </ul>
 */
public final class JdbcPersistenceServiceImpl implements PersistenceService {

    private static final String INSERT_RECORD_SQL =
            "INSERT INTO wm_record (msg_id, station_code, device_code, collect_time, source_type, "
                    + "ph, dissolved_oxygen, turbidity, ammonia_nitrogen, water_temperature, "
                    + "category, exceeded, score, payload_json) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private static final String INSERT_ALERT_SQL =
            "INSERT INTO wm_alert (alert_id, station_code, station_name, trigger_time, alert_level, "
                    + "alert_status, parent_alert_id, root_alert_id, consecutive_count, create_time, "
                    + "confirm_time, confirmed_by, payload_json) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                    + "ON DUPLICATE KEY UPDATE station_code=VALUES(station_code), "
                    + "station_name=VALUES(station_name), trigger_time=VALUES(trigger_time), "
                    + "alert_level=VALUES(alert_level), alert_status=VALUES(alert_status), "
                    + "parent_alert_id=VALUES(parent_alert_id), root_alert_id=VALUES(root_alert_id), "
                    + "consecutive_count=VALUES(consecutive_count), create_time=VALUES(create_time), "
                    + "confirm_time=VALUES(confirm_time), confirmed_by=VALUES(confirmed_by), "
                    + "payload_json=VALUES(payload_json)";

    private static final String INSERT_DISPOSAL_SQL =
            "INSERT INTO wm_disposal (disposal_id, alert_id, disposal_person, disposal_time, "
                    + "measures, conclusion, payload_json) VALUES (?, ?, ?, ?, ?, ?, ?)";

    private static final String[] SCHEMA_STATEMENTS = {
            "CREATE TABLE IF NOT EXISTS wm_station ("
                    + " station_code VARCHAR(64) NOT NULL,"
                    + " station_name VARCHAR(128) NULL,"
                    + " location VARCHAR(255) NULL,"
                    + " water_body_type VARCHAR(32) NULL,"
                    + " basin VARCHAR(128) NULL,"
                    + " responsible_person VARCHAR(128) NULL,"
                    + " payload_json LONGTEXT NOT NULL,"
                    + " updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                    + " PRIMARY KEY (station_code),"
                    + " KEY idx_wm_station_body (water_body_type)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS wm_device ("
                    + " device_code VARCHAR(64) NOT NULL,"
                    + " station_code VARCHAR(64) NULL,"
                    + " report_interval_seconds INT NOT NULL DEFAULT 60,"
                    + " payload_json LONGTEXT NOT NULL,"
                    + " updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                    + " PRIMARY KEY (device_code),"
                    + " KEY idx_wm_device_station (station_code)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS wm_standard ("
                    + " water_body_type VARCHAR(32) NOT NULL,"
                    + " standard_name VARCHAR(255) NULL,"
                    + " evaluation_class VARCHAR(32) NULL,"
                    + " payload_json LONGTEXT NOT NULL,"
                    + " updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                    + " PRIMARY KEY (water_body_type)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS wm_record ("
                    + " id BIGINT NOT NULL AUTO_INCREMENT,"
                    + " msg_id VARCHAR(64) NULL,"
                    + " station_code VARCHAR(64) NOT NULL,"
                    + " device_code VARCHAR(128) NULL,"
                    + " collect_time DATETIME NULL,"
                    + " source_type VARCHAR(32) NULL,"
                    + " ph DOUBLE NULL,"
                    + " dissolved_oxygen DOUBLE NULL,"
                    + " turbidity DOUBLE NULL,"
                    + " ammonia_nitrogen DOUBLE NULL,"
                    + " water_temperature DOUBLE NULL,"
                    + " category VARCHAR(32) NULL,"
                    + " exceeded TINYINT(1) NULL,"
                    + " score DOUBLE NULL,"
                    + " payload_json LONGTEXT NOT NULL,"
                    + " created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                    + " PRIMARY KEY (id),"
                    + " KEY idx_wm_record_station_time (station_code, collect_time),"
                    + " KEY idx_wm_record_collect_time (collect_time)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS wm_alert ("
                    + " id BIGINT NOT NULL AUTO_INCREMENT,"
                    + " alert_id VARCHAR(64) NOT NULL,"
                    + " station_code VARCHAR(64) NULL,"
                    + " station_name VARCHAR(128) NULL,"
                    + " trigger_time DATETIME NULL,"
                    + " alert_level VARCHAR(32) NULL,"
                    + " alert_status VARCHAR(32) NULL,"
                    + " parent_alert_id VARCHAR(64) NULL,"
                    + " root_alert_id VARCHAR(64) NULL,"
                    + " consecutive_count INT NOT NULL DEFAULT 0,"
                    + " create_time DATETIME NULL,"
                    + " confirm_time DATETIME NULL,"
                    + " confirmed_by VARCHAR(128) NULL,"
                    + " payload_json LONGTEXT NOT NULL,"
                    + " PRIMARY KEY (id),"
                    + " UNIQUE KEY uk_wm_alert_alert_id (alert_id),"
                    + " KEY idx_wm_alert_station_time (station_code, trigger_time),"
                    + " KEY idx_wm_alert_status (alert_status)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
            "CREATE TABLE IF NOT EXISTS wm_disposal ("
                    + " id BIGINT NOT NULL AUTO_INCREMENT,"
                    + " disposal_id VARCHAR(64) NULL,"
                    + " alert_id VARCHAR(64) NOT NULL,"
                    + " disposal_person VARCHAR(128) NULL,"
                    + " disposal_time DATETIME NULL,"
                    + " measures TEXT NULL,"
                    + " conclusion TEXT NULL,"
                    + " payload_json LONGTEXT NOT NULL,"
                    + " PRIMARY KEY (id),"
                    + " KEY idx_wm_disposal_alert (alert_id)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
    };

    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final Path fallbackDataDirectory;
    private final ObjectMapper mapper;
    private final Object writeLock = new Object();

    /**
     * @param jdbcUrl                JDBC 连接串，如
     *                               {@code jdbc:mysql://127.0.0.1:3306/water?...}
     * @param username               数据库账号（默认 waterapp）
     * @param password               数据库密码
     * @param fallbackDataDirectory  数据库模式下仍用于存放月报等文件产物的本地目录
     */
    public JdbcPersistenceServiceImpl(String jdbcUrl,
                                      String username,
                                      String password,
                                      Path fallbackDataDirectory) {
        this(jdbcUrl, username, password, fallbackDataDirectory, JsonMapperFactory.create());
    }

    public JdbcPersistenceServiceImpl(String jdbcUrl,
                                      String username,
                                      String password,
                                      Path fallbackDataDirectory,
                                      ObjectMapper mapper) {
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            throw new IllegalArgumentException("jdbcUrl 不能为空");
        }
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("数据库用户名不能为空");
        }
        this.jdbcUrl = jdbcUrl.trim();
        this.username = username.trim();
        this.password = password == null ? "" : password;
        this.fallbackDataDirectory = Objects.requireNonNull(fallbackDataDirectory, "fallbackDataDirectory 不能为空")
                .toAbsolutePath()
                .normalize();
        this.mapper = Objects.requireNonNull(mapper, "mapper 不能为空");
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            throw new PersistenceException("缺少 MySQL JDBC 驱动（com.mysql.cj.jdbc.Driver），请检查 mysql-connector-j 依赖", e);
        }
        ensureSchema();
    }

    // ---------------------------------------------------------------------
    // 加载
    // ---------------------------------------------------------------------

    @Override
    public SystemSnapshot loadAll() {
        List<WaterQualityStandard> standards = loadStandards();
        List<WaterStation> stations = loadStations();
        List<SamplingDevice> devices = loadDevices();
        List<WaterQualityRecord> records = loadRecords();
        List<AlertRecord> alerts = loadAlerts();
        List<DisposalRecord> disposals = loadDisposals();

        // 处置记录按 alertId 挂回告警，与文件版 loadAll 行为一致
        Map<String, DisposalRecord> disposalByAlertId = new HashMap<>();
        for (DisposalRecord disposal : disposals) {
            if (disposal != null && disposal.getAlertId() != null) {
                disposalByAlertId.putIfAbsent(disposal.getAlertId(), disposal);
            }
        }
        for (AlertRecord alert : alerts) {
            if (alert.getDisposal() == null) {
                alert.setDisposal(disposalByAlertId.get(alert.getAlertId()));
            }
        }

        SystemSnapshot snapshot = new SystemSnapshot();
        snapshot.setStandards(standards);
        snapshot.setStations(stations);
        snapshot.setDevices(devices);
        snapshot.setRecords(records);
        snapshot.setAlerts(alerts);
        snapshot.setDisposals(disposals);
        return snapshot;
    }

    @Override
    public List<WaterStation> loadStations() {
        return loadPayloads("SELECT payload_json FROM wm_station ORDER BY station_code",
                WaterStation.class, "站点档案");
    }

    @Override
    public List<SamplingDevice> loadDevices() {
        return loadPayloads("SELECT payload_json FROM wm_device ORDER BY device_code",
                SamplingDevice.class, "设备档案");
    }

    @Override
    public List<WaterQualityRecord> loadRecords() {
        return loadPayloads("SELECT payload_json FROM wm_record ORDER BY id",
                WaterQualityRecord.class, "监测记录");
    }

    @Override
    public List<WaterQualityStandard> loadStandards() {
        return loadPayloads("SELECT payload_json FROM wm_standard ORDER BY water_body_type",
                WaterQualityStandard.class, "水质标准");
    }

    @Override
    public List<AlertRecord> loadAlerts() {
        return loadPayloads("SELECT payload_json FROM wm_alert ORDER BY id",
                AlertRecord.class, "告警记录");
    }

    @Override
    public List<DisposalRecord> loadDisposals() {
        return loadPayloads("SELECT payload_json FROM wm_disposal ORDER BY id",
                DisposalRecord.class, "处置记录");
    }

    // ---------------------------------------------------------------------
    // 全量保存
    // ---------------------------------------------------------------------

    @Override
    public void saveAll(SystemSnapshot snapshot) {
        if (snapshot == null) {
            throw new IllegalArgumentException("snapshot 不能为空");
        }
        inWriteTx(conn -> {
            writeStandards(conn, snapshot.getStandards());
            writeStations(conn, snapshot.getStations());
            writeDevices(conn, snapshot.getDevices());
            writeRecords(conn, snapshot.getRecords());
            writeAlerts(conn, snapshot.getAlerts());
            writeDisposals(conn, snapshot.getDisposals());
        });
    }

    @Override
    public void saveStations(List<WaterStation> stations) {
        inWriteTx(conn -> writeStations(conn, stations));
    }

    @Override
    public void saveDevices(List<SamplingDevice> devices) {
        inWriteTx(conn -> writeDevices(conn, devices));
    }

    @Override
    public void saveRecords(List<WaterQualityRecord> records) {
        inWriteTx(conn -> writeRecords(conn, records));
    }

    @Override
    public void appendRecord(WaterQualityRecord record) {
        if (record == null) {
            return;
        }
        inWriteTx(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(INSERT_RECORD_SQL)) {
                bindRecord(ps, record);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public void saveStandards(List<WaterQualityStandard> standards) {
        inWriteTx(conn -> writeStandards(conn, standards));
    }

    @Override
    public void saveAlerts(List<AlertRecord> alerts) {
        inWriteTx(conn -> writeAlerts(conn, alerts));
    }

    @Override
    public void appendAlert(AlertRecord alert) {
        if (alert == null) {
            return;
        }
        inWriteTx(conn -> upsertAlert(conn, alert));
    }

    @Override
    public void updateAlert(AlertRecord alert) {
        if (alert == null || alert.getAlertId() == null) {
            return;
        }
        inWriteTx(conn -> upsertAlert(conn, alert));
    }

    @Override
    public void saveDisposals(List<DisposalRecord> disposals) {
        inWriteTx(conn -> writeDisposals(conn, disposals));
    }

    @Override
    public void flush() {
        // 每次写操作都在独立事务中自动提交，无需额外刷盘
    }

    @Override
    public Path getDataDirectory() {
        return fallbackDataDirectory;
    }

    // ---------------------------------------------------------------------
    // 表结构初始化
    // ---------------------------------------------------------------------

    private void ensureSchema() {
        synchronized (writeLock) {
            try (Connection conn = open(); java.sql.Statement stmt = conn.createStatement()) {
                for (String ddl : SCHEMA_STATEMENTS) {
                    stmt.execute(ddl);
                }
            } catch (SQLException e) {
                throw new PersistenceException("初始化 MySQL 表结构失败：" + e.getMessage(), e);
            }
        }
    }

    // ---------------------------------------------------------------------
    // 写入细节
    // ---------------------------------------------------------------------

    private void writeStations(Connection conn, List<WaterStation> stations) throws Exception {
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM wm_station");
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO wm_station (station_code, station_name, location, water_body_type, "
                             + "basin, responsible_person, payload_json) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            del.executeUpdate();
            if (stations != null) {
                for (WaterStation s : stations) {
                    if (s == null) {
                        continue;
                    }
                    ps.setString(1, s.getStationCode());
                    ps.setString(2, s.getStationName());
                    ps.setString(3, s.getLocation());
                    ps.setString(4, enumName(s.getWaterBodyType()));
                    ps.setString(5, s.getBasin());
                    ps.setString(6, s.getResponsiblePerson());
                    ps.setString(7, mapper.writeValueAsString(s));
                    ps.addBatch();
                }
            }
            ps.executeBatch();
        }
    }

    private void writeDevices(Connection conn, List<SamplingDevice> devices) throws Exception {
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM wm_device");
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO wm_device (device_code, station_code, report_interval_seconds, payload_json) "
                             + "VALUES (?, ?, ?, ?)")) {
            del.executeUpdate();
            if (devices != null) {
                for (SamplingDevice d : devices) {
                    if (d == null) {
                        continue;
                    }
                    ps.setString(1, d.getDeviceCode());
                    ps.setString(2, d.getStationCode());
                    ps.setInt(3, d.getReportIntervalSeconds());
                    ps.setString(4, mapper.writeValueAsString(d));
                    ps.addBatch();
                }
            }
            ps.executeBatch();
        }
    }

    private void writeStandards(Connection conn, List<WaterQualityStandard> standards) throws Exception {
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM wm_standard");
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO wm_standard (water_body_type, standard_name, evaluation_class, payload_json) "
                             + "VALUES (?, ?, ?, ?)")) {
            del.executeUpdate();
            if (standards != null) {
                for (WaterQualityStandard s : standards) {
                    if (s == null) {
                        continue;
                    }
                    ps.setString(1, enumName(s.getWaterBodyType()));
                    ps.setString(2, s.getStandardName());
                    ps.setString(3, enumName(s.getEvaluationClass()));
                    ps.setString(4, mapper.writeValueAsString(s));
                    ps.addBatch();
                }
            }
            ps.executeBatch();
        }
    }

    private void writeRecords(Connection conn, List<WaterQualityRecord> records) throws Exception {
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM wm_record");
             PreparedStatement ps = conn.prepareStatement(INSERT_RECORD_SQL)) {
            del.executeUpdate();
            int count = 0;
            if (records != null) {
                for (WaterQualityRecord r : records) {
                    if (r == null) {
                        continue;
                    }
                    bindRecord(ps, r);
                    ps.addBatch();
                    if (++count % 500 == 0) {
                        ps.executeBatch();
                    }
                }
            }
            ps.executeBatch();
        }
    }

    private void writeAlerts(Connection conn, List<AlertRecord> alerts) throws Exception {
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM wm_alert")) {
            del.executeUpdate();
        }
        if (alerts == null) {
            return;
        }
        try (PreparedStatement ps = conn.prepareStatement(INSERT_ALERT_SQL)) {
            for (AlertRecord a : alerts) {
                if (a == null || a.getAlertId() == null) {
                    continue;
                }
                bindAlert(ps, a);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void writeDisposals(Connection conn, List<DisposalRecord> disposals) throws Exception {
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM wm_disposal");
             PreparedStatement ps = conn.prepareStatement(INSERT_DISPOSAL_SQL)) {
            del.executeUpdate();
            if (disposals != null) {
                for (DisposalRecord d : disposals) {
                    if (d == null) {
                        continue;
                    }
                    bindDisposal(ps, d);
                    ps.addBatch();
                }
            }
            ps.executeBatch();
        }
    }

    private void upsertAlert(Connection conn, AlertRecord alert) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(INSERT_ALERT_SQL)) {
            bindAlert(ps, alert);
            ps.executeUpdate();
        }
    }

    private void bindRecord(PreparedStatement ps, WaterQualityRecord r) throws Exception {
        ps.setString(1, r.getMsgId());
        ps.setString(2, r.getStationCode());
        ps.setString(3, r.getDeviceCode());
        ps.setTimestamp(4, toTimestamp(r.getCollectTime()));
        ps.setString(5, enumName(r.getSource()));
        ps.setDouble(6, r.getPh());
        ps.setDouble(7, r.getDissolvedOxygen());
        ps.setDouble(8, r.getTurbidity());
        ps.setDouble(9, r.getAmmoniaNitrogen());
        ps.setDouble(10, r.getWaterTemperature());
        ps.setString(11, enumName(r.getCategory()));
        if (r.getExceeded() == null) {
            ps.setNull(12, Types.TINYINT);
        } else {
            ps.setBoolean(12, r.getExceeded());
        }
        if (r.getScore() == null) {
            ps.setNull(13, Types.DOUBLE);
        } else {
            ps.setDouble(13, r.getScore());
        }
        ps.setString(14, mapper.writeValueAsString(r));
    }

    private void bindAlert(PreparedStatement ps, AlertRecord a) throws Exception {
        ps.setString(1, a.getAlertId());
        ps.setString(2, a.getStationCode());
        ps.setString(3, a.getStationName());
        ps.setTimestamp(4, toTimestamp(a.getTriggerTime()));
        ps.setString(5, enumName(a.getLevel()));
        ps.setString(6, enumName(a.getStatus()));
        ps.setString(7, a.getParentAlertId());
        ps.setString(8, a.getRootAlertId());
        ps.setInt(9, a.getConsecutiveCount());
        ps.setTimestamp(10, toTimestamp(a.getCreateTime()));
        ps.setTimestamp(11, toTimestamp(a.getConfirmTime()));
        ps.setString(12, a.getConfirmedBy());
        ps.setString(13, mapper.writeValueAsString(a));
    }

    private void bindDisposal(PreparedStatement ps, DisposalRecord d) throws Exception {
        ps.setString(1, d.getDisposalId());
        ps.setString(2, d.getAlertId());
        ps.setString(3, d.getDisposalPerson());
        ps.setTimestamp(4, toTimestamp(d.getDisposalTime()));
        ps.setString(5, d.getMeasures());
        ps.setString(6, d.getConclusion());
        ps.setString(7, mapper.writeValueAsString(d));
    }

    private static Timestamp toTimestamp(LocalDateTime time) {
        return time == null ? null : Timestamp.valueOf(time);
    }

    private static String enumName(Enum<?> value) {
        return value == null ? null : value.name();
    }

    // ---------------------------------------------------------------------
    // 连接与事务辅助
    // ---------------------------------------------------------------------

    private Connection open() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    private <T> List<T> loadPayloads(String sql, Class<T> type, String label) {
        List<T> result = new ArrayList<>();
        try (Connection conn = open();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String json = rs.getString(1);
                try {
                    result.add(mapper.readValue(json, type));
                } catch (IOException e) {
                    throw new PersistenceException("解析数据库中的" + label + "失败：" + e.getMessage(), e);
                }
            }
        } catch (SQLException e) {
            throw new PersistenceException("查询" + label + "失败：" + e.getMessage(), e);
        }
        return result;
    }

    private void inWriteTx(SqlWork work) {
        synchronized (writeLock) {
            try (Connection conn = open()) {
                conn.setAutoCommit(false);
                try {
                    work.run(conn);
                    conn.commit();
                } catch (Exception e) {
                    try {
                        conn.rollback();
                    } catch (SQLException ignored) {
                        // 回滚失败不覆盖原始异常
                    }
                    if (e instanceof PersistenceException pe) {
                        throw pe;
                    }
                    throw new PersistenceException("数据库写入失败：" + e.getMessage(), e);
                }
            } catch (SQLException e) {
                throw new PersistenceException("数据库连接/提交失败：" + e.getMessage(), e);
            }
        }
    }

    @FunctionalInterface
    private interface SqlWork {
        void run(Connection conn) throws Exception;
    }
}

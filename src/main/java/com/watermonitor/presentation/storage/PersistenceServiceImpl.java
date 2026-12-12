package com.watermonitor.presentation.storage;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.watermonitor.common.exception.PersistenceException;
import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.DisposalRecord;
import com.watermonitor.common.model.SamplingDevice;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.judge.standard.WaterQualityStandard;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * {@link PersistenceService} 的默认实现：Jackson + 本地文件。
 *
 * <h2>文件读写策略</h2>
 * <table border="1">
 *     <caption>写入方式</caption>
 *     <tr><th>文件</th><th>方式</th><th>原因</th></tr>
 *     <tr><td>stations/devices/standards/alerts/disposals.json</td>
 *         <td>临时文件 + 原子替换</td><td>整体是一个 JSON 数组，不能写一半</td></tr>
 *     <tr><td>records.jsonl</td><td>追加一行</td><td>实时数据多，避免每次重写全文件</td></tr>
 * </table>
 *
 * <h2>线程安全</h2>
 * <p>所有写操作共用 {@link #writeLock}；读操作不锁文件，读取时可能看到上一次完整版本
 * （原子替换保证不会读到半截 JSON）。</p>
 *
 * <h2>启动容错</h2>
 * <p>文件不存在 → 空列表；文件损坏 → {@link PersistenceException}，消息带路径。
 * 不做“静默丢数据”，否则报告里无法解释数据少了一截。</p>
 */
public final class PersistenceServiceImpl implements PersistenceService {

    private final Path dataDirectory;
    private final ObjectMapper mapper;
    private final Object writeLock = new Object();

    public PersistenceServiceImpl(Path dataDirectory) {
        this(dataDirectory, JsonMapperFactory.create());
    }

    public PersistenceServiceImpl(Path dataDirectory, ObjectMapper mapper) {
        this.dataDirectory = Objects.requireNonNull(dataDirectory, "dataDirectory 不能为空")
                .toAbsolutePath()
                .normalize();
        this.mapper = Objects.requireNonNull(mapper, "mapper 不能为空");
    }

    @Override
    public SystemSnapshot loadAll() {
        List<WaterQualityStandard> standards = loadStandards();
        List<WaterStation> stations = loadStations();
        List<SamplingDevice> devices = loadDevices();
        List<WaterQualityRecord> records = loadRecords();
        List<AlertRecord> alerts = loadAlerts();
        List<DisposalRecord> disposals = loadDisposals();

        // 处置记录独立存储，加载后按 alertId 挂回告警，界面可直接看到处置信息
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
    public void saveAll(SystemSnapshot snapshot) {
        if (snapshot == null) {
            throw new IllegalArgumentException("snapshot 不能为空");
        }
        saveStandards(snapshot.getStandards());
        saveStations(snapshot.getStations());
        saveDevices(snapshot.getDevices());
        saveRecords(snapshot.getRecords());
        saveAlerts(snapshot.getAlerts());
        saveDisposals(snapshot.getDisposals());
    }

    @Override
    public List<WaterStation> loadStations() {
        return readList(StorageLayout.STATIONS_FILE, WaterStation.class);
    }

    @Override
    public void saveStations(List<WaterStation> stations) {
        writeList(StorageLayout.STATIONS_FILE, stations);
    }

    @Override
    public List<SamplingDevice> loadDevices() {
        return readList(StorageLayout.DEVICES_FILE, SamplingDevice.class);
    }

    @Override
    public void saveDevices(List<SamplingDevice> devices) {
        writeList(StorageLayout.DEVICES_FILE, devices);
    }

    @Override
    public List<WaterQualityRecord> loadRecords() {
        Path file = file(StorageLayout.RECORDS_FILE);
        if (!Files.exists(file)) {
            return new ArrayList<>();
        }
        try {
            List<String> lines = Files.readAllLines(file, StorageLayout.CHARSET);
            List<WaterQualityRecord> records = new ArrayList<>(lines.size());
            for (String line : lines) {
                if (line != null && !line.isBlank()) {
                    records.add(mapper.readValue(line, WaterQualityRecord.class));
                }
            }
            return records;
        } catch (IOException e) {
            throw new PersistenceException("读取记录失败：" + file, e);
        }
    }

    @Override
    public void saveRecords(List<WaterQualityRecord> records) {
        Path file = file(StorageLayout.RECORDS_FILE);
        synchronized (writeLock) {
            try {
                Files.createDirectories(dataDirectory);
                Path tmp = tempFile(file);
                try (BufferedWriter writer = Files.newBufferedWriter(tmp, StorageLayout.CHARSET)) {
                    if (records != null) {
                        for (WaterQualityRecord record : records) {
                            if (record != null) {
                                writer.write(mapper.writeValueAsString(record));
                                writer.newLine();
                            }
                        }
                    }
                }
                moveIntoPlace(tmp, file);
            } catch (IOException e) {
                throw new PersistenceException("写入记录失败：" + file, e);
            }
        }
    }

    @Override
    public void appendRecord(WaterQualityRecord record) {
        if (record == null) {
            return;
        }
        Path file = file(StorageLayout.RECORDS_FILE);
        synchronized (writeLock) {
            try {
                Files.createDirectories(dataDirectory);
                String line = mapper.writeValueAsString(record) + System.lineSeparator();
                Files.writeString(file, line, StorageLayout.CHARSET,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                throw new PersistenceException("追加记录失败：" + file, e);
            }
        }
    }

    @Override
    public List<WaterQualityStandard> loadStandards() {
        return readList(StorageLayout.STANDARDS_FILE, WaterQualityStandard.class);
    }

    @Override
    public void saveStandards(List<WaterQualityStandard> standards) {
        writeList(StorageLayout.STANDARDS_FILE, standards);
    }

    @Override
    public List<AlertRecord> loadAlerts() {
        return readList(StorageLayout.ALERTS_FILE, AlertRecord.class);
    }

    @Override
    public void saveAlerts(List<AlertRecord> alerts) {
        writeList(StorageLayout.ALERTS_FILE, alerts);
    }

    @Override
    public void appendAlert(AlertRecord alert) {
        if (alert == null) {
            return;
        }
        synchronized (writeLock) {
            List<AlertRecord> alerts = loadAlerts();
            alerts.add(alert);
            writeList(StorageLayout.ALERTS_FILE, alerts);
        }
    }

    @Override
    public void updateAlert(AlertRecord alert) {
        if (alert == null || alert.getAlertId() == null) {
            return;
        }
        synchronized (writeLock) {
            List<AlertRecord> alerts = loadAlerts();
            boolean replaced = false;
            for (int i = 0; i < alerts.size(); i++) {
                if (Objects.equals(alert.getAlertId(), alerts.get(i).getAlertId())) {
                    alerts.set(i, alert);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                // 重启期间产生、内存里没有的告警，按新增处理，避免丢数据
                alerts.add(alert);
            }
            writeList(StorageLayout.ALERTS_FILE, alerts);
        }
    }

    @Override
    public List<DisposalRecord> loadDisposals() {
        return readList(StorageLayout.DISPOSALS_FILE, DisposalRecord.class);
    }

    @Override
    public void saveDisposals(List<DisposalRecord> disposals) {
        writeList(StorageLayout.DISPOSALS_FILE, disposals);
    }

    @Override
    public void flush() {
        // 所有写方法都直接落盘，没有缓冲区，这里留空即可
    }

    @Override
    public Path getDataDirectory() {
        return dataDirectory;
    }

    // ---------------------------------------------------------------------
    // 内部方法
    // ---------------------------------------------------------------------

    private Path file(String fileName) {
        return dataDirectory.resolve(fileName);
    }

    private Path tempFile(Path target) {
        return target.resolveSibling(target.getFileName() + ".tmp");
    }

    private <T> List<T> readList(String fileName, Class<T> elementType) {
        Path file = file(fileName);
        if (!Files.exists(file)) {
            return new ArrayList<>();
        }
        try {
            // 空文件按“没有数据”处理，避免 Jackson 抛 MismatchedInputException
            if (Files.size(file) == 0) {
                return new ArrayList<>();
            }
            JavaType listType = mapper.getTypeFactory()
                    .constructCollectionType(List.class, elementType);
            List<T> result = mapper.readValue(file.toFile(), listType);
            return result == null ? new ArrayList<>() : result;
        } catch (IOException e) {
            throw new PersistenceException("读取失败：" + file, e);
        }
    }

    private void writeList(String fileName, List<?> data) {
        Path file = file(fileName);
        synchronized (writeLock) {
            try {
                Files.createDirectories(dataDirectory);
                Path tmp = tempFile(file);
                mapper.writerWithDefaultPrettyPrinter()
                        .writeValue(tmp.toFile(), data == null ? List.of() : data);
                moveIntoPlace(tmp, file);
            } catch (IOException e) {
                throw new PersistenceException("写入失败：" + file, e);
            }
        }
    }

    private void moveIntoPlace(Path tmp, Path target) throws IOException {
        try {
            Files.move(tmp, target,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            // 个别文件系统/网络盘不支持原子移动，退化为普通替换
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}

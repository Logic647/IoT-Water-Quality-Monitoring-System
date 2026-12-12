package com.watermonitor.presentation.ui;

import com.watermonitor.archive.StationArchiveService;
import com.watermonitor.common.event.AlertListener;
import com.watermonitor.common.model.AlertRecord;
import com.watermonitor.common.model.StationOnlineStatus;
import com.watermonitor.common.model.WaterQualityRecord;
import com.watermonitor.common.model.WaterStation;
import com.watermonitor.common.parse.ParseIssue;
import com.watermonitor.common.parse.ParseResult;
import com.watermonitor.common.query.RecordQuery;
import com.watermonitor.common.query.StatisticsQuery;
import com.watermonitor.ingest.DataIngestService;
import com.watermonitor.ingest.manual.ManualEntryRequest;
import com.watermonitor.ingest.monitor.OnlineMonitor;
import com.watermonitor.integration.B3CModule;

import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * C 的主界面：三区布局。
 *
 * <pre>
 * ┌──────────┬──────────────────────────────┬──────────────────────┐
 * │ 站点列表 │ 查询条件                     │ 趋势曲线             │
 * │ 在线状态 │ 监测记录表                   │ 类别饼图             │
 * │          │                              │ 统计排名 / 告警处置  │
 * └──────────┴──────────────────────────────┴──────────────────────┘
 * </pre>
 *
 * <p>依赖都是接口：{@link B3CModule} 提供 B3+C 服务；{@link OnlineMonitor} 提供在线状态；
 * {@link StationArchiveService} 提供站点档案；{@link DataIngestService} 提供手动录入。
 * 后三个可以为 {@code null}，界面会降级显示。</p>
 *
 * <p>线程：所有服务回调都通过 {@link SwingUtilities#invokeLater} 切回 EDT 再刷新组件。</p>
 */
@SuppressWarnings("serial")
public final class MainFrame extends JFrame {

    private final B3CModule module;
    private final OnlineMonitor onlineMonitor;
    private final StationArchiveService stationArchive;
    private final DataIngestService ingest;

    private final StationListPanel stationPanel = new StationListPanel();
    private final QueryPanel queryPanel = new QueryPanel();
    private final RecordTableModel recordModel;
    private final JTable recordTable;
    private final TrendChartPanel trendPanel = new TrendChartPanel();
    private final CategoryPiePanel piePanel = new CategoryPiePanel();
    private final StatisticsPanel statisticsPanel;
    private final AlertPanel alertPanel;
    private final JTabbedPane rightTabs = new JTabbedPane();
    private final JLabel statusLabel = new JLabel("就绪");

    private List<WaterQualityRecord> currentRecords = List.of();

    public MainFrame(B3CModule module,
                     OnlineMonitor onlineMonitor,
                     StationArchiveService stationArchive,
                     DataIngestService ingest) {
        super("物联网水质监测系统");
        this.module = Objects.requireNonNull(module, "module 不能为空");
        this.onlineMonitor = onlineMonitor;
        this.stationArchive = stationArchive;
        this.ingest = ingest;

        this.recordModel = new RecordTableModel(module.stationNameResolver());
        this.recordTable = new JTable(recordModel);
        this.statisticsPanel = new StatisticsPanel(
                module.statisticsService(), module.rankingService());
        this.alertPanel = new AlertPanel(module.alarmEngine());

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setJMenuBar(buildMenuBar());
        setContentPane(buildContent());
        registerCallbacks();

        setSize(1400, 860);
        setMinimumSize(new Dimension(1100, 680));
        setLocationRelativeTo(null);
        SwingUtilities.invokeLater(this::refreshAll);
    }

    /** 最小构造：没有在线状态/档案/手动录入时也能先看数据表和统计。 */
    public MainFrame(B3CModule module) {
        this(module, null, null, null);
    }

    public void showFrame() {
        setVisible(true);
    }

    // ---------------------------------------------------------------------
    // 布局
    // ---------------------------------------------------------------------

    private JPanel buildContent() {
        JPanel center = new JPanel(new BorderLayout(4, 4));
        center.add(queryPanel, BorderLayout.NORTH);

        recordTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        int[] widths = {110, 130, 140, 60, 90, 80, 80, 70, 80, 80, 80, 80};
        for (int i = 0; i < widths.length && i < recordTable.getColumnCount(); i++) {
            recordTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        center.add(new JScrollPane(recordTable), BorderLayout.CENTER);
        center.add(statusLabel, BorderLayout.SOUTH);

        rightTabs.addTab("趋势曲线", trendPanel);
        rightTabs.addTab("类别分布", piePanel);
        rightTabs.addTab("统计排名", statisticsPanel);
        rightTabs.addTab("告警处置", alertPanel);

        JSplitPane centerRight = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                center, rightTabs);
        centerRight.setResizeWeight(0.62);
        centerRight.setDividerLocation(780);

        JSplitPane root = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                stationPanel, centerRight);
        root.setResizeWeight(0.16);
        root.setDividerLocation(230);

        JPanel content = new JPanel(new BorderLayout());
        content.add(root, BorderLayout.CENTER);
        return content;
    }

    private JMenuBar buildMenuBar() {
        JMenuBar bar = new JMenuBar();

        JMenu fileMenu = new JMenu("文件");
        JMenuItem manualItem = new JMenuItem("手动录入数据");
        manualItem.setEnabled(ingest != null);
        manualItem.addActionListener(event -> onManualEntry());
        JMenuItem exportItem = new JMenuItem("导出当前记录 CSV");
        exportItem.addActionListener(event -> onExportCsv());
        JMenuItem reportItem = new JMenuItem("生成月报");
        reportItem.addActionListener(event -> onGenerateReport());
        JMenuItem exitItem = new JMenuItem("退出");
        exitItem.addActionListener(event -> dispose());
        fileMenu.add(manualItem);
        fileMenu.addSeparator();
        fileMenu.add(exportItem);
        fileMenu.add(reportItem);
        fileMenu.addSeparator();
        fileMenu.add(exitItem);

        JMenu dataMenu = new JMenu("数据");
        JMenuItem refreshItem = new JMenuItem("刷新");
        refreshItem.addActionListener(event -> refreshAll());
        dataMenu.add(refreshItem);

        JMenu alertMenu = new JMenu("告警");
        JMenuItem alertItem = new JMenuItem("打开告警处置");
        alertItem.addActionListener(event -> rightTabs.setSelectedIndex(3));
        JMenuItem alertRefreshItem = new JMenuItem("刷新告警");
        alertRefreshItem.addActionListener(event -> alertPanel.refresh());
        alertMenu.add(alertItem);
        alertMenu.add(alertRefreshItem);

        JMenu helpMenu = new JMenu("帮助");
        JMenuItem aboutItem = new JMenuItem("关于");
        aboutItem.addActionListener(event -> JOptionPane.showMessageDialog(this,
                "物联网水质监测系统\n"
                        + "C：界面 / 查询 / 统计 / 可视化 / 持久化 / 导出\n"
                        + "B3：告警 / 处置 / 排名",
                "关于", JOptionPane.INFORMATION_MESSAGE));
        helpMenu.add(aboutItem);

        bar.add(fileMenu);
        bar.add(dataMenu);
        bar.add(alertMenu);
        bar.add(helpMenu);
        return bar;
    }

    // ---------------------------------------------------------------------
    // 事件接线
    // ---------------------------------------------------------------------

    private void registerCallbacks() {
        stationPanel.setOnStationSelected(stationCode -> {
            queryPanel.setStationCode(stationCode);
            refreshRecords();
        });
        queryPanel.setOnQuery(query -> refreshRecords());

        if (onlineMonitor != null) {
            onlineMonitor.addListener(status ->
                    SwingUtilities.invokeLater(this::refreshStations));
        }

        // B3CModule 在记录落盘后广播，界面整体刷新
        module.addProcessedListener(processed ->
                SwingUtilities.invokeLater(this::refreshAll));

        // 告警创建/确认/处置后刷新告警页与统计
        module.alarmEngine().addListener(new AlertListener() {
            @Override
            public void onAlertCreated(AlertRecord alert) {
                SwingUtilities.invokeLater(() -> {
                    alertPanel.refresh();
                    refreshStatisticsAndCharts();
                });
            }

            @Override
            public void onAlertUpdated(AlertRecord alert) {
                SwingUtilities.invokeLater(() -> {
                    alertPanel.refresh();
                    refreshStatisticsAndCharts();
                });
            }
        });
    }

    // ---------------------------------------------------------------------
    // 刷新
    // ---------------------------------------------------------------------

    private void refreshAll() {
        refreshStations();
        refreshRecords();
        alertPanel.refresh();
    }

    private void refreshStations() {
        List<WaterStation> stations = stationArchive == null
                ? List.of() : stationArchive.findAll();
        List<StationOnlineStatus> statuses = onlineMonitor == null
                ? List.of() : onlineMonitor.listStatuses();
        stationPanel.setStations(stations, statuses);
    }

    private void refreshRecords() {
        RecordQuery query = queryPanel.buildQuery();
        if (query == null) {
            return;
        }

        currentRecords = module.recordQueryService().query(query);
        recordModel.setRecords(currentRecords);
        statusLabel.setText(currentRecords.isEmpty()
                ? "未找到匹配记录"
                : "共 " + currentRecords.size() + " 条记录");

        refreshStatisticsAndCharts();
    }

    private void refreshStatisticsAndCharts() {
        RecordQuery query = queryPanel.buildQuery();
        if (query == null) {
            return;
        }
        StatisticsQuery statisticsQuery = new StatisticsQuery(
                query.getStationCode(), query.getFrom(), query.getTo());

        statisticsPanel.refresh(statisticsQuery);
        piePanel.setShares(module.statisticsService().categoryShares(statisticsQuery));
        trendPanel.setRecords(currentRecords);
    }

    // ---------------------------------------------------------------------
    // 菜单动作
    // ---------------------------------------------------------------------

    private void onManualEntry() {
        if (ingest == null) {
            JOptionPane.showMessageDialog(this, "数据接入服务未就绪",
                    "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        ManualEntryRequest request = ManualEntryDialog.showDialog(this);
        if (request == null) {
            return;
        }
        ParseResult result = ingest.submitManual(request);
        if (result.isAccepted()) {
            JOptionPane.showMessageDialog(this, "录入成功，已进入判定与告警流程",
                    "成功", JOptionPane.INFORMATION_MESSAGE);
            refreshAll();
            return;
        }

        String details = result.getIssues().stream()
                .map(this::issueText)
                .collect(Collectors.joining("\n"));
        JOptionPane.showMessageDialog(this,
                result.isDuplicate() ? "重复数据，已忽略\n" + details
                        : "录入失败：\n" + details,
                "校验未通过", JOptionPane.WARNING_MESSAGE);
    }

    private String issueText(ParseIssue issue) {
        return issue.getCode() + " " + issue.getMessage();
    }

    private void onExportCsv() {
        if (currentRecords.isEmpty()) {
            JOptionPane.showMessageDialog(this, "当前没有可导出的记录",
                    "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File("records.csv"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
            module.csvExporter().exportRecords(
                    chooser.getSelectedFile().toPath(), currentRecords);
            JOptionPane.showMessageDialog(this, "导出成功：\n"
                            + chooser.getSelectedFile().getAbsolutePath(),
                    "完成", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "导出失败：" + e.getMessage(),
                    "错误", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void onGenerateReport() {
        String text = JOptionPane.showInputDialog(this, "输入年月（yyyy-MM）：",
                LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM")));
        if (text == null) {
            return;
        }
        int year;
        int month;
        try {
            String[] parts = text.trim().split("-");
            year = Integer.parseInt(parts[0]);
            month = Integer.parseInt(parts[1]);
            if (month < 1 || month > 12) {
                throw new NumberFormatException();
            }
        } catch (RuntimeException e) {
            JOptionPane.showMessageDialog(this, "年月格式应为 yyyy-MM",
                    "格式错误", JOptionPane.WARNING_MESSAGE);
            return;
        }

        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("选择月报输出目录");
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
            Path file = module.monthlyReportGenerator()
                    .generate(year, month, chooser.getSelectedFile().toPath());
            JOptionPane.showMessageDialog(this, "月报已生成：\n" + file,
                    "完成", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "生成失败：" + e.getMessage(),
                    "错误", JOptionPane.ERROR_MESSAGE);
        }
    }
}

import { useCallback, useEffect, useRef, useState } from 'react';
import { api } from './api';
import { BasinMapChart } from './components/BasinMapChart';
import { CategoryPieChart } from './components/CategoryPieChart';
import { CommandHeader, type DrawerKind } from './components/CommandHeader';
import { ExceedFactorChart } from './components/ExceedFactorChart';
import { KpiStrip } from './components/KpiStrip';
import { LiveAlertFeed } from './components/LiveAlertFeed';
import { RankingPanel } from './components/RankingPanel';
import { StationRoster } from './components/StationRoster';
import { TrendChart } from './components/TrendChart';
import { AlertsDrawer } from './components/drawers/AlertsDrawer';
import { AnalyticsReportDrawer } from './components/drawers/AnalyticsReportDrawer';
import { DataQualityDrawer } from './components/drawers/DataQualityDrawer';
import { RecordsDrawer } from './components/drawers/RecordsDrawer';
import { StationDetailDrawer } from './components/drawers/StationDetailDrawer';
import type {
  AlertRecord,
  JudgeMethod,
  OverviewData,
  StationSummary,
  StatisticsResponse,
  WaterQualityRecord,
} from './types';

export function App() {
  const [overview, setOverview] = useState<OverviewData | null>(null);
  const [stations, setStations] = useState<StationSummary[]>([]);
  const [records, setRecords] = useState<WaterQualityRecord[]>([]);
  const [statistics, setStatistics] = useState<StatisticsResponse | null>(null);
  const [alerts, setAlerts] = useState<AlertRecord[]>([]);
  const [sseConnected, setSseConnected] = useState(false);

  const [selectedStationCode, setSelectedStationCode] = useState<string | null>(null);
  const [detailStationCode, setDetailStationCode] = useState<string | null>(null);
  const [activeDrawer, setActiveDrawer] = useState<DrawerKind>(null);
  const [focusedAlertId, setFocusedAlertId] = useState<string | null>(null);
  const [toast, setToast] = useState<{ msg: string; err: boolean } | null>(null);

  const refreshTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const toastTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const showToast = useCallback((msg: string, err = false) => {
    setToast({ msg, err });
    if (toastTimerRef.current) clearTimeout(toastTimerRef.current);
    toastTimerRef.current = setTimeout(() => setToast(null), 3200);
  }, []);

  const refreshAll = useCallback(async () => {
    try {
      const [ov, sts, recs, stat, alts] = await Promise.all([
        api.getOverview(),
        api.getStations(),
        api.getRecords({ limit: 160 }),
        api.getStatistics(),
        api.getAlerts(),
      ]);
      setOverview(ov);
      setStations(sts);
      setRecords(recs.records);
      setStatistics(stat);
      setAlerts(alts);
      setSelectedStationCode((prev) => {
        if (prev && sts.some((s) => s.stationCode === prev)) return prev;
        return sts[0]?.stationCode ?? null;
      });
    } catch (err) {
      showToast(`数据刷新失败：${(err as Error).message}`, true);
    }
  }, [showToast]);

  const scheduleRefresh = useCallback(() => {
    if (refreshTimerRef.current) return;
    refreshTimerRef.current = setTimeout(() => {
      refreshTimerRef.current = null;
      void refreshAll();
    }, 260);
  }, [refreshAll]);

  useEffect(() => {
    void refreshAll();

    const es = new EventSource('/api/events');
    es.addEventListener('connected', () => setSseConnected(true));
    es.addEventListener('record', () => scheduleRefresh());
    es.addEventListener('alert', () => scheduleRefresh());
    es.addEventListener('online', () => scheduleRefresh());
    es.addEventListener('method', () => scheduleRefresh());
    es.addEventListener('issue', () => scheduleRefresh());
    es.onerror = () => setSseConnected(false);

    const poll = setInterval(() => void refreshAll(), 15000);
    return () => {
      es.close();
      clearInterval(poll);
      if (refreshTimerRef.current) clearTimeout(refreshTimerRef.current);
    };
  }, [refreshAll, scheduleRefresh]);

  const handleSwitchJudgeMethod = async (method: JudgeMethod) => {
    try {
      const res = await api.setJudgeMethod(method);
      showToast(`已切换水质评价方式：${res.label}`);
      await refreshAll();
    } catch (err) {
      showToast((err as Error).message, true);
    }
  };

  const handleInspectAlert = (alertId: string) => {
    setDetailStationCode(null);
    setFocusedAlertId(alertId);
    setActiveDrawer('alerts');
  };

  return (
    <div className="cockpit-shell">
      <CommandHeader
        overview={overview}
        sseConnected={sseConnected}
        onSwitchJudgeMethod={handleSwitchJudgeMethod}
        onOpenDrawer={(kind) => {
          setFocusedAlertId(null);
          setActiveDrawer(kind);
        }}
      />

      <KpiStrip
        overview={overview}
        onOpenDrawer={(kind) => {
          setFocusedAlertId(null);
          setActiveDrawer(kind);
        }}
      />

      <main className="cockpit-grid">
        <div className="cockpit-col col-left">
          <StationRoster
            stations={stations}
            selectedStationCode={selectedStationCode}
            onSelectStation={setSelectedStationCode}
            onOpenStationDetail={(code) => setDetailStationCode(code)}
          />
          <RankingPanel
            ranking={statistics?.ranking ?? []}
            rankingRule={statistics?.rankingRule ?? overview?.rankingRule ?? ''}
            onSelectStation={setSelectedStationCode}
          />
        </div>

        <div className="cockpit-col col-center">
          <BasinMapChart
            stations={stations}
            selectedStationCode={selectedStationCode}
            onSelectStation={setSelectedStationCode}
            onOpenStationDetail={(code) => setDetailStationCode(code)}
          />
          <TrendChart
            records={records}
            stations={stations}
            selectedStationCode={selectedStationCode}
          />
        </div>

        <div className="cockpit-col col-right">
          <CategoryPieChart
            shares={statistics?.categoryShares ?? []}
            passRate={statistics?.overallPassRate ?? overview?.passRate ?? 1}
            totalCount={statistics?.overallRecordCount ?? overview?.recordTotal ?? 0}
          />
          <ExceedFactorChart stats={statistics?.exceedFactorStatistics ?? []} />
          <LiveAlertFeed
            alerts={alerts}
            onInspectAlert={handleInspectAlert}
            onOpenAllAlerts={() => {
              setFocusedAlertId(null);
              setActiveDrawer('alerts');
            }}
          />
        </div>
      </main>

      {/* 二级侧滑抽屉：站点深度详情 / 告警闭环 / 历史检索 / 统计月报 / 质控与标准 */}
      <StationDetailDrawer
        stationCode={detailStationCode}
        onClose={() => setDetailStationCode(null)}
        onInspectAlert={handleInspectAlert}
      />

      <AlertsDrawer
        open={activeDrawer === 'alerts'}
        stations={stations}
        initialAlertId={focusedAlertId}
        onClose={() => setActiveDrawer(null)}
        onAlertChanged={() => void refreshAll()}
        onToast={showToast}
      />

      <RecordsDrawer
        open={activeDrawer === 'records'}
        stations={stations}
        onClose={() => setActiveDrawer(null)}
      />

      <AnalyticsReportDrawer
        open={activeDrawer === 'reports'}
        onClose={() => setActiveDrawer(null)}
        onToast={showToast}
      />

      <DataQualityDrawer
        open={activeDrawer === 'quality'}
        stations={stations}
        onClose={() => setActiveDrawer(null)}
        onDataChanged={() => void refreshAll()}
        onToast={showToast}
      />

      {toast && (
        <div role="status" aria-live="polite" className={`toast-bar ${toast.err ? 'err' : ''}`}>
          {toast.msg}
        </div>
      )}
    </div>
  );
}

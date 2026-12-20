import {
  AlertOctagon,
  Award,
  CheckCircle2,
  Database,
  Radio,
  ShieldAlert,
} from 'lucide-react';
import type { OverviewData } from '../types';
import type { DrawerKind } from './CommandHeader';

interface KpiStripProps {
  overview: OverviewData | null;
  onOpenDrawer: (kind: DrawerKind) => void;
}

export function KpiStrip({ overview, onOpenDrawer }: KpiStripProps) {
  const totalStations = overview?.stationTotal ?? 0;
  const onlineCount = overview?.onlineCount ?? 0;
  const offlineCount = overview?.offlineCount ?? 0;
  const passRate = overview ? `${(overview.passRate * 100).toFixed(1)}%` : '--';
  const recordTotal = overview?.recordTotal ?? 0;
  const exceedTotal = overview?.exceedTotal ?? 0;
  const activeAlerts = overview?.activeAlertCount ?? 0;
  const severeAlerts = overview?.severeActiveAlertCount ?? 0;
  const avgScore = overview && recordTotal > 0 ? overview.averageScore.toFixed(1) : '--';
  const parseIssues = overview?.parseIssueCount ?? 0;

  return (
    <section className="kpi-strip" aria-label="核心水质运行指标">
      <article className="kpi-card" style={{ ['--kpi-accent' as string]: offlineCount > 0 ? '#fbbf24' : '#34d399' }}>
        <div className="kpi-head">
          <span>监测站点在线</span>
          <Radio size={15} color={offlineCount > 0 ? '#fbbf24' : '#34d399'} aria-hidden="true" />
        </div>
        <div className="kpi-val tabular">
          {onlineCount} <span style={{ fontSize: 14, color: 'var(--text-muted)' }}>/ {totalStations}</span>
        </div>
        <div className="kpi-sub">
          {offlineCount > 0 ? `当前 ${offlineCount} 站离线（已置顶标示）` : '全部监测站心跳正常'}
        </div>
      </article>

      <article className="kpi-card" style={{ ['--kpi-accent' as string]: '#2dd4bf' }}>
        <div className="kpi-head">
          <span>全流域达标率</span>
          <CheckCircle2 size={15} color="#2dd4bf" aria-hidden="true" />
        </div>
        <div className="kpi-val tabular">{recordTotal > 0 ? passRate : '--'}</div>
        <div className="kpi-sub tabular">
          达标 {Math.max(0, recordTotal - exceedTotal)} 条 · 超标 {exceedTotal} 条
        </div>
      </article>

      <button
        type="button"
        className="kpi-card clickable"
        style={{ ['--kpi-accent' as string]: '#38bdf8' }}
        onClick={() => onOpenDrawer('records')}
      >
        <div className="kpi-head">
          <span>累计汇总记录</span>
          <Database size={15} color="#38bdf8" aria-hidden="true" />
        </div>
        <div className="kpi-val tabular">{recordTotal}</div>
        <div className="kpi-sub">
          {overview?.lastRecordTime ? `最新 ${overview.lastRecordTime.slice(11)}` : '等待外部数据接入'}
        </div>
      </button>

      <button
        type="button"
        className="kpi-card clickable"
        style={{ ['--kpi-accent' as string]: severeAlerts > 0 ? '#f87171' : '#fb923c' }}
        onClick={() => onOpenDrawer('alerts')}
      >
        <div className="kpi-head">
          <span>活跃水质预警</span>
          <AlertOctagon size={15} color={severeAlerts > 0 ? '#f87171' : '#fb923c'} aria-hidden="true" />
        </div>
        <div className="kpi-val tabular">{activeAlerts}</div>
        <div className="kpi-sub tabular">
          严重 {severeAlerts} · 待确认 {overview?.pendingAlertCount ?? 0} · 点击处置
        </div>
      </button>

      <button
        type="button"
        className="kpi-card clickable"
        style={{ ['--kpi-accent' as string]: '#60a5fa' }}
        onClick={() => onOpenDrawer('reports')}
      >
        <div className="kpi-head">
          <span>流域均分 ({overview?.judgeMethod === 'WEIGHTED_SCORE' ? '加权' : '单因子'})</span>
          <Award size={15} color="#60a5fa" aria-hidden="true" />
        </div>
        <div className="kpi-val tabular">{avgScore}</div>
        <div className="kpi-sub">
          {overview?.bestStationName ? `榜首：${overview.bestStationName}` : '暂无综合评分'}
        </div>
      </button>

      <button
        type="button"
        className="kpi-card clickable"
        style={{ ['--kpi-accent' as string]: parseIssues > 0 ? '#fbbf24' : '#34d399' }}
        onClick={() => onOpenDrawer('quality')}
      >
        <div className="kpi-head">
          <span>入库质控拦截</span>
          <ShieldAlert size={15} color={parseIssues > 0 ? '#fbbf24' : '#34d399'} aria-hidden="true" />
        </div>
        <div className="kpi-val tabular">{parseIssues}</div>
        <div className="kpi-sub">E01–E07 / D01 / W01–W03 异常审计</div>
      </button>
    </section>
  );
}

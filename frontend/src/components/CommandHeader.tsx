import { useEffect, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  Database,
  FileBarChart2,
  ShieldCheck,
  Waves,
} from 'lucide-react';
import type { JudgeMethod, OverviewData } from '../types';

export type DrawerKind = 'records' | 'alerts' | 'reports' | 'quality' | null;

interface CommandHeaderProps {
  overview: OverviewData | null;
  sseConnected: boolean;
  onSwitchJudgeMethod: (method: JudgeMethod) => void;
  onOpenDrawer: (kind: DrawerKind) => void;
}

export function CommandHeader({
  overview,
  sseConnected,
  onSwitchJudgeMethod,
  onOpenDrawer,
}: CommandHeaderProps) {
  const [clock, setClock] = useState(() => formatClock(new Date()));

  useEffect(() => {
    const t = setInterval(() => setClock(formatClock(new Date())), 1000);
    return () => clearInterval(t);
  }, []);

  const currentMethod = overview?.judgeMethod ?? 'SINGLE_FACTOR';
  const activeAlerts = overview?.activeAlertCount ?? 0;

  return (
    <header className="cmd-header">
      <div className="cmd-brand">
        <div className="brand-emblem" aria-hidden="true">
          <Waves size={22} />
        </div>
        <div style={{ minWidth: 0 }}>
          <h1 className="cmd-title">智慧流域水质物联网监控指挥中心</h1>
          <p className="cmd-sub">
            A 接入监控 · B 档案判定与分级预警 · C 统计汇总与决策大屏（只读业务展示端）
          </p>
        </div>
      </div>

      <div className="cmd-telemetry">
        <span className={`status-chip ${sseConnected ? 'ok' : 'warn'}`}>
          <span className={`pulse-dot ${sseConnected ? 'live' : ''}`} aria-hidden="true" />
          {sseConnected ? '实时通道在线' : '通道重连中'}
        </span>

        <span
          className={`status-chip ${
            overview?.mqttConnected
              ? 'ok'
              : overview?.mqttStatus?.includes('失败')
                ? 'err'
                : 'warn'
          }`}
          title={overview?.mqttStatus ?? ''}
        >
          <Activity size={13} aria-hidden="true" />
          {overview?.mqttConnected ? 'EMQX 已连' : overview?.mqttStatus?.includes('失败') ? 'MQTT 异常' : '外部转发/补录'}
        </span>

        <div className="method-switch" role="group" aria-label="水质判定方式">
          <button
            type="button"
            className={`method-btn ${currentMethod === 'SINGLE_FACTOR' ? 'active' : ''}`}
            onClick={() => onSwitchJudgeMethod('SINGLE_FACTOR')}
          >
            单因子法
          </button>
          <button
            type="button"
            className={`method-btn ${currentMethod === 'WEIGHTED_SCORE' ? 'active' : ''}`}
            onClick={() => onSwitchJudgeMethod('WEIGHTED_SCORE')}
          >
            加权评分
          </button>
        </div>

        <span className="status-chip tabular mono" aria-label="当前时间">
          {clock}
        </span>
      </div>

      <nav className="cmd-nav" aria-label="业务功能抽屉">
        <button type="button" className="nav-btn" onClick={() => onOpenDrawer('records')}>
          <Database size={14} aria-hidden="true" />
          历史检索
        </button>
        <button type="button" className="nav-btn" onClick={() => onOpenDrawer('alerts')}>
          <AlertTriangle size={14} aria-hidden="true" />
          告警处置
          {activeAlerts > 0 && <span className="nav-badge tabular">{activeAlerts}</span>}
        </button>
        <button type="button" className="nav-btn" onClick={() => onOpenDrawer('reports')}>
          <FileBarChart2 size={14} aria-hidden="true" />
          统计月报
        </button>
        <button type="button" className="nav-btn" onClick={() => onOpenDrawer('quality')}>
          <ShieldCheck size={14} aria-hidden="true" />
          质控与标准
        </button>
      </nav>
    </header>
  );
}

function formatClock(d: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(
    d.getMinutes()
  )}:${pad(d.getSeconds())}`;
}

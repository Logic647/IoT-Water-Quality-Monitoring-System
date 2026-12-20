import { AlertTriangle, CheckCircle, Siren } from 'lucide-react';
import { INDICATOR_META, type AlertRecord } from '../types';

interface LiveAlertFeedProps {
  alerts: AlertRecord[];
  onInspectAlert: (alertId: string) => void;
  onOpenAllAlerts: () => void;
}

export function LiveAlertFeed({ alerts, onInspectAlert, onOpenAllAlerts }: LiveAlertFeedProps) {
  const active = alerts.filter((a) => a.status !== 'DISPOSED').slice(0, 8);

  return (
    <section className="hud-panel" aria-label="实时水质预警快报">
      <div className="panel-head">
        <h2 className="panel-title">
          <Siren size={15} color="#f87171" aria-hidden="true" />
          实时水质预警快报
        </h2>
        <button type="button" className="btn btn-sm" onClick={onOpenAllAlerts}>
          全部告警 ({alerts.length})
        </button>
      </div>

      {active.length === 0 ? (
        <div className="empty-box" style={{ height: 170 }}>
          <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 6 }}>
            <CheckCircle size={22} color="#34d399" aria-hidden="true" />
            <span>当前无未处置活跃告警</span>
          </div>
        </div>
      ) : (
        <div className="alert-feed scroller">
          {active.map((a) => {
            const factors = (a.exceedItems ?? [])
              .map((it) => `${INDICATOR_META[it.indicator]?.shortLabel ?? it.indicator}=${it.actualValue}`)
              .join(' · ');
            return (
              <article
                key={a.alertId}
                className={`alert-item ${a.level === 'SEVERE' ? 'severe' : ''}`}
              >
                <div className="alert-item-head">
                  <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                    <span className={`badge ${a.level === 'SEVERE' ? 'badge-severe' : 'badge-general'}`}>
                      <AlertTriangle size={10} aria-hidden="true" />
                      {a.level === 'SEVERE' ? '严重预警' : '一般预警'}
                    </span>
                    <strong style={{ fontSize: 12.5 }}>{a.stationName}</strong>
                    {a.consecutiveCount >= 2 && (
                      <span className="badge badge-muted tabular">连超 {a.consecutiveCount} 次</span>
                    )}
                  </div>
                  <button
                    type="button"
                    className="btn btn-sm btn-primary"
                    onClick={() => onInspectAlert(a.alertId)}
                  >
                    {a.status === 'PENDING_CONFIRM' ? '确认/处置' : '立即处置'}
                  </button>
                </div>
                <div className="alert-item-desc">
                  <span>{factors || '超标告警'}</span>
                </div>
                <div className="alert-item-desc tabular" style={{ color: 'var(--text-muted)', fontSize: 11 }}>
                  触发：{a.triggerTime} · 状态：{a.status === 'PENDING_CONFIRM' ? '待确认' : '已确认待处置'}
                </div>
              </article>
            );
          })}
        </div>
      )}
    </section>
  );
}

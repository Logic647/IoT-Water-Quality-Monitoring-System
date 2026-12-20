import { useEffect, useState } from 'react';
import { AlertTriangle, CheckCircle2, GitBranch, ShieldCheck } from 'lucide-react';
import { api } from '../../api';
import { INDICATOR_META, type AlertRecord, type StationSummary } from '../../types';
import { DrawerDialog } from '../DrawerDialog';

interface AlertsDrawerProps {
  open: boolean;
  stations: StationSummary[];
  initialAlertId: string | null;
  onClose: () => void;
  onAlertChanged: () => void;
  onToast: (msg: string, isErr?: boolean) => void;
}

export function AlertsDrawer({
  open,
  stations,
  initialAlertId,
  onClose,
  onAlertChanged,
  onToast,
}: AlertsDrawerProps) {
  const [alerts, setAlerts] = useState<AlertRecord[]>([]);
  const [stationCode, setStationCode] = useState('');
  const [status, setStatus] = useState('');
  const [level, setLevel] = useState('');
  const [selectedId, setSelectedId] = useState<string | null>(initialAlertId);

  const [operator, setOperator] = useState('值班调度员');
  const [disposalPerson, setDisposalPerson] = useState('流域处置专员');
  const [measures, setMeasures] = useState('');
  const [conclusion, setConclusion] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const loadAlerts = async () => {
    const list = await api.getAlerts({ stationCode, status, level });
    setAlerts(list);
    if (initialAlertId && list.some((a) => a.alertId === initialAlertId)) {
      setSelectedId(initialAlertId);
    } else if (!selectedId || !list.some((a) => a.alertId === selectedId)) {
      setSelectedId(list[0]?.alertId ?? null);
    }
  };

  useEffect(() => {
    if (!open) return;
    if (initialAlertId) setSelectedId(initialAlertId);
    void loadAlerts();
  }, [open, stationCode, status, level, initialAlertId]);

  const selected = alerts.find((a) => a.alertId === selectedId) ?? alerts[0] ?? null;

  // 还原连续超标升级链
  const chain: AlertRecord[] = [];
  if (selected) {
    const byId = new Map(alerts.map((a) => [a.alertId, a]));
    let cur: AlertRecord | undefined = selected;
    const guard = new Set<string>();
    while (cur && !guard.has(cur.alertId)) {
      guard.add(cur.alertId);
      chain.unshift(cur);
      cur = cur.parentAlertId ? byId.get(cur.parentAlertId) : undefined;
    }
  }

  const handleConfirm = async () => {
    if (!selected || !operator.trim()) return;
    setSubmitting(true);
    try {
      await api.confirmAlert(selected.alertId, operator.trim());
      onToast(`告警 ${selected.alertId} 已确认`);
      await loadAlerts();
      onAlertChanged();
    } catch (err) {
      onToast((err as Error).message, true);
    } finally {
      setSubmitting(false);
    }
  };

  const handleDispose = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected) return;
    setSubmitting(true);
    try {
      await api.disposeAlert(selected.alertId, {
        disposalPerson: disposalPerson.trim(),
        measures: measures.trim(),
        conclusion: conclusion.trim(),
      });
      setMeasures('');
      setConclusion('');
      onToast(`告警 ${selected.alertId} 已完成处置闭环`);
      await loadAlerts();
      onAlertChanged();
    } catch (err) {
      onToast((err as Error).message, true);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <DrawerDialog
      open={open}
      title="水质告警中心与处置闭环"
      subtitle="全生命周期管理：待确认 → 已确认 → 已处置（含连续超标升级链与超标时刻数据快照）"
      icon={<AlertTriangle size={17} color="#f87171" aria-hidden="true" />}
      onClose={onClose}
    >
      <div className="filter-bar">
        <label className="field-group">
          站点
          <select className="field-select" value={stationCode} onChange={(e) => setStationCode(e.target.value)}>
            <option value="">全部站点</option>
            {stations.map((s) => (
              <option key={s.stationCode} value={s.stationCode}>
                {s.stationName}
              </option>
            ))}
          </select>
        </label>
        <label className="field-group">
          状态
          <select className="field-select" value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">全部状态</option>
            <option value="PENDING_CONFIRM">待确认</option>
            <option value="CONFIRMED">已确认</option>
            <option value="DISPOSED">已处置</option>
          </select>
        </label>
        <label className="field-group">
          等级
          <select className="field-select" value={level} onChange={(e) => setLevel(e.target.value)}>
            <option value="">全部等级</option>
            <option value="SEVERE">严重预警</option>
            <option value="GENERAL">一般预警</option>
          </select>
        </label>
        <a className="btn" href={api.exportUrl('alerts')} download>
          导出告警 CSV
        </a>
      </div>

      <div className="table-wrapper" tabIndex={0} role="region" aria-label="水质告警记录表">
        <table className="data-table">
          <thead>
            <tr>
              <th>触发时间</th>
              <th>站点</th>
              <th>等级</th>
              <th>状态</th>
              <th>连超次数</th>
              <th>超标因子</th>
            </tr>
          </thead>
          <tbody>
            {alerts.length === 0 ? (
              <tr>
                <td colSpan={6} style={{ textAlign: 'center', padding: 20, color: 'var(--text-muted)' }}>
                  暂无符合条件的告警记录
                </td>
              </tr>
            ) : (
              alerts.map((a) => (
                <tr
                  key={a.alertId}
                  className={selected?.alertId === a.alertId ? 'row-selected' : undefined}
                  style={{ cursor: 'pointer' }}
                  onClick={() => setSelectedId(a.alertId)}
                >
                  <td className="tabular">{a.triggerTime}</td>
                  <td>{a.stationName}</td>
                  <td>
                    <span className={`badge ${a.level === 'SEVERE' ? 'badge-severe' : 'badge-general'}`}>
                      {a.level === 'SEVERE' ? '严重' : '一般'}
                    </span>
                  </td>
                  <td>
                    <span
                      className={`badge ${
                        a.status === 'DISPOSED'
                          ? 'badge-ok'
                          : a.status === 'CONFIRMED'
                            ? 'badge-general'
                            : 'badge-severe'
                      }`}
                    >
                      {a.status === 'PENDING_CONFIRM' ? '待确认' : a.status === 'CONFIRMED' ? '已确认' : '已处置'}
                    </span>
                  </td>
                  <td className="tabular">{a.consecutiveCount}</td>
                  <td>
                    {(a.exceedItems ?? [])
                      .map((it) => `${INDICATOR_META[it.indicator]?.shortLabel ?? it.indicator}=${it.actualValue}`)
                      .join(' · ')}
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>

      {selected && (
        <div className="section-card">
          <div className="panel-head">
            <h2>
              告警详情 · <span className="mono">{selected.alertId}</span>（{selected.stationName}）
            </h2>
            <span className={`badge ${selected.level === 'SEVERE' ? 'badge-severe' : 'badge-general'}`}>
              {selected.level === 'SEVERE' ? '严重预警' : '一般预警'} · 连超 {selected.consecutiveCount} 次
            </span>
          </div>

          {chain.length > 1 && (
            <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 6, fontSize: 12 }}>
              <GitBranch size={14} color="#fbbf24" aria-hidden="true" />
              <span style={{ color: 'var(--text-secondary)' }}>升级链：</span>
              {chain.map((node, idx) => (
                <span key={node.alertId} style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                  <button type="button" className="btn btn-sm" onClick={() => setSelectedId(node.alertId)}>
                    第{node.consecutiveCount}次 ({node.level === 'SEVERE' ? '严重' : '一般'})
                  </button>
                  {idx < chain.length - 1 && <span aria-hidden="true">→</span>}
                </span>
              ))}
            </div>
          )}

          {selected.triggerRecord && (
            <div className="grid-5 tabular">
              <div className="metric-tile">
                <span className="mini-k">pH 快照</span>
                <strong>{selected.triggerRecord.ph.toFixed(2)}</strong>
              </div>
              <div className="metric-tile">
                <span className="mini-k">溶解氧 mg/L</span>
                <strong>{selected.triggerRecord.dissolvedOxygen.toFixed(2)}</strong>
              </div>
              <div className="metric-tile">
                <span className="mini-k">浊度 NTU</span>
                <strong>{selected.triggerRecord.turbidity.toFixed(1)}</strong>
              </div>
              <div className="metric-tile">
                <span className="mini-k">氨氮 mg/L</span>
                <strong>{selected.triggerRecord.ammoniaNitrogen.toFixed(3)}</strong>
              </div>
              <div className="metric-tile">
                <span className="mini-k">水温 ℃</span>
                <strong>{selected.triggerRecord.waterTemperature.toFixed(1)}</strong>
              </div>
            </div>
          )}

          {selected.status === 'PENDING_CONFIRM' && (
            <div style={{ display: 'flex', gap: 8, alignItems: 'flex-end', flexWrap: 'wrap' }}>
              <label className="field-group" style={{ flex: 1, minWidth: 200 }}>
                确认人姓名
                <input
                  className="field-input"
                  value={operator}
                  onChange={(e) => setOperator(e.target.value)}
                  required
                />
              </label>
              <button
                type="button"
                className="btn btn-primary"
                disabled={submitting || !operator.trim()}
                onClick={handleConfirm}
              >
                <ShieldCheck size={14} aria-hidden="true" />
                确认告警
              </button>
            </div>
          )}

          {selected.status === 'CONFIRMED' && (
            <form onSubmit={handleDispose} style={{ display: 'grid', gap: 10 }}>
              <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
                已由 <b>{selected.confirmedBy}</b> 于 {selected.confirmTime} 确认，请填写处置闭环记录：
              </div>
              <label className="field-group">
                处置人
                <input
                  className="field-input"
                  value={disposalPerson}
                  onChange={(e) => setDisposalPerson(e.target.value)}
                  required
                />
              </label>
              <label className="field-group">
                现场处置措施
                <textarea
                  className="field-textarea"
                  rows={2}
                  value={measures}
                  onChange={(e) => setMeasures(e.target.value)}
                  placeholder="例如：启动应急曝气增氧，排查上游支流排口并加密人工复测"
                  required
                />
              </label>
              <label className="field-group">
                处置结论
                <input
                  className="field-input"
                  value={conclusion}
                  onChange={(e) => setConclusion(e.target.value)}
                  placeholder="例如：复测氨氮与 pH 均已回落至标准限值内，解除预警"
                  required
                />
              </label>
              <div>
                <button type="submit" className="btn btn-primary" disabled={submitting}>
                  <CheckCircle2 size={14} aria-hidden="true" />
                  提交处置结案
                </button>
              </div>
            </form>
          )}

          {selected.status === 'DISPOSED' && selected.disposal && (
            <div style={{ fontSize: 12.5, color: '#6ee7b7', display: 'grid', gap: 4 }}>
              <div>
                已结案 · 确认人：{selected.confirmedBy}（{selected.confirmTime}）
              </div>
              <div>
                处置人：{selected.disposal.disposalPerson}（{selected.disposal.disposalTime}）
              </div>
              <div>处置措施：{selected.disposal.measures}</div>
              <div>处置结论：{selected.disposal.conclusion}</div>
            </div>
          )}
        </div>
      )}
    </DrawerDialog>
  );
}

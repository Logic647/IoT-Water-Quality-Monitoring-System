import { useEffect, useState } from 'react';
import { ShieldCheck } from 'lucide-react';
import { api } from '../../api';
import {
  INDICATOR_META,
  INDICATOR_ORDER,
  type ParseIssue,
  type StandardSummary,
  type StationSummary,
} from '../../types';
import { DrawerDialog } from '../DrawerDialog';

interface DataQualityDrawerProps {
  open: boolean;
  stations: StationSummary[];
  onClose: () => void;
  onDataChanged: () => void;
  onToast: (msg: string, isErr?: boolean) => void;
}

export function DataQualityDrawer({
  open,
  stations,
  onClose,
  onDataChanged,
  onToast,
}: DataQualityDrawerProps) {
  const [tab, setTab] = useState<'issues' | 'manual' | 'standards'>('issues');
  const [issues, setIssues] = useState<ParseIssue[]>([]);
  const [standards, setStandards] = useState<StandardSummary[]>([]);

  const [stationCode, setStationCode] = useState('');
  const [ph, setPh] = useState('7.25');
  const [doVal, setDoVal] = useState('7.90');
  const [turbidity, setTurbidity] = useState('3.6');
  const [ammonia, setAmmonia] = useState('0.25');
  const [temp, setTemp] = useState('19.8');
  const [feedback, setFeedback] = useState<string | null>(null);

  useEffect(() => {
    if (!open) return;
    if (!stationCode && stations.length > 0) {
      setStationCode(stations[0].stationCode);
    }
    void api.getParseIssues().then(setIssues);
    void api.getStandards().then(setStandards);
  }, [open, stations]);

  const handleManualSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setFeedback(null);
    const resp = await api.submitManual({
      stationCode,
      ph: Number(ph),
      dissolvedOxygen: Number(doVal),
      turbidity: Number(turbidity),
      ammoniaNitrogen: Number(ammonia),
      waterTemperature: Number(temp),
    });
    if (resp.ok) {
      setFeedback('人工采样数据已通过成员 A 校验并完成判定入库。');
      onToast('人工采样补录成功');
      onDataChanged();
    } else {
      const reasons = (resp.data?.issues ?? []).map((i: ParseIssue) => `[${i.code}] ${i.message}`).join('；');
      const msg = reasons || resp.data?.error || '录入未通过校验';
      setFeedback(`拦截：${msg}`);
      onToast(msg, true);
      void api.getParseIssues().then(setIssues);
    }
  };

  return (
    <DrawerDialog
      open={open}
      title="数据质控审计、人工采样补录与 GB 3838 标准参考"
      subtitle="入库异常追溯（E01–E07 / D01 / W01–W03）· 人工实测补录 · 地表水评价限值"
      icon={<ShieldCheck size={17} color="#2dd4bf" aria-hidden="true" />}
      onClose={onClose}
    >
      <div className="tab-strip" role="tablist">
        <button
          type="button"
          role="tab"
          aria-selected={tab === 'issues'}
          className={`tab-btn ${tab === 'issues' ? 'active' : ''}`}
          onClick={() => setTab('issues')}
        >
          入库质控异常日志 ({issues.length})
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === 'manual'}
          className={`tab-btn ${tab === 'manual' ? 'active' : ''}`}
          onClick={() => setTab('manual')}
        >
          人工采样监测补录
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === 'standards'}
          className={`tab-btn ${tab === 'standards' ? 'active' : ''}`}
          onClick={() => setTab('standards')}
        >
          GB 3838 评价标准一览
        </button>
      </div>

      {tab === 'issues' && (
        <div className="table-wrapper" tabIndex={0} role="region" aria-label="解析异常与警告审计日志">
          <table className="data-table">
            <thead>
              <tr>
                <th>发生时间</th>
                <th>规则码</th>
                <th>级别</th>
                <th>主题</th>
                <th>拦截 / 警告原因</th>
              </tr>
            </thead>
            <tbody>
              {issues.length === 0 ? (
                <tr>
                  <td colSpan={5} style={{ textAlign: 'center', padding: 22, color: 'var(--text-muted)' }}>
                    当前无异常报文拦截记录
                  </td>
                </tr>
              ) : (
                issues.map((it, idx) => (
                  <tr key={idx}>
                    <td className="tabular" style={{ whiteSpace: 'nowrap' }}>{it.occurredAt ?? '--'}</td>
                    <td className="mono">{it.code}</td>
                    <td>
                      <span className={`badge ${it.level === 'ERROR' ? 'badge-severe' : 'badge-general'}`}>
                        {it.level}
                      </span>
                    </td>
                    <td className="mono" style={{ maxWidth: 180, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                      {it.topic || '--'}
                    </td>
                    <td>{it.message}</td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      )}

      {tab === 'manual' && (
        <form className="section-card" onSubmit={handleManualSubmit}>
          <h2>现场人工采样实验室监测补录（走 A 统一校验与 B/C 判定归档）</h2>
          <div className="grid-2">
            <label className="field-group">
              所属监测站
              <select className="field-select" value={stationCode} onChange={(e) => setStationCode(e.target.value)} required>
                {stations.map((s) => (
                  <option key={s.stationCode} value={s.stationCode}>
                    {s.stationName} ({s.stationCode})
                  </option>
                ))}
              </select>
            </label>
            <label className="field-group">
              pH 值（0 ~ 14）
              <input type="number" step="0.01" className="field-input" value={ph} onChange={(e) => setPh(e.target.value)} required />
            </label>
            <label className="field-group">
              溶解氧（mg/L，0 ~ 20）
              <input type="number" step="0.01" className="field-input" value={doVal} onChange={(e) => setDoVal(e.target.value)} required />
            </label>
            <label className="field-group">
              浊度（NTU，0 ~ 1000）
              <input type="number" step="0.1" className="field-input" value={turbidity} onChange={(e) => setTurbidity(e.target.value)} required />
            </label>
            <label className="field-group">
              氨氮（mg/L，0 ~ 50）
              <input type="number" step="0.001" className="field-input" value={ammonia} onChange={(e) => setAmmonia(e.target.value)} required />
            </label>
            <label className="field-group">
              水温（℃，-5 ~ 60）
              <input type="number" step="0.1" className="field-input" value={temp} onChange={(e) => setTemp(e.target.value)} required />
            </label>
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
            <button type="submit" className="btn btn-primary">
              提交采样数据入库
            </button>
            {feedback && (
              <span style={{ fontSize: 12.5, color: feedback.startsWith('拦截') ? '#fecaca' : '#6ee7b7' }}>
                {feedback}
              </span>
            )}
          </div>
        </form>
      )}

      {tab === 'standards' && (
        <div style={{ display: 'grid', gap: 10 }}>
          {standards.map((std) => (
            <div key={std.waterBodyType} className="section-card">
              <div className="panel-head">
                <h2>
                  {std.waterBodyTypeLabel}（达标评价基准：{std.evaluationClassLabel}）
                </h2>
              </div>
              <div className="grid-5 tabular">
                {INDICATOR_ORDER.map((k) => {
                  const lim = std.evaluationLimits[k];
                  const weight = std.weights?.[k];
                  const range =
                    lim?.min != null && lim?.max != null
                      ? `${lim.min} ~ ${lim.max}`
                      : lim?.min != null
                        ? `≥ ${lim.min}`
                        : lim?.max != null
                          ? `≤ ${lim.max}`
                          : '--';
                  return (
                    <div key={k} className="metric-tile">
                      <span className="mini-k">{INDICATOR_META[k].label}</span>
                      <strong>{range}</strong>
                      <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>
                        权重 {weight != null ? `${Math.round(weight * 100)}%` : '--'}
                      </span>
                    </div>
                  );
                })}
              </div>
            </div>
          ))}
        </div>
      )}
    </DrawerDialog>
  );
}

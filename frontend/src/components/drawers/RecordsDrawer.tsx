import { useEffect, useState } from 'react';
import { Database, Download, Search } from 'lucide-react';
import { api } from '../../api';
import { CLASS_META, INDICATOR_META, type StationSummary, type WaterQualityRecord } from '../../types';
import { DrawerDialog } from '../DrawerDialog';

interface RecordsDrawerProps {
  open: boolean;
  stations: StationSummary[];
  onClose: () => void;
}

export function RecordsDrawer({ open, stations, onClose }: RecordsDrawerProps) {
  const [stationCode, setStationCode] = useState('');
  const [exceeded, setExceeded] = useState('');
  const [category, setCategory] = useState('');
  const [startTime, setStartTime] = useState('');
  const [endTime, setEndTime] = useState('');
  const [records, setRecords] = useState<WaterQualityRecord[]>([]);
  const [total, setTotal] = useState(0);
  const [expandedKey, setExpandedKey] = useState<string | null>(null);

  const runQuery = async () => {
    const resp = await api.getRecords({
      stationCode,
      exceeded,
      category,
      startTime,
      endTime,
      limit: 150,
    });
    setRecords(resp.records);
    setTotal(resp.total);
  };

  useEffect(() => {
    if (!open) return;
    void runQuery();
  }, [open]);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    void runQuery();
  };

  return (
    <DrawerDialog
      open={open}
      title="全流域监测历史记录多维检索"
      subtitle={`符合条件总计 ${total} 条（当前展示前 ${records.length} 条），支持按条件一键导出 CSV`}
      icon={<Database size={17} color="#38bdf8" aria-hidden="true" />}
      onClose={onClose}
    >
      <form className="filter-bar" onSubmit={handleSubmit}>
        <label className="field-group">
          监测站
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
          达标状态
          <select className="field-select" value={exceeded} onChange={(e) => setExceeded(e.target.value)}>
            <option value="">全部</option>
            <option value="true">仅超标</option>
            <option value="false">仅达标</option>
          </select>
        </label>
        <label className="field-group">
          水质类别
          <select className="field-select" value={category} onChange={(e) => setCategory(e.target.value)}>
            <option value="">全部类别</option>
            <option value="I">Ⅰ类</option>
            <option value="II">Ⅱ类</option>
            <option value="III">Ⅲ类</option>
            <option value="IV">Ⅳ类</option>
            <option value="V">Ⅴ类</option>
            <option value="INFERIOR_V">劣Ⅴ类</option>
          </select>
        </label>
        <label className="field-group">
          起始时间
          <input
            type="datetime-local"
            className="field-input"
            value={startTime}
            onChange={(e) => setStartTime(e.target.value)}
          />
        </label>
        <label className="field-group">
          截止时间
          <input
            type="datetime-local"
            className="field-input"
            value={endTime}
            onChange={(e) => setEndTime(e.target.value)}
          />
        </label>
        <button type="submit" className="btn btn-primary">
          <Search size={13} aria-hidden="true" />
          检索
        </button>
        <a
          className="btn"
          href={api.exportUrl('records', { stationCode, exceeded, category, startTime, endTime })}
          download
        >
          <Download size={13} aria-hidden="true" />
          导出 CSV
        </a>
      </form>

      <div className="table-wrapper" tabIndex={0} role="region" aria-label="监测历史数据表">
        <table className="data-table">
          <thead>
            <tr>
              <th>采集时间</th>
              <th>站点</th>
              <th>pH</th>
              <th>溶解氧</th>
              <th>浊度</th>
              <th>氨氮</th>
              <th>水温</th>
              <th>类别</th>
              <th>得分</th>
              <th>状态</th>
            </tr>
          </thead>
          <tbody>
            {records.length === 0 ? (
              <tr>
                <td colSpan={10} style={{ textAlign: 'center', padding: 22, color: 'var(--text-muted)' }}>
                  未检索到监测数据
                </td>
              </tr>
            ) : (
              records.map((r) => {
                const rowKey = `${r.stationCode}_${r.collectTime}`;
                const cls = r.category ? CLASS_META[r.category] : null;
                const isExpanded = expandedKey === rowKey;
                return (
                  <tr
                    key={rowKey}
                    className={r.exceeded ? 'row-exceed' : undefined}
                    style={{ cursor: 'pointer' }}
                    onClick={() => setExpandedKey(isExpanded ? null : rowKey)}
                    title="点击查看超标明细"
                  >
                    <td className="tabular" style={{ whiteSpace: 'nowrap' }}>{r.collectTime}</td>
                    <td>{r.stationName}</td>
                    <td className="tabular">{r.ph.toFixed(2)}</td>
                    <td className="tabular">{r.dissolvedOxygen.toFixed(2)}</td>
                    <td className="tabular">{r.turbidity.toFixed(1)}</td>
                    <td className="tabular">{r.ammoniaNitrogen.toFixed(3)}</td>
                    <td className="tabular">{r.waterTemperature.toFixed(1)}</td>
                    <td>
                      <span
                        className="badge"
                        style={cls ? { color: cls.color, background: cls.bg, borderColor: cls.border } : undefined}
                      >
                        {r.categoryLabel}
                      </span>
                    </td>
                    <td className="tabular">{r.score != null ? r.score.toFixed(1) : '--'}</td>
                    <td>
                      <span className={`badge ${r.exceeded ? 'badge-severe' : 'badge-ok'}`}>
                        {r.exceeded ? '超标' : '达标'}
                      </span>
                    </td>
                  </tr>
                );
              })
            )}
          </tbody>
        </table>
      </div>

      {expandedKey && (() => {
        const rec = records.find((r) => `${r.stationCode}_${r.collectTime}` === expandedKey);
        if (!rec) return null;
        return (
          <div className="section-card">
            <h2>
              单条判定明细 · {rec.stationName} ({rec.collectTime})
            </h2>
            <div style={{ fontSize: 12.5, color: 'var(--text-secondary)' }}>
              来源：{rec.sourceLabel || rec.source} · 设备：{rec.deviceCode || '--'} · 报文ID：
              <span className="mono">{rec.msgId || '--'}</span>
            </div>
            {(rec.exceedItems ?? []).length === 0 ? (
              <div style={{ color: '#6ee7b7', fontSize: 12.5 }}>全部 5 项指标均满足对应水体评价标准。</div>
            ) : (
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
                {rec.exceedItems.map((it, idx) => (
                  <span key={idx} className="badge badge-severe">
                    {INDICATOR_META[it.indicator]?.label ?? it.indicator}：{it.actualValue}（限值 {it.limitValue}，超标{' '}
                    {(it.exceedMultiple * 100).toFixed(1)}%）
                  </span>
                ))}
              </div>
            )}
          </div>
        );
      })()}
    </DrawerDialog>
  );
}

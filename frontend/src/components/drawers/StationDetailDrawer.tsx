import { useEffect, useMemo, useState } from 'react';
import type { EChartsOption } from 'echarts';
import { Activity, MapPin, Radio, User, WifiOff } from 'lucide-react';
import { api } from '../../api';
import {
  CLASS_META,
  INDICATOR_META,
  INDICATOR_ORDER,
  type IndicatorKey,
  type StationDetailResponse,
} from '../../types';
import { DrawerDialog } from '../DrawerDialog';
import { EChartBox } from '../EChartBox';

interface StationDetailDrawerProps {
  stationCode: string | null;
  onClose: () => void;
  onInspectAlert: (alertId: string) => void;
}

export function StationDetailDrawer({
  stationCode,
  onClose,
  onInspectAlert,
}: StationDetailDrawerProps) {
  const [detail, setDetail] = useState<StationDetailResponse | null>(null);
  const [indicator, setIndicator] = useState<IndicatorKey>('PH');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!stationCode) return;
    let alive = true;
    setError(null);
    api
      .getStationDetail(stationCode)
      .then((d) => {
        if (alive) setDetail(d);
      })
      .catch((err: Error) => {
        if (alive) setError(err.message);
      });
    return () => {
      alive = false;
    };
  }, [stationCode]);

  const trendOption = useMemo<EChartsOption>(() => {
    if (!detail) return {};
    const meta = INDICATOR_META[indicator];
    const limit = detail.evaluationLimits?.[indicator];
    const times = detail.trend.map((r) => (r.collectTime ? r.collectTime.slice(5, 19) : ''));
    const data = detail.trend.map((r) => {
      const val = Number(r[meta.field]);
      const exceeded = (r.exceedItems ?? []).some((e) => e.indicator === indicator);
      return {
        value: val,
        itemStyle: exceeded ? { color: '#f87171', borderColor: '#fff', borderWidth: 1.5 } : undefined,
        symbolSize: exceeded ? 9 : 5,
      };
    });
    const markLines: Array<Record<string, unknown>> = [];
    if (limit?.max != null) {
      markLines.push({
        yAxis: limit.max,
        lineStyle: { color: '#f87171', type: 'dashed' },
        label: { formatter: `上限 ${limit.max}`, color: '#fecaca' },
      });
    }
    if (limit?.min != null) {
      markLines.push({
        yAxis: limit.min,
        lineStyle: { color: '#fbbf24', type: 'dashed' },
        label: { formatter: `下限 ${limit.min}`, color: '#fde68a' },
      });
    }

    return {
      backgroundColor: 'transparent',
      grid: { left: 48, right: 24, top: 24, bottom: 32 },
      tooltip: {
        trigger: 'axis',
        backgroundColor: 'rgba(8, 18, 36, 0.96)',
        borderColor: '#38bdf8',
        textStyle: { color: '#f0f7ff', fontSize: 12 },
      },
      xAxis: {
        type: 'category',
        data: times,
        axisLine: { lineStyle: { color: '#24486f' } },
        axisLabel: { color: '#94b4d4', fontSize: 11 },
      },
      yAxis: {
        type: 'value',
        name: meta.unit || meta.shortLabel,
        nameTextStyle: { color: '#84a6c8', fontSize: 11 },
        scale: true,
        axisLabel: { color: '#94b4d4', fontSize: 11 },
        splitLine: { lineStyle: { color: 'rgba(56, 189, 248, 0.12)', type: 'dashed' } },
      },
      series: [
        {
          name: meta.label,
          type: 'line',
          smooth: 0.25,
          lineStyle: { color: meta.color, width: 2.2 },
          itemStyle: { color: meta.color },
          markLine: markLines.length > 0 ? { symbol: 'none', silent: true, data: markLines } : undefined,
          data,
        },
      ],
    };
  }, [detail, indicator]);

  const st = detail?.station;
  const latest = st?.latestRecord;
  const cls = st?.latestCategory ? CLASS_META[st.latestCategory] : null;

  return (
    <DrawerDialog
      open={Boolean(stationCode)}
      title={st ? `${st.stationName} (${st.stationCode})` : '监测站点深度详情'}
      subtitle={
        st ? `${st.basin || '主流域'} · ${st.waterBodyTypeLabel} · 周期 ${st.reportIntervalSeconds}s` : undefined
      }
      icon={<Activity size={17} color="#22d3ee" aria-hidden="true" />}
      onClose={onClose}
    >
      {error && <div className="empty-box" style={{ color: '#fecaca' }}>{error}</div>}
      {!detail && !error && <div className="empty-box">正在加载站点聚合数据...</div>}

      {detail && st && (
        <>
          <div className="section-card">
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 10, alignItems: 'center', justifyContent: 'space-between' }}>
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 14, fontSize: 12.5, color: 'var(--text-secondary)' }}>
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5 }}>
                  <MapPin size={13} aria-hidden="true" />
                  {st.location || '未登记位置'}
                </span>
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5 }}>
                  <User size={13} aria-hidden="true" />
                  责任人：{st.responsiblePerson || '未指定'}
                </span>
                <span className="tabular">最近心跳：{st.lastReportTime ?? '暂无'}</span>
              </div>
              <div style={{ display: 'flex', gap: 6 }}>
                <span className={`badge ${st.online ? 'badge-online' : 'badge-offline'}`}>
                  {st.online ? <Radio size={11} aria-hidden="true" /> : <WifiOff size={11} aria-hidden="true" />}
                  {st.online ? '在线' : '离线'}
                </span>
                <span
                  className="badge"
                  style={
                    cls
                      ? { color: cls.color, background: cls.bg, borderColor: cls.border }
                      : undefined
                  }
                >
                  {st.latestCategoryLabel}
                  {st.latestScore != null ? ` · ${st.latestScore.toFixed(1)}分` : ''}
                </span>
              </div>
            </div>
          </div>

          <div className="grid-5">
            {INDICATOR_ORDER.map((key) => {
              const meta = INDICATOR_META[key];
              const val = latest ? Number(latest[meta.field]) : null;
              const limit = detail.evaluationLimits?.[key];
              const exceeded = Boolean(latest?.exceedItems?.some((e) => e.indicator === key));
              const limitText =
                limit?.min != null && limit?.max != null
                  ? `${limit.min}~${limit.max}`
                  : limit?.min != null
                    ? `≥ ${limit.min}`
                    : limit?.max != null
                      ? `≤ ${limit.max}`
                      : '参考项';

              return (
                <div key={key} className={`metric-tile ${exceeded ? 'exceeded' : ''}`}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 11.5, color: 'var(--text-secondary)' }}>
                    <span>{meta.label}</span>
                    {exceeded && <span style={{ color: '#fecaca', fontWeight: 700 }}>超标</span>}
                  </div>
                  <div className="tabular" style={{ fontSize: 20, fontWeight: 800, color: exceeded ? '#f87171' : meta.color }}>
                    {val != null ? val.toFixed(meta.decimals) : '--'}
                    <span style={{ fontSize: 11, fontWeight: 500, marginLeft: 3, color: 'var(--text-muted)' }}>
                      {meta.unit}
                    </span>
                  </div>
                  <div style={{ fontSize: 11, color: 'var(--text-muted)' }}>限值：{limitText}</div>
                </div>
              );
            })}
          </div>

          <div className="section-card">
            <div className="panel-head">
              <h2>历史曲线（近 {detail.trend.length} 条）</h2>
              <div className="seg-group">
                {INDICATOR_ORDER.map((k) => (
                  <button
                    key={k}
                    type="button"
                    className={`seg-btn ${indicator === k ? 'active' : ''}`}
                    onClick={() => setIndicator(k)}
                  >
                    {INDICATOR_META[k].shortLabel}
                  </button>
                ))}
              </div>
            </div>
            {detail.trend.length === 0 ? (
              <div className="empty-box" style={{ height: 180 }}>该监测站暂无历史记录</div>
            ) : (
              <EChartBox option={trendOption} height={210} ariaLabel="站点单指标历史趋势" />
            )}
          </div>

          <div className="section-card">
            <h2>该站关联告警（{detail.alerts.length}）</h2>
            {detail.alerts.length === 0 ? (
              <div className="empty-box">该站暂无历史告警</div>
            ) : (
              <div className="table-wrapper" tabIndex={0} role="region" aria-label="站点告警列表">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>触发时间</th>
                      <th>等级</th>
                      <th>状态</th>
                      <th>连超</th>
                      <th>超标因子</th>
                      <th>操作</th>
                    </tr>
                  </thead>
                  <tbody>
                    {detail.alerts.slice(0, 12).map((a) => (
                      <tr key={a.alertId}>
                        <td className="tabular">{a.triggerTime}</td>
                        <td>
                          <span className={`badge ${a.level === 'SEVERE' ? 'badge-severe' : 'badge-general'}`}>
                            {a.level === 'SEVERE' ? '严重' : '一般'}
                          </span>
                        </td>
                        <td>{a.status === 'PENDING_CONFIRM' ? '待确认' : a.status === 'CONFIRMED' ? '已确认' : '已处置'}</td>
                        <td className="tabular">{a.consecutiveCount}</td>
                        <td>{(a.exceedItems ?? []).map((i) => INDICATOR_META[i.indicator]?.shortLabel ?? i.indicator).join('、')}</td>
                        <td>
                          <button type="button" className="btn btn-sm" onClick={() => onInspectAlert(a.alertId)}>
                            查看/处置
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}
    </DrawerDialog>
  );
}

import { useMemo, useState } from 'react';
import type { EChartsOption } from 'echarts';
import { TrendingUp } from 'lucide-react';
import {
  INDICATOR_META,
  INDICATOR_ORDER,
  type IndicatorKey,
  type StationSummary,
  type WaterQualityRecord,
} from '../types';
import { EChartBox } from './EChartBox';

interface TrendChartProps {
  records: WaterQualityRecord[];
  stations: StationSummary[];
  selectedStationCode: string | null;
}

const STATION_COLORS = ['#22d3ee', '#34d399', '#a78bfa', '#fbbf24', '#f472b6', '#60a5fa'];

export function TrendChart({ records, stations, selectedStationCode }: TrendChartProps) {
  const [mode, setMode] = useState<'single' | 'compare'>('single');
  const [indicator, setIndicator] = useState<IndicatorKey>('PH');

  const activeStation =
    stations.find((s) => s.stationCode === selectedStationCode) ?? stations[0] ?? null;

  const option = useMemo<EChartsOption>(() => {
    const meta = INDICATOR_META[indicator];
    const asc = [...records].reverse();

    if (mode === 'single') {
      const targetCode = activeStation?.stationCode;
      const list = targetCode ? asc.filter((r) => r.stationCode === targetCode).slice(-40) : asc.slice(-40);
      const limit = activeStation?.evaluationLimits?.[indicator];

      const times = list.map((r) => (r.collectTime ? r.collectTime.slice(11) : ''));
      const values = list.map((r) => {
        const val = Number(r[meta.field]);
        const isExceeded = (r.exceedItems ?? []).some((item) => item.indicator === indicator);
        return {
          value: val,
          itemStyle: isExceeded ? { color: '#f87171', borderColor: '#ffffff', borderWidth: 1.5 } : undefined,
          symbolSize: isExceeded ? 9 : 5,
        };
      });

      const markLines: Array<Record<string, unknown>> = [];
      if (limit?.max != null) {
        markLines.push({
          yAxis: limit.max,
          name: '标准上限',
          lineStyle: { color: '#f87171', type: 'dashed', width: 1.5 },
          label: { formatter: `上限 ${limit.max}`, color: '#fecaca', fontSize: 11 },
        });
      }
      if (limit?.min != null) {
        markLines.push({
          yAxis: limit.min,
          name: '标准下限',
          lineStyle: { color: '#fbbf24', type: 'dashed', width: 1.5 },
          label: { formatter: `下限 ${limit.min}`, color: '#fde68a', fontSize: 11 },
        });
      }

      return {
        backgroundColor: 'transparent',
        grid: { left: 46, right: 24, top: 28, bottom: 38 },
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
          axisLine: { show: false },
          axisLabel: { color: '#94b4d4', fontSize: 11 },
          splitLine: { lineStyle: { color: 'rgba(56, 189, 248, 0.12)', type: 'dashed' } },
        },
        series: [
          {
            name: `${activeStation?.stationName ?? '单站'} · ${meta.label}`,
            type: 'line',
            smooth: 0.25,
            showSymbol: true,
            lineStyle: { color: meta.color, width: 2.2 },
            itemStyle: { color: meta.color },
            areaStyle: {
              color: {
                type: 'linear',
                x: 0,
                y: 0,
                x2: 0,
                y2: 1,
                colorStops: [
                  { offset: 0, color: 'rgba(56, 189, 248, 0.28)' },
                  { offset: 1, color: 'rgba(56, 189, 248, 0.01)' },
                ],
              },
            },
            markLine: markLines.length > 0 ? { symbol: 'none', silent: true, data: markLines } : undefined,
            data: values,
          },
        ],
      };
    }

    // 多站同指标对比
    const recent = asc.slice(-120);
    const byStation = new Map<string, WaterQualityRecord[]>();
    for (const r of recent) {
      const arr = byStation.get(r.stationCode) ?? [];
      arr.push(r);
      byStation.set(r.stationCode, arr);
    }

    const timeSet = Array.from(new Set(recent.map((r) => r.collectTime))).sort().slice(-30);
    const series = stations.map((st, idx) => {
      const list = byStation.get(st.stationCode) ?? [];
      const mapByTime = new Map(list.map((r) => [r.collectTime, Number(r[meta.field])]));
      const color = STATION_COLORS[idx % STATION_COLORS.length];
      return {
        name: st.stationName,
        type: 'line' as const,
        smooth: 0.25,
        connectNulls: true,
        symbolSize: 5,
        lineStyle: { width: 2, color },
        itemStyle: { color },
        data: timeSet.map((t) => (mapByTime.has(t) ? mapByTime.get(t)! : null)),
      };
    });

    return {
      backgroundColor: 'transparent',
      legend: {
        top: 0,
        textStyle: { color: '#a8c6e4', fontSize: 11 },
        itemWidth: 14,
        itemHeight: 8,
      },
      grid: { left: 46, right: 20, top: 32, bottom: 38 },
      tooltip: {
        trigger: 'axis',
        backgroundColor: 'rgba(8, 18, 36, 0.96)',
        borderColor: '#38bdf8',
        textStyle: { color: '#f0f7ff', fontSize: 12 },
      },
      xAxis: {
        type: 'category',
        data: timeSet.map((t) => t.slice(11)),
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
      series,
    };
  }, [records, stations, activeStation, mode, indicator]);

  return (
    <section className="hud-panel" aria-label="实时水质指标动态趋势监测">
      <div className="panel-head">
        <h2 className="panel-title">
          <TrendingUp size={15} color="#38bdf8" aria-hidden="true" />
          实时水质指标动态趋势
          {mode === 'single' && activeStation && (
            <span className="panel-meta">· {activeStation.stationName}（红点为超标样本）</span>
          )}
        </h2>
        <div className="panel-controls">
          <div className="seg-group" role="group" aria-label="趋势对比模式">
            <button
              type="button"
              className={`seg-btn ${mode === 'single' ? 'active' : ''}`}
              onClick={() => setMode('single')}
            >
              单站限值
            </button>
            <button
              type="button"
              className={`seg-btn ${mode === 'compare' ? 'active' : ''}`}
              onClick={() => setMode('compare')}
            >
              多站对比
            </button>
          </div>
          <div className="seg-group" role="group" aria-label="指标切换">
            {INDICATOR_ORDER.map((key) => (
              <button
                key={key}
                type="button"
                className={`seg-btn ${indicator === key ? 'active' : ''}`}
                onClick={() => setIndicator(key)}
              >
                {INDICATOR_META[key].shortLabel}
              </button>
            ))}
          </div>
        </div>
      </div>

      {records.length === 0 ? (
        <div className="empty-box" style={{ height: 245 }}>
          <div>
            <div>暂无实时趋势数据</div>
            <div style={{ marginTop: 4, fontSize: 11.5 }}>
              请接入 EMQX 或启动独立模拟后台发数，数据经 A→B→C 汇总后将自动实时绘制
            </div>
          </div>
        </div>
      ) : (
        <EChartBox option={option} height={245} ariaLabel="水质指标趋势折线图" />
      )}
    </section>
  );
}

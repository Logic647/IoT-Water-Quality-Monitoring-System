import { useMemo } from 'react';
import type { EChartsOption } from 'echarts';
import { Compass, ExternalLink } from 'lucide-react';
import { CLASS_META, type StationSummary } from '../types';
import { EChartBox } from './EChartBox';

interface BasinMapChartProps {
  stations: StationSummary[];
  selectedStationCode: string | null;
  onSelectStation: (stationCode: string) => void;
  onOpenStationDetail: (stationCode: string) => void;
}

const DEFAULT_COORDS: Record<string, [number, number]> = {
  'ST-RS-003': [18, 72], // 云山水库（上游蓄水）
  'ST-DW-001': [38, 34], // 锡南水源地（洁净保护区）
  'ST-LK-002': [58, 66], // 太湖生态（中游湖泊）
  'ST-RV-001': [82, 42], // 清河河道（下游干流断面）
};

export function BasinMapChart({
  stations,
  selectedStationCode,
  onSelectStation,
  onOpenStationDetail,
}: BasinMapChartProps) {
  const selectedStation = stations.find((s) => s.stationCode === selectedStationCode) ?? stations[0] ?? null;

  const option = useMemo<EChartsOption>(() => {
    const coordMap = new Map<string, [number, number]>();
    stations.forEach((st, idx) => {
      const preset = DEFAULT_COORDS[st.stationCode];
      if (preset) {
        coordMap.set(st.stationCode, preset);
      } else {
        const angle = (idx / Math.max(1, stations.length)) * Math.PI * 1.4 + 0.3;
        coordMap.set(st.stationCode, [
          Math.round(50 + Math.cos(angle) * 32),
          Math.round(50 + Math.sin(angle) * 26),
        ]);
      }
    });

    // 构建流域水系流向连接（上游水库/水源 → 中游湖泊 → 下游干流断面）
    const flowPairs: Array<[[number, number], [number, number]]> = [];
    const rs = coordMap.get('ST-RS-003');
    const dw = coordMap.get('ST-DW-001');
    const lk = coordMap.get('ST-LK-002');
    const rv = coordMap.get('ST-RV-001');
    if (rs && lk) flowPairs.push([rs, lk]);
    if (rs && dw) flowPairs.push([rs, dw]);
    if (dw && rv) flowPairs.push([dw, rv]);
    if (lk && rv) flowPairs.push([lk, rv]);
    if (flowPairs.length === 0 && stations.length >= 2) {
      for (let i = 0; i < stations.length - 1; i++) {
        const a = coordMap.get(stations[i].stationCode);
        const b = coordMap.get(stations[i + 1].stationCode);
        if (a && b) flowPairs.push([a, b]);
      }
    }

    const scatterData = stations.map((st) => {
      const pos = coordMap.get(st.stationCode) ?? [50, 50];
      const clsMeta = st.latestCategory ? CLASS_META[st.latestCategory] : null;
      const isSelected = st.stationCode === selectedStation?.stationCode;
      let nodeColor = clsMeta ? clsMeta.color : '#64748b';
      if (st.latestExceeded) nodeColor = '#f87171';
      else if (!st.online) nodeColor = '#fbbf24';

      return {
        name: st.stationName,
        stationCode: st.stationCode,
        value: [pos[0], pos[1], st.latestScore ?? 0],
        station: st,
        symbolSize: isSelected ? 22 : 16,
        itemStyle: {
          color: nodeColor,
          borderColor: isSelected ? '#ffffff' : 'rgba(240, 247, 255, 0.7)',
          borderWidth: isSelected ? 2.5 : 1.5,
          shadowBlur: isSelected ? 22 : 12,
          shadowColor: nodeColor,
        },
        label: {
          show: true,
          position: pos[1] > 58 ? ('top' as const) : ('bottom' as const),
          distance: 10,
          formatter: `{name|${st.stationName}}\n{tag|${st.latestCategoryLabel}${
            st.latestScore != null ? ' · ' + st.latestScore.toFixed(1) + '分' : ''
          }}${!st.online ? ' {off|离线}' : st.latestExceeded ? ' {err|超标}' : ''}`,
          backgroundColor: 'rgba(6, 15, 30, 0.88)',
          borderColor: isSelected ? '#22d3ee' : 'rgba(56, 189, 248, 0.35)',
          borderWidth: isSelected ? 1.5 : 1,
          borderRadius: 6,
          padding: [5, 8],
          rich: {
            name: {
              color: '#f0f7ff',
              fontSize: 12,
              fontWeight: 700,
              lineHeight: 16,
            },
            tag: {
              color: clsMeta ? clsMeta.color : '#94a3b8',
              fontSize: 11,
              fontWeight: 600,
              lineHeight: 16,
            },
            off: {
              color: '#fde68a',
              backgroundColor: 'rgba(245,158,11,0.28)',
              borderRadius: 3,
              padding: [1, 4],
              fontSize: 10,
              fontWeight: 700,
            },
            err: {
              color: '#fecaca',
              backgroundColor: 'rgba(239,68,68,0.32)',
              borderRadius: 3,
              padding: [1, 4],
              fontSize: 10,
              fontWeight: 700,
            },
          },
        },
      };
    });

    return {
      backgroundColor: 'transparent',
      grid: { left: 16, right: 16, top: 18, bottom: 18 },
      xAxis: {
        type: 'value',
        min: 0,
        max: 100,
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: { show: false },
        splitLine: { lineStyle: { color: 'rgba(56, 189, 248, 0.08)', type: 'dashed' } },
      },
      yAxis: {
        type: 'value',
        min: 0,
        max: 100,
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: { show: false },
        splitLine: { lineStyle: { color: 'rgba(56, 189, 248, 0.08)', type: 'dashed' } },
      },
      tooltip: {
        trigger: 'item',
        backgroundColor: 'rgba(8, 18, 36, 0.96)',
        borderColor: '#38bdf8',
        borderWidth: 1,
        textStyle: { color: '#f0f7ff', fontSize: 12 },
        formatter: (params: unknown) => {
          const p = params as { data?: { station?: StationSummary } };
          const st = p.data?.station;
          if (!st) return '';
          const rec = st.latestRecord;
          const metricsHtml = rec
            ? `<div style="margin-top:6px;display:grid;grid-template-columns:1fr 1fr;gap:3px 12px;font-variant-numeric:tabular-nums">
                <span>pH：<b>${rec.ph.toFixed(2)}</b></span>
                <span>溶解氧：<b>${rec.dissolvedOxygen.toFixed(2)} mg/L</b></span>
                <span>浊度：<b>${rec.turbidity.toFixed(1)} NTU</b></span>
                <span>氨氮：<b>${rec.ammoniaNitrogen.toFixed(3)} mg/L</b></span>
                <span>水温：<b>${rec.waterTemperature.toFixed(1)} ℃</b></span>
                <span>得分：<b>${rec.score != null ? rec.score.toFixed(1) : '--'}</b></span>
              </div>`
            : `<div style="margin-top:6px;color:#94a3b8">暂无最新监测样本</div>`;
          return `
            <div style="min-width:210px">
              <div style="font-weight:700;font-size:13px;color:#38bdf8">${st.stationName} (${st.stationCode})</div>
              <div style="font-size:11.5px;color:#a8c6e4;margin-top:2px">
                ${st.basin || '主流域'} · ${st.waterBodyTypeLabel} · ${st.online ? '在线' : '离线'}
              </div>
              <div style="margin-top:4px">
                当前判定：<b>${st.latestCategoryLabel}</b>${st.latestExceeded ? ' <span style="color:#f87171">[超标]</span>' : ''}
              </div>
              ${metricsHtml}
              <div style="margin-top:6px;font-size:11px;color:#84a6c8">单击节点切换联动 · 右上角打开站点详情抽屉</div>
            </div>`;
        },
      },
      graphic: [
        {
          type: 'text',
          left: 22,
          top: 12,
          silent: true,
          style: {
            text: '上游水源与水库区',
            fill: 'rgba(132, 166, 200, 0.55)',
            font: '600 11px "Microsoft YaHei", sans-serif',
          },
        },
        {
          type: 'text',
          right: 24,
          bottom: 14,
          silent: true,
          style: {
            text: '下游干流监控断面 →',
            fill: 'rgba(132, 166, 200, 0.55)',
            font: '600 11px "Microsoft YaHei", sans-serif',
          },
        },
      ],
      series: [
        {
          name: '流域河道流向',
          type: 'lines',
          coordinateSystem: 'cartesian2d',
          zlevel: 1,
          effect: {
            show: true,
            period: 4.5,
            trailLength: 0.4,
            color: '#22d3ee',
            symbolSize: 5,
          },
          lineStyle: {
            color: 'rgba(56, 189, 248, 0.35)',
            width: 3,
            curveness: 0.18,
          },
          data: flowPairs.map(([from, to]) => ({ coords: [from, to] })),
          silent: true,
        },
        {
          name: '监测站点态势',
          type: 'effectScatter',
          coordinateSystem: 'cartesian2d',
          zlevel: 2,
          rippleEffect: {
            brushType: 'stroke',
            scale: 3.2,
            period: 3.8,
          },
          data: scatterData,
        },
      ],
    };
  }, [stations, selectedStation]);

  const handleClick = (params: unknown) => {
    const p = params as { data?: { stationCode?: string } };
    if (p.data?.stationCode) {
      onSelectStation(p.data.stationCode);
    }
  };

  return (
    <section className="hud-panel" aria-label="智慧流域监测站点分布态势图">
      <div className="panel-head">
        <h2 className="panel-title">
          <Compass size={15} color="#22d3ee" aria-hidden="true" />
          智慧流域监测站点态势分布图
        </h2>
        <div className="panel-controls">
          <span className="panel-meta">水系流向 · I~劣V类色标 · 脉冲预警</span>
          {selectedStation && (
            <button
              type="button"
              className="btn btn-sm btn-primary"
              onClick={() => onOpenStationDetail(selectedStation.stationCode)}
            >
              <ExternalLink size={12} aria-hidden="true" />
              {selectedStation.stationName} 详情
            </button>
          )}
        </div>
      </div>

      <EChartBox
        option={option}
        height={295}
        onChartClick={handleClick}
        ariaLabel="智慧流域监测站点态势分布图"
      />
    </section>
  );
}

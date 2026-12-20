import { useMemo } from 'react';
import type { EChartsOption } from 'echarts';
import { BarChart3 } from 'lucide-react';
import { INDICATOR_META, INDICATOR_ORDER, type ExceedFactorStat } from '../types';
import { EChartBox } from './EChartBox';

interface ExceedFactorChartProps {
  stats: ExceedFactorStat[];
}

export function ExceedFactorChart({ stats }: ExceedFactorChartProps) {
  const countMap = new Map(stats.map((s) => [s.indicator, s.count]));
  const totalExceed = stats.reduce((sum, s) => sum + s.count, 0);

  const option = useMemo<EChartsOption>(() => {
    const labels = INDICATOR_ORDER.map((k) => INDICATOR_META[k].shortLabel);
    const values = INDICATOR_ORDER.map((k) => countMap.get(k) ?? 0);

    return {
      backgroundColor: 'transparent',
      grid: { left: 38, right: 16, top: 14, bottom: 24 },
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        backgroundColor: 'rgba(8, 18, 36, 0.96)',
        borderColor: '#f87171',
        textStyle: { color: '#f0f7ff', fontSize: 12 },
      },
      xAxis: {
        type: 'category',
        data: labels,
        axisLine: { lineStyle: { color: '#24486f' } },
        axisLabel: { color: '#a8c6e4', fontSize: 11.5 },
      },
      yAxis: {
        type: 'value',
        minInterval: 1,
        axisLabel: { color: '#84a6c8', fontSize: 11 },
        splitLine: { lineStyle: { color: 'rgba(56, 189, 248, 0.1)', type: 'dashed' } },
      },
      series: [
        {
          name: '超标频次',
          type: 'bar',
          barWidth: '46%',
          itemStyle: {
            borderRadius: [5, 5, 0, 0],
            color: {
              type: 'linear',
              x: 0,
              y: 0,
              x2: 0,
              y2: 1,
              colorStops: [
                { offset: 0, color: '#f87171' },
                { offset: 1, color: '#fb923c' },
              ],
            },
          },
          label: {
            show: true,
            position: 'top',
            color: '#fecaca',
            fontSize: 11,
            formatter: (p: unknown) => {
              const v = (p as { value?: number }).value ?? 0;
              return v > 0 ? String(v) : '';
            },
          },
          data: values,
        },
      ],
    };
  }, [stats]);

  return (
    <section className="hud-panel" aria-label="超标因子分布统计">
      <div className="panel-head">
        <h2 className="panel-title">
          <BarChart3 size={15} color="#fb923c" aria-hidden="true" />
          主要超标因子频次
        </h2>
        <span className="panel-meta tabular">累计超标项 {totalExceed}</span>
      </div>
      <EChartBox option={option} height={148} ariaLabel="超标因子频次柱状图" />
    </section>
  );
}

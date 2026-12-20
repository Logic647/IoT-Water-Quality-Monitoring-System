import { useMemo } from 'react';
import type { EChartsOption } from 'echarts';
import { Trophy } from 'lucide-react';
import type { RankingItem } from '../types';
import { EChartBox } from './EChartBox';

interface RankingPanelProps {
  ranking: RankingItem[];
  rankingRule: string;
  onSelectStation: (stationCode: string) => void;
}

export function RankingPanel({ ranking, rankingRule, onSelectStation }: RankingPanelProps) {
  const option = useMemo<EChartsOption>(() => {
    const rev = [...ranking].reverse();
    return {
      backgroundColor: 'transparent',
      grid: { left: 8, right: 48, top: 8, bottom: 8, containLabel: true },
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        backgroundColor: 'rgba(8, 18, 36, 0.96)',
        borderColor: '#38bdf8',
        textStyle: { color: '#f0f7ff', fontSize: 12 },
      },
      xAxis: {
        type: 'value',
        min: 0,
        max: 100,
        axisLabel: { show: false },
        splitLine: { lineStyle: { color: 'rgba(56, 189, 248, 0.1)', type: 'dashed' } },
      },
      yAxis: {
        type: 'category',
        data: rev.map((r) => `#${r.rank}${r.tied ? '(并)' : ''} ${r.stationName}`),
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: { color: '#dbeafe', fontSize: 11.5 },
      },
      series: [
        {
          name: '综合水质分',
          type: 'bar',
          barWidth: 14,
          itemStyle: {
            borderRadius: [0, 6, 6, 0],
            color: (params: unknown) => {
              const idx = (params as { dataIndex: number }).dataIndex;
              const item = rev[idx];
              if (!item) return '#38bdf8';
              if (item.score >= 85) return '#2dd4bf';
              if (item.score >= 70) return '#38bdf8';
              if (item.score >= 55) return '#fbbf24';
              return '#f87171';
            },
          },
          label: {
            show: true,
            position: 'right',
            color: '#f0f7ff',
            fontSize: 11.5,
            fontWeight: 700,
            formatter: (p: unknown) => {
              const v = (p as { value?: number }).value;
              return v != null ? `${Number(v).toFixed(1)}` : '';
            },
          },
          data: rev.map((r) => ({ value: r.score, stationCode: r.stationCode })),
        },
      ],
    };
  }, [ranking]);

  return (
    <section className="hud-panel" aria-label="流域水质综合排名">
      <div className="panel-head">
        <h2 className="panel-title">
          <Trophy size={15} color="#fbbf24" aria-hidden="true" />
          流域水质综合排名榜
        </h2>
        <span className="panel-meta">点击站点联动</span>
      </div>

      {ranking.length === 0 ? (
        <div className="empty-box" style={{ height: 155 }}>
          暂无评分排名数据
        </div>
      ) : (
        <EChartBox
          option={option}
          height={155}
          ariaLabel="水质综合排名横向条形图"
          onChartClick={(params) => {
            const code = (params as { data?: { stationCode?: string } })?.data?.stationCode;
            if (code) onSelectStation(code);
          }}
        />
      )}

      {rankingRule && <p className="rule-footnote">{rankingRule}</p>}
    </section>
  );
}

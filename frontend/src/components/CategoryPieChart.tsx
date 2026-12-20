import { useMemo } from 'react';
import type { EChartsOption } from 'echarts';
import { PieChart } from 'lucide-react';
import { CLASS_META, type CategoryShare } from '../types';
import { EChartBox } from './EChartBox';

interface CategoryPieChartProps {
  shares: CategoryShare[];
  passRate: number;
  totalCount: number;
}

export function CategoryPieChart({ shares, passRate, totalCount }: CategoryPieChartProps) {
  const option = useMemo<EChartsOption>(() => {
    const data = shares
      .filter((s) => s.count > 0)
      .map((s) => ({
        name: CLASS_META[s.category]?.label ?? s.category,
        value: s.count,
        itemStyle: { color: CLASS_META[s.category]?.color ?? '#38bdf8' },
      }));

    return {
      backgroundColor: 'transparent',
      tooltip: {
        trigger: 'item',
        backgroundColor: 'rgba(8, 18, 36, 0.96)',
        borderColor: '#38bdf8',
        textStyle: { color: '#f0f7ff', fontSize: 12 },
        formatter: '{b}：{c} 条 ({d}%)',
      },
      legend: {
        orient: 'vertical',
        right: 4,
        top: 'middle',
        itemWidth: 10,
        itemHeight: 10,
        textStyle: { color: '#a8c6e4', fontSize: 11.5 },
      },
      title: {
        text: totalCount > 0 ? `${(passRate * 100).toFixed(1)}%` : '--',
        subtext: '达标率',
        left: '34%',
        top: '39%',
        textAlign: 'center',
        textStyle: { color: '#f0f7ff', fontSize: 18, fontWeight: 800 },
        subtextStyle: { color: '#84a6c8', fontSize: 11 },
      },
      series: [
        {
          name: '水质类别分布',
          type: 'pie',
          radius: ['52%', '78%'],
          center: ['35%', '50%'],
          avoidLabelOverlap: true,
          itemStyle: {
            borderColor: '#0c1a30',
            borderWidth: 2,
          },
          label: { show: false },
          data,
        },
      ],
    };
  }, [shares, passRate, totalCount]);

  return (
    <section className="hud-panel" aria-label="水质类别占比分布">
      <div className="panel-head">
        <h2 className="panel-title">
          <PieChart size={15} color="#2dd4bf" aria-hidden="true" />
          水质类别占比结构
        </h2>
        <span className="panel-meta tabular">样本 {totalCount} 条</span>
      </div>

      {totalCount === 0 ? (
        <div className="empty-box" style={{ height: 158 }}>
          暂无水质类别统计样本
        </div>
      ) : (
        <EChartBox option={option} height={158} ariaLabel="水质类别占比环形图" />
      )}
    </section>
  );
}

import { useEffect, useState } from 'react';
import { Download, FileBarChart2, FileText } from 'lucide-react';
import { api } from '../../api';
import type { MonthlyReportResponse, StatisticsResponse } from '../../types';
import { DrawerDialog } from '../DrawerDialog';

interface AnalyticsReportDrawerProps {
  open: boolean;
  onClose: () => void;
  onToast: (msg: string, isErr?: boolean) => void;
}

export function AnalyticsReportDrawer({ open, onClose, onToast }: AnalyticsReportDrawerProps) {
  const now = new Date();
  const [startTime, setStartTime] = useState('');
  const [endTime, setEndTime] = useState('');
  const [stats, setStats] = useState<StatisticsResponse | null>(null);
  const [year, setYear] = useState(now.getFullYear());
  const [month, setMonth] = useState(now.getMonth() + 1);
  const [report, setReport] = useState<MonthlyReportResponse | null>(null);
  const [loadingReport, setLoadingReport] = useState(false);

  const loadStats = async () => {
    const res = await api.getStatistics({ startTime, endTime });
    setStats(res);
  };

  useEffect(() => {
    if (!open) return;
    void loadStats();
  }, [open]);

  const handleGenerateReport = async () => {
    setLoadingReport(true);
    try {
      const res = await api.generateMonthlyReport(year, month);
      setReport(res);
      onToast(`已生成 ${res.fileName}`);
    } catch (err) {
      onToast((err as Error).message, true);
    } finally {
      setLoadingReport(false);
    }
  };

  return (
    <DrawerDialog
      open={open}
      title="统计汇总、水质排名与月度分析报告"
      subtitle="成员 C 统计引擎实时聚合 A+B 全量结果，支持 4 类 CSV 与 Markdown 月报导出"
      icon={<FileBarChart2 size={17} color="#60a5fa" aria-hidden="true" />}
      onClose={onClose}
    >
      <div className="filter-bar">
        <label className="field-group">
          统计起始时间
          <input type="datetime-local" className="field-input" value={startTime} onChange={(e) => setStartTime(e.target.value)} />
        </label>
        <label className="field-group">
          统计截止时间
          <input type="datetime-local" className="field-input" value={endTime} onChange={(e) => setEndTime(e.target.value)} />
        </label>
        <button type="button" className="btn btn-primary" onClick={() => void loadStats()}>
          更新统计汇总
        </button>
        <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', marginLeft: 'auto' }}>
          <a className="btn btn-sm" href={api.exportUrl('statistics', { startTime, endTime })} download>
            <Download size={12} aria-hidden="true" /> 统计 CSV
          </a>
          <a className="btn btn-sm" href={api.exportUrl('ranking', { startTime, endTime })} download>
            <Download size={12} aria-hidden="true" /> 排名 CSV
          </a>
          <a className="btn btn-sm" href={api.exportUrl('records', { startTime, endTime })} download>
            <Download size={12} aria-hidden="true" /> 记录 CSV
          </a>
          <a className="btn btn-sm" href={api.exportUrl('alerts')} download>
            <Download size={12} aria-hidden="true" /> 告警 CSV
          </a>
        </div>
      </div>

      <div className="section-card">
        <h2>各站点五项指标均值 / 最大值与达标汇总</h2>
        <div className="table-wrapper" tabIndex={0} role="region" aria-label="站点五项指标统计表">
          <table className="data-table">
            <thead>
              <tr>
                <th>监测站</th>
                <th>样本数</th>
                <th>达标率</th>
                <th>超标率</th>
                <th>pH 均/最</th>
                <th>DO 均/最</th>
                <th>浊度 均/最</th>
                <th>氨氮 均/最</th>
                <th>水温 均/最</th>
              </tr>
            </thead>
            <tbody className="tabular">
              {(stats?.stationStatistics ?? []).length === 0 ? (
                <tr>
                  <td colSpan={9} style={{ textAlign: 'center', padding: 18, color: 'var(--text-muted)' }}>
                    当前时段暂无统计汇总数据
                  </td>
                </tr>
              ) : (
                stats!.stationStatistics.map((st) => {
                  const s = st.indicatorStatistics ?? {};
                  return (
                    <tr key={st.stationCode}>
                      <td>{st.stationName}</td>
                      <td>{st.totalCount}</td>
                      <td>{((1 - st.exceedRate) * 100).toFixed(1)}%</td>
                      <td>{(st.exceedRate * 100).toFixed(1)}%</td>
                      <td>{fmtPair(s.PH?.average, s.PH?.max, 2)}</td>
                      <td>{fmtPair(s.DISSOLVED_OXYGEN?.average, s.DISSOLVED_OXYGEN?.max, 2)}</td>
                      <td>{fmtPair(s.TURBIDITY?.average, s.TURBIDITY?.max, 1)}</td>
                      <td>{fmtPair(s.AMMONIA_NITROGEN?.average, s.AMMONIA_NITROGEN?.max, 3)}</td>
                      <td>{fmtPair(s.WATER_TEMPERATURE?.average, s.WATER_TEMPERATURE?.max, 1)}</td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </div>

      <div className="section-card">
        <div className="panel-head">
          <h2>综合水质排名明细</h2>
          <span className="panel-meta">{stats?.rankingRule}</span>
        </div>
        <div className="table-wrapper" tabIndex={0} role="region" aria-label="综合水质排名表">
          <table className="data-table">
            <thead>
              <tr>
                <th>名次</th>
                <th>是否并列</th>
                <th>站点编号</th>
                <th>监测站名称</th>
                <th>综合得分</th>
              </tr>
            </thead>
            <tbody className="tabular">
              {(stats?.ranking ?? []).map((r) => (
                <tr key={r.stationCode}>
                  <td>#{r.rank}</td>
                  <td>{r.tied ? <span className="badge badge-general">并列</span> : '—'}</td>
                  <td className="mono">{r.stationCode}</td>
                  <td>{r.stationName}</td>
                  <td>{r.score.toFixed(2)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div className="section-card">
        <div className="panel-head">
          <h2>
            <FileText size={15} color="#22d3ee" aria-hidden="true" style={{ verticalAlign: -2, marginRight: 5 }} />
            月度水质分析报告生成与预览
          </h2>
          <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
            <input
              type="number"
              className="field-input"
              style={{ width: 92 }}
              min={2020}
              max={2035}
              value={year}
              onChange={(e) => setYear(Number(e.target.value))}
              aria-label="报告年份"
            />
            <select
              className="field-select"
              value={month}
              onChange={(e) => setMonth(Number(e.target.value))}
              aria-label="报告月份"
            >
              {Array.from({ length: 12 }, (_, i) => i + 1).map((m) => (
                <option key={m} value={m}>
                  {m} 月
                </option>
              ))}
            </select>
            <button type="button" className="btn btn-primary" disabled={loadingReport} onClick={handleGenerateReport}>
              {loadingReport ? '生成中...' : '生成并预览月报'}
            </button>
            <a className="btn" href={api.reportDownloadUrl(year, month)} download>
              <Download size={13} aria-hidden="true" />
              下载 .md
            </a>
          </div>
        </div>
        {report ? (
          <pre className="report-preview">{report.markdown}</pre>
        ) : (
          <div className="empty-box">选择年月后点击「生成并预览月报」查看格式化 Markdown 月度分析报告</div>
        )}
      </div>
    </DrawerDialog>
  );
}

function fmtPair(avg?: number, max?: number, digits = 2): string {
  if (avg == null && max == null) return '--';
  const a = avg == null ? '--' : avg.toFixed(digits);
  const m = max == null ? '--' : max.toFixed(digits);
  return `${a} / ${m}`;
}

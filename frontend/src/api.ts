import type {
  AlertRecord,
  JudgeMethod,
  MonthlyReportResponse,
  OverviewData,
  ParseIssue,
  StandardSummary,
  StationDetailResponse,
  StationSummary,
  StatisticsResponse,
  WaterQualityRecord,
} from './types';

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, {
    headers: { 'Content-Type': 'application/json', ...(init?.headers ?? {}) },
    ...init,
  });
  const text = await res.text();
  const data = text ? JSON.parse(text) : {};
  if (!res.ok) {
    throw new Error(data.error || `请求失败 (HTTP ${res.status})`);
  }
  return data as T;
}

function buildQuery(params: Record<string, string | number | boolean | undefined | null>): string {
  const sp = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) {
    if (v !== undefined && v !== null && String(v).trim() !== '') {
      sp.set(k, String(v));
    }
  }
  const qs = sp.toString();
  return qs ? `?${qs}` : '';
}

export const api = {
  getOverview: () => request<OverviewData>('/api/overview'),
  getStations: () => request<StationSummary[]>('/api/stations'),
  getStationDetail: (stationCode: string) =>
    request<StationDetailResponse>(`/api/stations/${encodeURIComponent(stationCode)}/detail`),
  getRecords: (params: {
    stationCode?: string;
    startTime?: string;
    endTime?: string;
    exceeded?: string;
    category?: string;
    source?: string;
    limit?: number;
    offset?: number;
  } = {}) => request<{ total: number; records: WaterQualityRecord[] }>(`/api/records${buildQuery(params)}`),
  getStatistics: (params: { startTime?: string; endTime?: string; stationCode?: string } = {}) =>
    request<StatisticsResponse>(`/api/statistics${buildQuery(params)}`),
  getAlerts: (params: { stationCode?: string; status?: string; level?: string } = {}) =>
    request<AlertRecord[]>(`/api/alerts${buildQuery(params)}`),
  confirmAlert: (alertId: string, operator: string) =>
    request<AlertRecord>(`/api/alerts/${encodeURIComponent(alertId)}/confirm`, {
      method: 'POST',
      body: JSON.stringify({ operator }),
    }),
  disposeAlert: (
    alertId: string,
    payload: { disposalPerson: string; measures: string; conclusion: string }
  ) =>
    request<AlertRecord>(`/api/alerts/${encodeURIComponent(alertId)}/dispose`, {
      method: 'POST',
      body: JSON.stringify(payload),
    }),
  setJudgeMethod: (method: JudgeMethod) =>
    request<{ method: JudgeMethod; label: string }>('/api/judge/method', {
      method: 'POST',
      body: JSON.stringify({ method }),
    }),
  getStandards: () => request<StandardSummary[]>('/api/standards'),
  getParseIssues: () => request<ParseIssue[]>('/api/parse-issues'),
  submitManual: (payload: {
    stationCode: string;
    deviceCode?: string;
    collectTime?: string;
    ph: number;
    dissolvedOxygen: number;
    turbidity: number;
    ammoniaNitrogen: number;
    waterTemperature: number;
  }) =>
    fetch('/api/manual', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    }).then(async (res) => {
      const data = await res.json();
      return { ok: res.ok, status: res.status, data };
    }),
  generateMonthlyReport: (year: number, month: number) =>
    request<MonthlyReportResponse>('/api/reports/monthly', {
      method: 'POST',
      body: JSON.stringify({ year, month }),
    }),
  exportUrl: (
    kind: 'records' | 'statistics' | 'alerts' | 'ranking',
    params: Record<string, string | number | undefined> = {}
  ) => `/api/export/${kind}.csv${buildQuery(params)}`,
  reportDownloadUrl: (year: number, month: number) =>
    `/api/reports/monthly/download${buildQuery({ year, month })}`,
};

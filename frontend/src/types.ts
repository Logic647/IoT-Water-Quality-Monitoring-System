export type WaterQualityClass = 'I' | 'II' | 'III' | 'IV' | 'V' | 'INFERIOR_V';

export type IndicatorKey =
  | 'PH'
  | 'DISSOLVED_OXYGEN'
  | 'TURBIDITY'
  | 'AMMONIA_NITROGEN'
  | 'WATER_TEMPERATURE';

export type JudgeMethod = 'SINGLE_FACTOR' | 'WEIGHTED_SCORE';
export type AlertLevel = 'GENERAL' | 'SEVERE';
export type AlertStatus = 'PENDING_CONFIRM' | 'CONFIRMED' | 'DISPOSED';

export interface ExceedItem {
  indicator: IndicatorKey;
  actualValue: number;
  limitValue: number;
  exceedMultiple: number;
  limitClass: WaterQualityClass;
}

export interface WaterQualityRecord {
  msgId?: string;
  stationCode: string;
  stationName: string;
  deviceCode?: string;
  collectTime: string;
  source?: string;
  sourceLabel?: string;
  ph: number;
  dissolvedOxygen: number;
  turbidity: number;
  ammoniaNitrogen: number;
  waterTemperature: number;
  category: WaterQualityClass | null;
  categoryLabel: string;
  exceeded: boolean;
  score: number | null;
  exceedItems: ExceedItem[];
}

export interface IndicatorLimit {
  min?: number | null;
  max?: number | null;
  label?: string;
  unit?: string;
}

export interface StationSummary {
  stationCode: string;
  stationName: string;
  location: string;
  basin: string;
  responsiblePerson: string;
  waterBodyType: string | null;
  waterBodyTypeLabel: string;
  online: boolean;
  lastReportTime: string | null;
  reportIntervalSeconds: number;
  consecutiveExceeds: number;
  latestCategory: WaterQualityClass | null;
  latestCategoryLabel: string;
  latestScore: number | null;
  latestExceeded: boolean | null;
  latestRecord: WaterQualityRecord | null;
  evaluationLimits: Partial<Record<IndicatorKey, IndicatorLimit>>;
}

export interface OverviewData {
  stationTotal: number;
  onlineCount: number;
  offlineCount: number;
  recordTotal: number;
  exceedTotal: number;
  passRate: number;
  exceedRate: number;
  averageScore: number;
  bestStationCode: string | null;
  bestStationName: string | null;
  bestStationScore: number | null;
  alertTotal: number;
  activeAlertCount: number;
  pendingAlertCount: number;
  confirmedAlertCount: number;
  severeActiveAlertCount: number;
  parseIssueCount: number;
  mqttConnected: boolean;
  mqttStatus: string;
  judgeMethod: JudgeMethod;
  judgeMethodLabel: string;
  rankingRule: string;
  lastRecordTime: string | null;
}

export interface IndicatorStatistic {
  indicator: IndicatorKey;
  average: number;
  max: number;
  min: number;
  sampleCount: number;
}

export interface StationStatistics {
  stationCode: string;
  stationName: string;
  totalCount: number;
  exceedCount: number;
  exceedRate: number;
  indicatorStatistics: Partial<Record<IndicatorKey, IndicatorStatistic>>;
}

export interface CategoryShare {
  category: WaterQualityClass;
  count: number;
  ratio: number;
}

export interface ExceedFactorStat {
  indicator: IndicatorKey;
  count: number;
  ratio: number;
}

export interface RankingItem {
  rank: number;
  stationCode: string;
  stationName: string;
  score: number;
  tied: boolean;
}

export interface StatisticsResponse {
  stationStatistics: StationStatistics[];
  categoryShares: CategoryShare[];
  exceedFactorStatistics: ExceedFactorStat[];
  ranking: RankingItem[];
  rankingRule: string;
  overallRecordCount: number;
  overallExceedCount: number;
  overallPassRate: number;
}

export interface DisposalRecord {
  disposalId: string;
  alertId: string;
  disposalPerson: string;
  measures: string;
  conclusion: string;
  disposalTime: string;
}

export interface AlertRecord {
  alertId: string;
  stationCode: string;
  stationName: string;
  triggerTime: string;
  level: AlertLevel;
  status: AlertStatus;
  consecutiveCount: number;
  parentAlertId: string | null;
  rootAlertId: string | null;
  exceedItems: ExceedItem[];
  triggerRecord: {
    ph: number;
    dissolvedOxygen: number;
    turbidity: number;
    ammoniaNitrogen: number;
    waterTemperature: number;
    collectTime: string;
    category?: WaterQualityClass;
    score?: number;
  } | null;
  confirmedBy: string | null;
  confirmTime: string | null;
  disposal: DisposalRecord | null;
  active?: boolean;
}

export interface StationDetailResponse {
  station: StationSummary;
  statistics: StationStatistics | null;
  trend: WaterQualityRecord[];
  recentRecords: WaterQualityRecord[];
  alerts: AlertRecord[];
  evaluationLimits: Partial<Record<IndicatorKey, IndicatorLimit>>;
}

export interface ParseIssue {
  code: string;
  level: string;
  message: string;
  topic?: string;
  rawPayload?: string;
  occurredAt?: string;
}

export interface StandardSummary {
  waterBodyType: string;
  waterBodyTypeLabel: string;
  evaluationClass: WaterQualityClass;
  evaluationClassLabel: string;
  weights: Partial<Record<IndicatorKey, number>>;
  evaluationLimits: Partial<Record<IndicatorKey, IndicatorLimit>>;
}

export interface MonthlyReportResponse {
  fileName: string;
  path: string;
  markdown: string;
}

export const INDICATOR_META: Record<
  IndicatorKey,
  { label: string; shortLabel: string; unit: string; field: keyof WaterQualityRecord; color: string; decimals: number }
> = {
  PH: { label: 'pH 值', shortLabel: 'pH', unit: '', field: 'ph', color: '#38bdf8', decimals: 2 },
  DISSOLVED_OXYGEN: { label: '溶解氧', shortLabel: 'DO', unit: 'mg/L', field: 'dissolvedOxygen', color: '#2dd4bf', decimals: 2 },
  TURBIDITY: { label: '浊度', shortLabel: '浊度', unit: 'NTU', field: 'turbidity', color: '#a78bfa', decimals: 1 },
  AMMONIA_NITROGEN: { label: '氨氮', shortLabel: '氨氮', unit: 'mg/L', field: 'ammoniaNitrogen', color: '#fbbf24', decimals: 3 },
  WATER_TEMPERATURE: { label: '水温', shortLabel: '水温', unit: '℃', field: 'waterTemperature', color: '#f472b6', decimals: 1 },
};

export const CLASS_META: Record<
  WaterQualityClass,
  { label: string; color: string; bg: string; border: string }
> = {
  I: { label: 'Ⅰ类', color: '#2dd4bf', bg: 'rgba(45,212,191,0.16)', border: 'rgba(45,212,191,0.55)' },
  II: { label: 'Ⅱ类', color: '#38bdf8', bg: 'rgba(56,189,248,0.16)', border: 'rgba(56,189,248,0.55)' },
  III: { label: 'Ⅲ类', color: '#60a5fa', bg: 'rgba(96,165,250,0.16)', border: 'rgba(96,165,250,0.55)' },
  IV: { label: 'Ⅳ类', color: '#fbbf24', bg: 'rgba(251,191,36,0.18)', border: 'rgba(251,191,36,0.55)' },
  V: { label: 'Ⅴ类', color: '#fb923c', bg: 'rgba(251,146,60,0.2)', border: 'rgba(251,146,60,0.6)' },
  INFERIOR_V: { label: '劣Ⅴ类', color: '#f87171', bg: 'rgba(248,113,113,0.22)', border: 'rgba(248,113,113,0.65)' },
};

export const INDICATOR_ORDER: IndicatorKey[] = [
  'PH',
  'DISSOLVED_OXYGEN',
  'TURBIDITY',
  'AMMONIA_NITROGEN',
  'WATER_TEMPERATURE',
];

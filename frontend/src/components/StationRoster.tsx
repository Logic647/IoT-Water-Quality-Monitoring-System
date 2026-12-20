import { ArrowUpRight, Radio, WifiOff } from 'lucide-react';
import { CLASS_META, type StationSummary } from '../types';

interface StationRosterProps {
  stations: StationSummary[];
  selectedStationCode: string | null;
  onSelectStation: (stationCode: string) => void;
  onOpenStationDetail: (stationCode: string) => void;
}

export function StationRoster({
  stations,
  selectedStationCode,
  onSelectStation,
  onOpenStationDetail,
}: StationRosterProps) {
  const offlineCount = stations.filter((s) => !s.online).length;

  return (
    <section className="hud-panel" aria-label="监测站点实时运行态势">
      <div className="panel-head">
        <h2 className="panel-title">
          <Radio size={15} color="#22d3ee" aria-hidden="true" />
          监测站点运行态势
        </h2>
        <span className="panel-meta">
          {offlineCount > 0 ? `离线 ${offlineCount}（已置顶）` : `全部在线 (${stations.length})`}
        </span>
      </div>

      <div className="station-list scroller">
        {stations.map((st) => {
          const isSelected = st.stationCode === selectedStationCode;
          const cls = st.latestCategory ? CLASS_META[st.latestCategory] : null;
          const rec = st.latestRecord;

          return (
            <div
              key={st.stationCode}
              role="button"
              tabIndex={0}
              className={`station-card ${isSelected ? 'selected' : ''} ${!st.online ? 'offline' : ''}`}
              onClick={() => onSelectStation(st.stationCode)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') {
                  e.preventDefault();
                  onSelectStation(st.stationCode);
                }
              }}
            >
              <div className="station-card-top">
                <div className="station-name">
                  <span>{st.stationName}</span>
                  {st.consecutiveExceeds >= 2 && (
                    <span className="badge badge-severe tabular">连超 {st.consecutiveExceeds}</span>
                  )}
                </div>
                <span className={`badge ${st.online ? 'badge-online' : 'badge-offline'}`}>
                  {st.online ? <Radio size={10} aria-hidden="true" /> : <WifiOff size={10} aria-hidden="true" />}
                  {st.online ? '在线' : '离线'}
                </span>
              </div>

              <div className="station-meta-row">
                <span>
                  <span className="mono">{st.stationCode}</span> · {st.waterBodyTypeLabel}
                </span>
                <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                  <span
                    className="badge"
                    style={
                      cls
                        ? { color: cls.color, background: cls.bg, borderColor: cls.border }
                        : { color: '#94a3b8', background: 'rgba(148,163,184,0.12)', borderColor: 'rgba(148,163,184,0.35)' }
                    }
                  >
                    {st.latestCategoryLabel}
                  </span>
                  <button
                    type="button"
                    className="btn btn-sm"
                    onClick={(e) => {
                      e.stopPropagation();
                      onOpenStationDetail(st.stationCode);
                    }}
                    aria-label={`查看 ${st.stationName} 详情`}
                  >
                    详情
                    <ArrowUpRight size={11} aria-hidden="true" />
                  </button>
                </div>
              </div>

              {rec && (
                <div className="station-metrics-mini tabular">
                  <div className="mini-kv">
                    <span className="mini-k">pH</span>
                    <span className="mini-v">{rec.ph.toFixed(2)}</span>
                  </div>
                  <div className="mini-kv">
                    <span className="mini-k">溶解氧</span>
                    <span className="mini-v">{rec.dissolvedOxygen.toFixed(2)}</span>
                  </div>
                  <div className="mini-kv">
                    <span className="mini-k">氨氮</span>
                    <span className="mini-v">{rec.ammoniaNitrogen.toFixed(3)}</span>
                  </div>
                  <div className="mini-kv">
                    <span className="mini-k">综合分</span>
                    <span className="mini-v" style={{ color: st.latestExceeded ? '#f87171' : '#2dd4bf' }}>
                      {st.latestScore != null ? st.latestScore.toFixed(1) : '--'}
                    </span>
                  </div>
                </div>
              )}
            </div>
          );
        })}
      </div>
    </section>
  );
}

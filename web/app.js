import {
  CLASS_LABELS,
  INDICATOR_META,
  renderCategoryPie,
  renderExceedBarChart,
  renderStationMap,
  renderTrendChart
} from './charts.js';

const state = {
  selectedStation: '',
  stations: [],
  limitsByStation: {},
  records: [],
  statistics: null,
  alerts: [],
  issues: [],
  simulator: null,
  activeTab: 'panel-trend'
};

const $ = id => document.getElementById(id);

// ---------- 轻提示 ----------
let toastTimer = null;
function showToast(msg) {
  const el = $('toast');
  el.textContent = msg;
  el.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { el.hidden = true; }, 3200);
}

// ---------- API 请求 ----------
async function api(url, options = {}) {
  const res = await fetch(url, {
    headers: { 'Content-Type': 'application/json', ...(options.headers || {}) },
    ...options
  });
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = { raw: text }; }
  if (!res.ok) {
    const err = new Error(data?.error || `HTTP ${res.status}`);
    err.status = res.status;
    err.data = data;
    throw err;
  }
  return data;
}

function currentQueryParams() {
  const params = new URLSearchParams();
  const st = $('q-station').value.trim();
  const from = $('q-from').value.trim();
  const to = $('q-to').value.trim();
  const cat = $('q-category').value;
  const exc = $('q-exceeded').value;
  if (st) params.set('stationCode', st);
  if (from) params.set('from', from);
  if (to) params.set('to', to);
  if (cat) params.set('category', cat);
  if (exc) params.set('exceeded', exc);
  return params;
}

function statsQueryParams() {
  const params = new URLSearchParams();
  const st = $('q-station').value.trim();
  const from = $('q-from').value.trim();
  const to = $('q-to').value.trim();
  if (st) params.set('stationCode', st);
  if (from) params.set('from', from);
  if (to) params.set('to', to);
  return params;
}

// ---------- 刷新调度（防抖，避免 SSE 洪峰重绘） ----------
let refreshTimer = null;
function scheduleRefresh() {
  clearTimeout(refreshTimer);
  refreshTimer = setTimeout(refreshAll, 160);
}

async function refreshAll() {
  try {
    await Promise.all([
      loadOverview(),
      loadStations(),
      loadRecords(),
      loadStatistics(),
      loadAlerts(),
      loadIssues(),
      loadSimulator()
    ]);
  } catch (e) {
    console.error('刷新失败:', e);
  }
}

async function loadOverview() {
  const ov = await api('/api/overview');
  $('kpi-stations').textContent = `${ov.onlineCount} / ${ov.offlineCount}`;
  $('kpi-records').textContent = String(ov.recordTotal);
  $('kpi-exceed-rate').textContent = `超标 ${ov.exceedTotal} 条 · 超标率 ${(ov.exceedRate * 100).toFixed(2)}%`;
  $('kpi-alerts').textContent = `${ov.pendingAlertCount + ov.confirmedAlertCount}（严重 ${ov.severeActiveAlertCount}）`;
  $('kpi-alerts-meta').textContent = `待确认 ${ov.pendingAlertCount} · 已确认 ${ov.confirmedAlertCount} · 总计 ${ov.alertTotal}`;
  $('kpi-method').textContent = ov.judgeMethodLabel;
  $('kpi-issues').textContent = String(ov.parseIssueCount);

  $('btn-method-single').classList.toggle('active', ov.judgeMethod === 'SINGLE_FACTOR');
  $('btn-method-weighted').classList.toggle('active', ov.judgeMethod === 'WEIGHTED_SCORE');

  const mqttBadge = $('mqtt-badge');
  mqttBadge.textContent = ov.mqttStatus;
  mqttBadge.className = 'pill ' + (ov.mqttConnected ? 'pill-ok' : (ov.localLoopback ? 'pill-warn' : 'pill-danger'));

  const simPill = $('sim-status-pill');
  simPill.textContent = ov.simulatorRunning ? '运行中' : '已停止';
  simPill.className = 'pill ' + (ov.simulatorRunning ? 'pill-ok' : 'pill-muted');
}

async function loadStations() {
  const list = await api('/api/stations');
  state.stations = list;
  state.limitsByStation = {};
  for (const s of list) {
    state.limitsByStation[s.stationCode] = s.evaluationLimits || {};
  }
  renderStationList();
  populateStationSelects();
  if (state.activeTab === 'panel-charts') {
    renderStationMap($('station-map'), state.stations, state.selectedStation, selectStation);
  }
}

function renderStationList() {
  const box = $('station-list');
  box.innerHTML = '';
  for (const s of state.stations) {
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'station-item'
      + (!s.online ? ' offline' : '')
      + (state.selectedStation === s.stationCode ? ' selected' : '');
    const clsKey = s.latestCategory || 'NONE';
    btn.innerHTML = `
      <div class="station-top">
        <span class="station-name">${escapeHtml(s.stationName || s.stationCode)}</span>
        <span class="pill ${s.online ? 'pill-ok' : 'pill-danger'}">${s.online ? '● 在线' : '○ 离线'}</span>
      </div>
      <div class="station-meta">
        <span>${escapeHtml(s.stationCode)} · ${escapeHtml(s.waterBodyTypeLabel)}</span>
        <span class="cls-badge cls-${clsKey}">${escapeHtml(s.latestCategoryLabel)}</span>
      </div>
      <div class="station-meta">
        <span>最后上报：${escapeHtml(s.lastReportTime || '暂无')}</span>
        ${s.consecutiveExceeds > 0 ? `<span style="color:#b91c1c;font-weight:700">连超 ${s.consecutiveExceeds}</span>` : ''}
      </div>`;
    btn.addEventListener('click', () => selectStation(s.stationCode));
    box.appendChild(btn);
  }
}

function populateStationSelects() {
  const simSel = $('sim-station-select');
  const prevSim = simSel.value;
  simSel.innerHTML = `<option value="ALL">全部站点</option>`
    + state.stations.map(s => `<option value="${escapeHtml(s.stationCode)}">${escapeHtml(s.stationCode)} ${escapeHtml(s.stationName)}</option>`).join('');
  if (prevSim) simSel.value = prevSim;

  const manualSel = $('m-station');
  const prevMan = manualSel.value;
  manualSel.innerHTML = state.stations.map(
    s => `<option value="${escapeHtml(s.stationCode)}">${escapeHtml(s.stationCode)} · ${escapeHtml(s.stationName)}</option>`
  ).join('');
  if (prevMan) manualSel.value = prevMan;
}

function selectStation(code) {
  state.selectedStation = code || '';
  $('q-station').value = state.selectedStation;
  renderStationList();
  loadRecords();
  loadStatistics();
}

async function loadRecords() {
  const params = currentQueryParams();
  params.set('limit', '200');
  const data = await api('/api/records?' + params.toString());
  state.records = data.records || [];
  $('record-status').textContent = data.total === 0
    ? '未找到匹配记录'
    : `共 ${data.total} 条（显示最新 ${state.records.length} 条，点击行看详情）`;

  const tbody = $('records-tbody');
  tbody.innerHTML = '';
  if (!state.records.length) {
    tbody.innerHTML = '<tr><td colspan="12" style="text-align:center;color:#64748b;padding:24px">无符合筛选条件的监测记录</td></tr>';
  } else {
    for (const r of state.records) {
      const tr = document.createElement('tr');
      tr.className = 'clickable' + (r.exceeded ? ' row-exceeded' : '');
      const clsKey = r.category || 'NONE';
      tr.innerHTML = `
        <td>${escapeHtml(r.stationCode)}</td>
        <td>${escapeHtml(r.stationName)}</td>
        <td>${escapeHtml(r.collectTime)}</td>
        <td class="num">${fmt(r.ph, 2)}</td>
        <td class="num">${fmt(r.dissolvedOxygen, 2)}</td>
        <td class="num">${fmt(r.turbidity, 1)}</td>
        <td class="num">${fmt(r.ammoniaNitrogen, 3)}</td>
        <td class="num">${fmt(r.waterTemperature, 1)}</td>
        <td><span class="cls-badge cls-${clsKey}">${escapeHtml(r.categoryLabel)}</span></td>
        <td>${r.exceeded == null ? '未判定' : (r.exceeded ? '<span class="pill pill-danger">超标</span>' : '<span class="pill pill-ok">达标</span>')}</td>
        <td>${escapeHtml(r.sourceLabel)}</td>
        <td class="num">${r.score == null ? '—' : fmt(r.score, 2)}</td>`;
      tr.addEventListener('click', () => openRecordDetail(r));
      tbody.appendChild(tr);
    }
  }
  redrawVisibleCharts();
}

async function loadStatistics() {
  const data = await api('/api/statistics?' + statsQueryParams().toString());
  state.statistics = data;
  $('ranking-rule-note').textContent = data.rankingRule || '';

  const stBody = $('stats-tbody');
  stBody.innerHTML = '';
  for (const s of data.stationStatistics || []) {
    const ind = key => {
      const item = s.indicatorStatistics?.[key];
      const sc = INDICATOR_META[key]?.scale ?? 2;
      return item ? `${fmt(item.average, sc)} / ${fmt(item.max, sc)}` : '—';
    };
    const tr = document.createElement('tr');
    tr.innerHTML = `
      <td>${escapeHtml(s.stationName || s.stationCode)}</td>
      <td class="num">${s.totalCount}</td>
      <td class="num">${s.exceedCount}</td>
      <td class="num">${(s.exceedRate * 100).toFixed(1)}%</td>
      <td class="num">${ind('PH')}</td>
      <td class="num">${ind('DISSOLVED_OXYGEN')}</td>
      <td class="num">${ind('TURBIDITY')}</td>
      <td class="num">${ind('AMMONIA_NITROGEN')}</td>
      <td class="num">${ind('WATER_TEMPERATURE')}</td>`;
    stBody.appendChild(tr);
  }

  const rkBody = $('ranking-tbody');
  rkBody.innerHTML = '';
  for (const r of data.ranking || []) {
    const clsKey = r.category || 'NONE';
    const tr = document.createElement('tr');
    tr.innerHTML = `
      <td class="num"><strong>#${r.rank}</strong></td>
      <td>${escapeHtml(r.stationCode)}</td>
      <td>${escapeHtml(r.stationName)}</td>
      <td class="num">${r.score == null ? '无有效评分' : fmt(r.score, 2)}</td>
      <td><span class="cls-badge cls-${clsKey}">${CLASS_LABELS[clsKey] || ''}</span></td>
      <td class="num">${r.sampleCount}</td>
      <td>${r.tied ? '<span class="pill pill-warn">并列</span>' : '否'}</td>`;
    rkBody.appendChild(tr);
  }
  redrawVisibleCharts();
}

async function loadAlerts() {
  const params = new URLSearchParams();
  const status = $('alert-filter-status').value;
  const level = $('alert-filter-level').value;
  if (status) params.set('status', status);
  if (level) params.set('level', level);

  const list = await api('/api/alerts?' + params.toString());
  state.alerts = list;
  const tbody = $('alerts-tbody');
  tbody.innerHTML = '';

  if (!list.length) {
    tbody.innerHTML = '<tr><td colspan="7" style="text-align:center;color:#64748b;padding:20px">当前无匹配告警</td></tr>';
    return;
  }

  for (const a of list) {
    const tr = document.createElement('tr');
    const levelPill = a.level === 'SEVERE'
      ? '<span class="pill pill-danger">严重</span>'
      : '<span class="pill pill-warn">一般</span>';
    const statusText = { PENDING_CONFIRM: '待确认', CONFIRMED: '已确认', DISPOSED: '已处置' }[a.status] || a.status;
    let actionHtml = `<button type="button" class="btn btn-secondary btn-xs" data-act="detail">详情</button>`;
    if (a.status === 'PENDING_CONFIRM') {
      actionHtml = `<button type="button" class="btn btn-primary btn-xs" data-act="confirm">确认</button> ` + actionHtml;
    } else if (a.status === 'CONFIRMED') {
      actionHtml = `<button type="button" class="btn btn-accent btn-xs" data-act="dispose">处置</button> ` + actionHtml;
    }
    tr.innerHTML = `
      <td title="${escapeHtml(a.alertId)}">${escapeHtml(String(a.alertId).slice(-12))}</td>
      <td>${escapeHtml(a.stationName || a.stationCode)}</td>
      <td>${escapeHtml(a.triggerTime)}</td>
      <td>${levelPill}</td>
      <td>${escapeHtml(statusText)}</td>
      <td class="num">${a.consecutiveCount}</td>
      <td>${actionHtml}</td>`;

    tr.querySelector('[data-act="detail"]')?.addEventListener('click', () => openAlertDetail(a));
    tr.querySelector('[data-act="confirm"]')?.addEventListener('click', () => openConfirmAlert(a));
    tr.querySelector('[data-act="dispose"]')?.addEventListener('click', () => openDisposeAlert(a));
    tbody.appendChild(tr);
  }
}

async function loadIssues() {
  const list = await api('/api/parse-issues');
  state.issues = list;
  const tbody = $('issues-tbody');
  tbody.innerHTML = '';
  if (!list.length) {
    tbody.innerHTML = '<tr><td colspan="5" style="text-align:center;color:#64748b;padding:20px">暂无解析异常或去重日志（可通过模拟器的“超量程非法报文”或手动录入 pH=16.2 验证 E04）</td></tr>';
    return;
  }
  for (const issue of list) {
    const pillCls = issue.level === 'ERROR' ? 'pill-danger' : (issue.level === 'WARN' ? 'pill-warn' : 'pill-muted');
    const tr = document.createElement('tr');
    tr.innerHTML = `
      <td>${escapeHtml(issue.occurredAt || '')}</td>
      <td><strong>${escapeHtml(issue.code)}</strong></td>
      <td><span class="pill ${pillCls}">${escapeHtml(issue.level)}</span></td>
      <td>${escapeHtml(issue.topic || '')}</td>
      <td title="${escapeHtml(issue.rawPayload || '')}">${escapeHtml(issue.message)}</td>`;
    tbody.appendChild(tr);
  }
}

async function loadSimulator() {
  const data = await api('/api/simulator');
  state.simulator = data;
  const scSel = $('sim-scenario-select');
  if (!scSel.options.length && Array.isArray(data.scenarios)) {
    scSel.innerHTML = data.scenarios
      .map(s => `<option value="${escapeHtml(s.code)}">${escapeHtml(s.label)}</option>`)
      .join('');
  }
}

function redrawVisibleCharts() {
  if (state.activeTab === 'panel-trend') {
    renderTrendChart(
      $('canvas-trend'),
      $('trend-legend'),
      state.records,
      $('trend-indicator').value,
      state.limitsByStation
    );
  } else if (state.activeTab === 'panel-charts' && state.statistics) {
    renderCategoryPie($('canvas-pie'), state.statistics.categoryShares);
    renderExceedBarChart($('canvas-bar'), state.statistics.exceedFactorStatistics);
    renderStationMap($('station-map'), state.stations, state.selectedStation, selectStation);
  }
}

// ---------- 详情与模态对话框 ----------
function openRecordDetail(r) {
  const exceedRows = (r.exceedItems || []).map(it => {
    const meta = INDICATOR_META[it.indicator] || { label: it.indicator, unit: '' };
    return `<tr>
      <td>${escapeHtml(meta.label)}</td>
      <td class="num">${fmt(it.actualValue, 3)} ${escapeHtml(meta.unit)}</td>
      <td class="num">${fmt(it.limitValue, 3)}</td>
      <td class="num">${fmt(it.exceedMultiple, 2)} 倍</td>
      <td>${CLASS_LABELS[it.limitClass] || it.limitClass || ''}</td>
    </tr>`;
  }).join('');

  $('record-detail-body').innerHTML = `
    <div class="kv-grid">
      <div><span>站点</span><strong>${escapeHtml(r.stationName)} (${escapeHtml(r.stationCode)})</strong></div>
      <div><span>设备</span>${escapeHtml(r.deviceCode || '—')}</div>
      <div><span>采集时间</span>${escapeHtml(r.collectTime)}</div>
      <div><span>来源</span>${escapeHtml(r.sourceLabel)}</div>
      <div><span>pH 值</span>${fmt(r.ph, 2)}</div>
      <div><span>溶解氧</span>${fmt(r.dissolvedOxygen, 2)} mg/L</div>
      <div><span>浊度</span>${fmt(r.turbidity, 1)} NTU</div>
      <div><span>氨氮</span>${fmt(r.ammoniaNitrogen, 3)} mg/L</div>
      <div><span>水温</span>${fmt(r.waterTemperature, 1)} ℃</div>
      <div><span>水质类别</span><span class="cls-badge cls-${r.category || 'NONE'}">${escapeHtml(r.categoryLabel)}</span></div>
      <div><span>综合评分</span><strong>${r.score == null ? '—' : fmt(r.score, 2)}</strong></div>
      <div><span>是否超标</span>${r.exceeded ? '<strong style="color:#b91c1c">超标</strong>' : '达标'}</div>
    </div>
    <div>
      <h3 class="card-title">超标因子明细</h3>
      ${exceedRows
        ? `<table class="data-table compact-table"><thead><tr><th>因子</th><th class="num">实测值</th><th class="num">界限值</th><th class="num">超出倍数</th><th>对照类别</th></tr></thead><tbody>${exceedRows}</tbody></table>`
        : '<p class="hint-text">无超标因子，所有指标均满足标准限值。</p>'}
    </div>`;
  $('dlg-record').showModal();
}

function openConfirmAlert(a) {
  $('ca-id').value = a.alertId;
  $('ca-summary').textContent = `告警 ${a.alertId} · ${a.stationName || a.stationCode}（触发时间 ${a.triggerTime}，连续超标 ${a.consecutiveCount} 条）`;
  $('ca-feedback').hidden = true;
  $('dlg-confirm-alert').showModal();
}

function openDisposeAlert(a) {
  $('da-id').value = a.alertId;
  $('da-summary').textContent = `告警 ${a.alertId} · ${a.stationName || a.stationCode}（确认人：${a.confirmedBy || '—'}）`;
  $('da-measures').value = '';
  $('da-conclusion').value = '';
  $('da-feedback').hidden = true;
  $('dlg-dispose-alert').showModal();
}

function openAlertDetail(a) {
  const snap = a.triggerRecord;
  const judge = a.judgeSnapshot;
  const disp = a.disposal;
  $('alert-detail-body').innerHTML = `
    <div class="kv-grid">
      <div><span>告警 ID</span><strong>${escapeHtml(a.alertId)}</strong></div>
      <div><span>等级 / 状态</span>${a.level === 'SEVERE' ? '严重告警' : '一般告警'} · ${escapeHtml(a.status)}</div>
      <div><span>站点</span>${escapeHtml(a.stationName)} (${escapeHtml(a.stationCode)})</div>
      <div><span>连续超标</span>${a.consecutiveCount} 条</div>
      <div><span>父告警 ID</span>${escapeHtml(a.parentAlertId || '无（链根）')}</div>
      <div><span>根告警 ID</span>${escapeHtml(a.rootAlertId || a.alertId)}</div>
      <div><span>确认人 / 时间</span>${escapeHtml(a.confirmedBy || '未确认')} ${escapeHtml(a.confirmTime || '')}</div>
      <div><span>判定标准快照</span>${escapeHtml(judge?.standardName || '—')} (${escapeHtml(judge?.judgeMethod || '—')})</div>
    </div>
    ${snap ? `<div>
      <h3 class="card-title">触发时刻指标快照（不受后续标准或回填影响）</h3>
      <div class="kv-grid">
        <div><span>pH</span>${fmt(snap.ph, 2)}</div>
        <div><span>溶解氧</span>${fmt(snap.dissolvedOxygen, 2)} mg/L</div>
        <div><span>浊度</span>${fmt(snap.turbidity, 1)} NTU</div>
        <div><span>氨氮</span>${fmt(snap.ammoniaNitrogen, 3)} mg/L</div>
        <div><span>水温</span>${fmt(snap.waterTemperature, 1)} ℃</div>
        <div><span>判定评分</span>${judge?.score == null ? '—' : fmt(judge.score, 2)}</div>
      </div>
    </div>` : ''}
    ${disp ? `<div>
      <h3 class="card-title">处置登记记录</h3>
      <div class="kv-grid">
        <div><span>处置人</span>${escapeHtml(disp.disposalPerson)}</div>
        <div><span>处置时间</span>${escapeHtml(disp.disposalTime)}</div>
        <div style="grid-column:1/-1"><span>处置措施</span>${escapeHtml(disp.measures)}</div>
        <div style="grid-column:1/-1"><span>处置结论</span>${escapeHtml(disp.conclusion)}</div>
      </div>
    </div>` : ''}`;
  $('dlg-alert-detail').showModal();
}

// ---------- 标签页切换（键盘左右方向键 + ARIA 同步） ----------
function initTabs() {
  const tabs = [...document.querySelectorAll('.tablist [role="tab"]')];
  const panels = [...document.querySelectorAll('.right-pane [role="tabpanel"]')];

  function activate(tab) {
    for (const t of tabs) {
      const active = t === tab;
      t.setAttribute('aria-selected', String(active));
      t.tabIndex = active ? 0 : -1;
    }
    for (const p of panels) {
      const match = p.getAttribute('aria-labelledby') === tab.id;
      p.hidden = !match;
      if (match) state.activeTab = p.id;
    }
    tab.scrollIntoView({ block: 'nearest', inline: 'nearest' });
    requestAnimationFrame(redrawVisibleCharts);
  }

  for (const tab of tabs) {
    tab.addEventListener('click', () => activate(tab));
    tab.addEventListener('keydown', e => {
      const idx = tabs.indexOf(tab);
      if (e.key === 'ArrowRight') {
        e.preventDefault();
        const next = tabs[(idx + 1) % tabs.length];
        next.focus();
        activate(next);
      } else if (e.key === 'ArrowLeft') {
        e.preventDefault();
        const prev = tabs[(idx - 1 + tabs.length) % tabs.length];
        prev.focus();
        activate(prev);
      }
    });
  }
}

// ---------- 原生 <dialog> 关闭与 closedby 渐进增强 ----------
function initDialogs() {
  for (const btn of document.querySelectorAll('[data-close-dialog]')) {
    btn.addEventListener('click', () => {
      const dlg = $(btn.dataset.closeDialog);
      if (dlg?.open) dlg.close();
    });
  }
  for (const dlg of document.querySelectorAll('dialog')) {
    dlg.addEventListener('close', () => { dlg.returnValue = ''; });
  }
  if (!('closedBy' in HTMLDialogElement.prototype)) {
    const outside = (e, d) => {
      const r = d.getBoundingClientRect();
      return e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom;
    };
    for (const dlg of document.querySelectorAll('dialog[closedby="any"]')) {
      let downOut = false;
      dlg.addEventListener('pointerdown', e => { downOut = outside(e, dlg); });
      dlg.addEventListener('pointerup', e => { if (downOut && outside(e, dlg)) dlg.close(); });
    }
  }
}

// ---------- 业务交互事件 ----------
function bindEvents() {
  $('btn-all-stations').addEventListener('click', () => selectStation(''));

  $('query-form').addEventListener('submit', e => {
    e.preventDefault();
    state.selectedStation = $('q-station').value.trim();
    renderStationList();
    loadRecords();
    loadStatistics();
  });

  $('btn-query-reset').addEventListener('click', () => {
    $('q-station').value = '';
    $('q-from').value = '';
    $('q-to').value = '';
    $('q-category').value = '';
    $('q-exceeded').value = '';
    selectStation('');
  });

  $('trend-indicator').addEventListener('change', redrawVisibleCharts);
  $('alert-filter-status').addEventListener('change', loadAlerts);
  $('alert-filter-level').addEventListener('change', loadAlerts);

  // 判定方式切换
  for (const btn of [$('btn-method-single'), $('btn-method-weighted')]) {
    btn.addEventListener('click', async () => {
      try {
        const res = await api('/api/judge/method', {
          method: 'POST',
          body: JSON.stringify({ method: btn.dataset.method })
        });
        showToast(`已切换判定方式：${res.label}（对后续新数据生效）`);
        loadOverview();
      } catch (e) {
        showToast('切换失败：' + e.message);
      }
    });
  }

  // 模拟器控制
  $('btn-sim-start').addEventListener('click', async () => {
    await api('/api/simulator/start', { method: 'POST' });
    showToast('仿真模拟器已启动');
    loadOverview();
  });
  $('btn-sim-stop').addEventListener('click', async () => {
    await api('/api/simulator/stop', { method: 'POST' });
    showToast('仿真模拟器已停止');
    loadOverview();
  });
  $('btn-sim-apply').addEventListener('click', async () => {
    const stationCode = $('sim-station-select').value;
    const scenario = $('sim-scenario-select').value;
    await api('/api/simulator/scenario', {
      method: 'POST',
      body: JSON.stringify({ stationCode, scenario })
    });
    showToast(`已将 ${stationCode === 'ALL' ? '全部站点' : stationCode} 切换为 ${$('sim-scenario-select').selectedOptions[0].textContent}`);
  });
  $('btn-sim-once').addEventListener('click', async () => {
    const code = $('sim-station-select').value;
    const targets = code === 'ALL' ? state.stations.map(s => s.stationCode) : [code];
    for (const c of targets) {
      await api('/api/simulator/publish-once', {
        method: 'POST',
        body: JSON.stringify({ stationCode: c })
      });
    }
    showToast(`已立即发布 ${targets.length} 条模拟报文`);
    scheduleRefresh();
  });

  // 手动录入
  $('btn-open-manual').addEventListener('click', () => {
    $('m-time').value = formatNow();
    $('manual-feedback').hidden = true;
    $('dlg-manual').showModal();
  });
  $('preset-normal').addEventListener('click', () => {
    $('m-ph').value = '7.20'; $('m-do').value = '7.10'; $('m-tb').value = '10.5'; $('m-nh').value = '0.32'; $('m-wt').value = '18.2';
  });
  $('preset-exceed').addEventListener('click', () => {
    $('m-ph').value = '9.35'; $('m-do').value = '3.10'; $('m-tb').value = '268.0'; $('m-nh').value = '2.86'; $('m-wt').value = '24.7';
  });
  $('preset-e04').addEventListener('click', () => {
    $('m-ph').value = '16.2'; $('m-do').value = '6.10'; $('m-tb').value = '18.0'; $('m-nh').value = '0.50'; $('m-wt').value = '19.0';
  });
  $('manual-form').addEventListener('submit', async e => {
    e.preventDefault();
    const fb = $('manual-feedback');
    try {
      const payload = {
        stationCode: $('m-station').value,
        deviceCode: $('m-device').value.trim(),
        collectTime: $('m-time').value.trim(),
        ph: Number($('m-ph').value),
        dissolvedOxygen: Number($('m-do').value),
        turbidity: Number($('m-tb').value),
        ammoniaNitrogen: Number($('m-nh').value),
        waterTemperature: Number($('m-wt').value)
      };
      const res = await api('/api/manual', { method: 'POST', body: JSON.stringify(payload) });
      fb.className = 'feedback ok';
      fb.textContent = `入库成功 (${res.status})，已自动触发判定与告警流程`;
      fb.hidden = false;
      $('m-time').value = formatNow();
      scheduleRefresh();
    } catch (err) {
      const issues = err.data?.issues || [];
      fb.className = 'feedback err';
      fb.textContent = issues.length
        ? issues.map(i => `[${i.code}] ${i.message}`).join('\n')
        : err.message;
      fb.hidden = false;
      loadIssues();
      loadOverview();
    }
  });

  // 告警确认 / 处置提交
  $('confirm-alert-form').addEventListener('submit', async e => {
    e.preventDefault();
    try {
      await api(`/api/alerts/${encodeURIComponent($('ca-id').value)}/confirm`, {
        method: 'POST',
        body: JSON.stringify({ operator: $('ca-operator').value.trim() })
      });
      $('dlg-confirm-alert').close();
      showToast('告警已确认');
      scheduleRefresh();
    } catch (err) {
      $('ca-feedback').className = 'feedback err';
      $('ca-feedback').textContent = err.message;
      $('ca-feedback').hidden = false;
    }
  });

  $('dispose-alert-form').addEventListener('submit', async e => {
    e.preventDefault();
    try {
      await api(`/api/alerts/${encodeURIComponent($('da-id').value)}/dispose`, {
        method: 'POST',
        body: JSON.stringify({
          disposalPerson: $('da-person').value.trim(),
          measures: $('da-measures').value.trim(),
          conclusion: $('da-conclusion').value.trim()
        })
      });
      $('dlg-dispose-alert').close();
      showToast('告警处置已登记闭环');
      scheduleRefresh();
    } catch (err) {
      $('da-feedback').className = 'feedback err';
      $('da-feedback').textContent = err.message;
      $('da-feedback').hidden = false;
    }
  });

  // CSV 导出
  $('btn-export-csv').addEventListener('click', () => {
    const kind = $('export-kind').value;
    const qs = kind === 'records' ? currentQueryParams().toString() : statsQueryParams().toString();
    window.location.href = `/api/export/${kind}.csv${qs ? '?' + qs : ''}`;
  });

  // 月报
  $('btn-open-report').addEventListener('click', () => {
    const now = new Date();
    $('report-month').value = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`;
    $('dlg-report').showModal();
  });
  $('btn-gen-report').addEventListener('click', async () => {
    const [year, month] = $('report-month').value.split('-').map(Number);
    const data = await api('/api/reports/monthly', {
      method: 'POST',
      body: JSON.stringify({ year, month })
    });
    $('report-preview').textContent = data.markdown;
    showToast(`月报已生成：${data.fileName}`);
  });
  $('btn-dl-report').addEventListener('click', () => {
    const [year, month] = $('report-month').value.split('-').map(Number);
    window.location.href = `/api/reports/monthly/download?year=${year}&month=${month}`;
  });

  window.addEventListener('resize', redrawVisibleCharts);
}

// ---------- SSE 实时推送 ----------
function connectSse() {
  const badge = $('sse-badge');
  const es = new EventSource('/api/events');
  es.addEventListener('connected', () => {
    badge.textContent = '● 实时推送已连接';
    badge.className = 'pill pill-ok';
  });
  for (const ev of ['record', 'alert', 'online', 'issue', 'simulator', 'method']) {
    es.addEventListener(ev, scheduleRefresh);
  }
  es.onerror = () => {
    badge.textContent = '○ 实时通道重连中…';
    badge.className = 'pill pill-warn';
  };
}

function fmt(val, scale) {
  return typeof val === 'number' && Number.isFinite(val) ? val.toFixed(scale) : '—';
}

function formatNow() {
  const d = new Date();
  const p = n => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
}

function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

// 启动
initTabs();
initDialogs();
bindEvents();
connectSse();
refreshAll();

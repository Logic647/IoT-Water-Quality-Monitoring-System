const $ = (id) => document.getElementById(id);

let statusData = null;
let logsCache = [];
let refreshTimer = null;
let editingStationCode = null;

async function api(url, options = {}) {
  const res = await fetch(url, {
    headers: { 'Content-Type': 'application/json', ...(options.headers || {}) },
    ...options,
  });
  const text = await res.text();
  let data = {};
  try {
    data = text ? JSON.parse(text) : {};
  } catch {
    data = { raw: text };
  }
  if (!res.ok) {
    throw new Error(data.error || `HTTP ${res.status}`);
  }
  return data;
}

function escapeHtml(s) {
  return String(s ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function stationDevices(st) {
  if (!st) return [];
  if (Array.isArray(st.deviceCodes) && st.deviceCodes.length > 0) return st.deviceCodes;
  return st.deviceCode ? [st.deviceCode] : [];
}

function setInlineMsg(id, text, cls = '') {
  const el = $(id);
  el.textContent = text;
  el.className = 'inline-msg' + (cls ? ` ${cls}` : '');
}

function populateScenarioSelect(selectEl, selectedCode) {
  if (!statusData) return;
  selectEl.innerHTML = statusData.scenarios
    .map((s) => `<option value="${s.code}" ${s.code === selectedCode ? 'selected' : ''}>${escapeHtml(s.label)}</option>`)
    .join('');
}

function renderInjectDevices() {
  if (!statusData) return;
  const stationCode = $('inject-station').value;
  const station = statusData.stations.find((s) => s.stationCode === stationCode);
  const devices = stationDevices(station);
  const prevDevice = $('inject-device').value;
  $('inject-device').innerHTML = devices
    .map((d) => `<option value="${escapeHtml(d)}">${escapeHtml(d)}</option>`)
    .join('');
  if (devices.includes(prevDevice)) {
    $('inject-device').value = prevDevice;
  }
}

function renderStatus() {
  if (!statusData) return;
  const engPill = $('engine-pill');
  engPill.textContent = statusData.running ? '状态：定时发数中' : '状态：已停止';
  engPill.className = `pill ${statusData.running ? 'ok' : 'warn'}`;

  const trPill = $('transport-pill');
  trPill.textContent = `传输：${statusData.transportMode}`;
  trPill.className = 'pill';

  const cntPill = $('counter-pill');
  cntPill.textContent = `已发：${statusData.totalSent} · 失败：${statusData.totalFailed}`;
  cntPill.className = `pill ${statusData.totalFailed > 0 ? 'err' : 'ok'}`;

  $('t-mode').value = statusData.transportMode;
  if (document.activeElement !== $('t-broker')) $('t-broker').value = statusData.mqttBrokerUrl || '';
  if (document.activeElement !== $('t-user')) $('t-user').value = statusData.mqttUsername || '';
  if (document.activeElement !== $('t-relay')) $('t-relay').value = statusData.httpRelayUrl || '';
  if (document.activeElement !== $('global-interval')) {
    $('global-interval').value = statusData.reportIntervalSeconds ?? 10;
  }

  if ($('global-scenario').options.length === 0) {
    populateScenarioSelect($('global-scenario'), 'NORMAL');
    populateScenarioSelect($('s-scenario'), 'NORMAL');
  }

  const prevInjectStation = $('inject-station').value;
  $('inject-station').innerHTML = statusData.stations
    .map((st) => {
      const count = stationDevices(st).length;
      return `<option value="${escapeHtml(st.stationCode)}">${escapeHtml(st.stationCode)} · ${escapeHtml(st.stationName)}（${count} 台设备）</option>`;
    })
    .join('');
  if (prevInjectStation && statusData.stations.some((s) => s.stationCode === prevInjectStation)) {
    $('inject-station').value = prevInjectStation;
  }
  renderInjectDevices();

  const counts = statusData.stationSentCounts || {};
  $('station-tbody').innerHTML = statusData.stations
    .map((st) => {
      const devices = stationDevices(st);
      const options = statusData.scenarios
        .map((sc) => `<option value="${sc.code}" ${sc.code === st.scenario ? 'selected' : ''}>${escapeHtml(sc.label)}</option>`)
        .join('');
      const deviceChips = devices
        .map((d) => `<span class="device-chip">${escapeHtml(d)}</span>`)
        .join('') || '<span class="sub-text">—</span>';
      return `
        <tr>
          <td>
            <div class="code-main">${escapeHtml(st.stationCode)}</div>
            <div class="sub-text">${escapeHtml(st.stationName)}</div>
          </td>
          <td>
            <div class="device-list">${deviceChips}<span class="device-count">共 ${devices.length} 台</span></div>
          </td>
          <td>${escapeHtml(st.waterBodyHint || '')}</td>
          <td>${st.reportIntervalSeconds}s</td>
          <td>
            <select class="row-scenario" data-station="${escapeHtml(st.stationCode)}" aria-label="切换 ${escapeHtml(st.stationCode)} 场景">
              ${options}
            </select>
          </td>
          <td style="font-variant-numeric: tabular-nums;">${counts[st.stationCode] ?? 0}</td>
          <td>
            <div class="row-actions">
              <button type="button" class="btn btn-sm btn-edit-station" data-station="${escapeHtml(st.stationCode)}">编辑</button>
              <button type="button" class="btn btn-sm btn-once" data-station="${escapeHtml(st.stationCode)}" title="向该站点所有设备各发 1 条">发 1 轮</button>
              <button type="button" class="btn btn-sm btn-del" data-station="${escapeHtml(st.stationCode)}">移除</button>
            </div>
          </td>
        </tr>`;
    })
    .join('');
}

function renderLogs() {
  if (logsCache.length === 0) {
    $('log-tbody').innerHTML = '<tr><td colspan="8" class="sub-text" style="text-align:center;padding:18px;">暂无发包记录，点击「启动定时发数」或「发 1 轮」开始模拟</td></tr>';
    return;
  }
  $('log-tbody').innerHTML = logsCache
    .map((entry) => `
      <tr>
        <td style="font-variant-numeric: tabular-nums;">#${entry.seq}</td>
        <td style="white-space:nowrap;font-variant-numeric: tabular-nums;">${escapeHtml(entry.sentAt.slice(11))}</td>
        <td class="code-main">${escapeHtml(entry.stationCode)}</td>
        <td class="code-main">${escapeHtml(entry.deviceCode || '—')}</td>
        <td><span class="badge badge-tag">${escapeHtml(entry.tag)}</span></td>
        <td>${escapeHtml(entry.transport)}</td>
        <td>
          <span class="badge ${entry.delivered ? 'badge-ok' : 'badge-err'}">${entry.delivered ? '成功' : '失败'}</span>
          <span class="sub-text">${escapeHtml(entry.statusMessage)}</span>
        </td>
        <td><button type="button" class="btn btn-sm btn-view-json" data-seq="${entry.seq}">JSON</button></td>
      </tr>`)
    .join('');
}

async function refreshAll() {
  try {
    const [st, logs] = await Promise.all([api('/api/sim/status'), api('/api/sim/logs')]);
    statusData = st;
    logsCache = logs;
    renderStatus();
    renderLogs();
  } catch (err) {
    setInlineMsg('inject-feedback', `刷新失败：${err.message}`, 'error');
  }
}

function scheduleRefresh() {
  if (refreshTimer) return;
  refreshTimer = setTimeout(() => {
    refreshTimer = null;
    refreshAll();
  }, 220);
}

function connectSse() {
  const es = new EventSource('/api/sim/events');
  es.addEventListener('connected', () => {
    $('sse-pill').textContent = 'SSE：实时在线';
    $('sse-pill').className = 'pill ok';
  });
  es.addEventListener('packet', (e) => {
    try {
      const entry = JSON.parse(e.data);
      logsCache.unshift(entry);
      if (logsCache.length > 200) logsCache.pop();
      renderLogs();
    } catch {
      // ignore
    }
    scheduleRefresh();
  });
  es.addEventListener('state', () => scheduleRefresh());
  es.onerror = () => {
    $('sse-pill').textContent = 'SSE：重连中';
    $('sse-pill').className = 'pill warn';
  };
}

function activateTab(name) {
  document.querySelectorAll('.section-tab').forEach((btn) => {
    const active = btn.dataset.tab === name;
    btn.classList.toggle('active', active);
    btn.setAttribute('aria-selected', active ? 'true' : 'false');
  });
  document.querySelectorAll('.tab-panel').forEach((panel) => {
    const active = panel.id === `panel-${name}`;
    panel.classList.toggle('active', active);
    panel.hidden = !active;
  });
}

function deviceInputs() {
  return [...document.querySelectorAll('#device-inputs .device-code-input')];
}

function suggestedDeviceCode(index) {
  const code = $('s-code').value.trim();
  if (!code) return '';
  const suffix = code.replace(/^ST-/i, '');
  return `DEV-${suffix}-${String(index + 1).padStart(2, '0')}`;
}

function updateRemoveDeviceButtons() {
  const rows = deviceInputs().length;
  document.querySelectorAll('#device-inputs .btn-remove-device').forEach((btn) => {
    btn.disabled = rows <= 1;
  });
}

function addDeviceRow(value = '') {
  const row = document.createElement('div');
  row.className = 'device-row';
  const input = document.createElement('input');
  input.type = 'text';
  input.className = 'device-code-input';
  input.placeholder = '设备编号，如 DEV-RV-005-01';
  input.value = value;
  input.required = true;
  const remove = document.createElement('button');
  remove.type = 'button';
  remove.className = 'btn btn-sm btn-remove-device';
  remove.textContent = '移除';
  row.append(input, remove);
  $('device-inputs').appendChild(row);
  updateRemoveDeviceButtons();
}

function clearDeviceRows() {
  $('device-inputs').innerHTML = '';
}

function openAddStationDialog() {
  editingStationCode = null;
  $('station-form').reset();
  $('station-dialog-title').textContent = '新增模拟监测站';
  $('s-code').disabled = false;
  $('s-hint').value = '河道';
  $('s-interval').value = String(statusData?.reportIntervalSeconds ?? 10);
  populateScenarioSelect($('s-scenario'), 'NORMAL');
  setInlineMsg('station-dialog-msg', '');
  clearDeviceRows();
  addDeviceRow('');
  $('station-dialog').showModal();
}

function openEditStationDialog(station) {
  editingStationCode = station.stationCode;
  $('station-form').reset();
  $('station-dialog-title').textContent = '编辑模拟监测站';
  $('s-code').value = station.stationCode;
  $('s-code').disabled = true;
  $('s-name').value = station.stationName || '';
  $('s-hint').value = station.waterBodyHint || '';
  $('s-interval').value = String(station.reportIntervalSeconds || 10);
  populateScenarioSelect($('s-scenario'), station.scenario || 'NORMAL');
  setInlineMsg('station-dialog-msg', '');
  clearDeviceRows();
  stationDevices(station).forEach((d) => addDeviceRow(d));
  if (deviceInputs().length === 0) addDeviceRow('');
  $('station-dialog').showModal();
}

function setupEvents() {
  document.querySelectorAll('.section-tab').forEach((btn) => {
    btn.addEventListener('click', () => activateTab(btn.dataset.tab));
  });
  const initialTab = location.hash === '#messages' ? 'messages' : 'stations';
  activateTab(initialTab);

  $('btn-start').addEventListener('click', async () => {
    await api('/api/sim/start', { method: 'POST' });
    await refreshAll();
  });

  $('btn-stop').addEventListener('click', async () => {
    await api('/api/sim/stop', { method: 'POST' });
    await refreshAll();
  });

  $('btn-publish-all').addEventListener('click', async () => {
    await api('/api/sim/publish-all', { method: 'POST' });
    await refreshAll();
  });

  $('transport-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const payload = {
        transportMode: $('t-mode').value,
        mqttBrokerUrl: $('t-broker').value.trim(),
        mqttUsername: $('t-user').value.trim(),
        mqttPassword: $('t-pass').value,
        httpRelayUrl: $('t-relay').value.trim(),
      };
      await api('/api/sim/transport', { method: 'POST', body: JSON.stringify(payload) });
      $('t-pass').value = '';
      setInlineMsg('transport-msg', '传输配置已生效');
      await refreshAll();
    } catch (err) {
      setInlineMsg('transport-msg', err.message, 'error');
    }
  });

  $('interval-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const res = await api('/api/sim/interval', {
        method: 'POST',
        body: JSON.stringify({ reportIntervalSeconds: Number($('global-interval').value) }),
      });
      setInlineMsg('interval-msg', `上报间隔已设为 ${res.reportIntervalSeconds} 秒`);
      await refreshAll();
    } catch (err) {
      setInlineMsg('interval-msg', err.message, 'error');
    }
  });

  $('btn-apply-global').addEventListener('click', async () => {
    await api('/api/sim/scenario', {
      method: 'POST',
      body: JSON.stringify({ stationCode: 'ALL', scenario: $('global-scenario').value }),
    });
    await refreshAll();
  });

  $('inject-station').addEventListener('change', renderInjectDevices);

  $('station-tbody').addEventListener('change', async (e) => {
    const sel = e.target.closest('.row-scenario');
    if (!sel) return;
    await api('/api/sim/scenario', {
      method: 'POST',
      body: JSON.stringify({ stationCode: sel.dataset.station, scenario: sel.value }),
    });
    await refreshAll();
  });

  $('station-tbody').addEventListener('click', async (e) => {
    const editBtn = e.target.closest('.btn-edit-station');
    if (editBtn) {
      const station = statusData?.stations.find((s) => s.stationCode === editBtn.dataset.station);
      if (station) openEditStationDialog(station);
      return;
    }
    const onceBtn = e.target.closest('.btn-once');
    if (onceBtn) {
      await api('/api/sim/publish-once', {
        method: 'POST',
        body: JSON.stringify({ stationCode: onceBtn.dataset.station }),
      });
      await refreshAll();
      return;
    }
    const delBtn = e.target.closest('.btn-del');
    if (delBtn) {
      await api(`/api/sim/stations/${encodeURIComponent(delBtn.dataset.station)}`, { method: 'DELETE' });
      await refreshAll();
    }
  });

  $('preset-buttons').addEventListener('click', async (e) => {
    const btn = e.target.closest('[data-preset]');
    if (!btn) return;
    try {
      const entry = await api('/api/sim/preset', {
        method: 'POST',
        body: JSON.stringify({
          preset: btn.dataset.preset,
          stationCode: $('inject-station').value,
          deviceCode: $('inject-device').value,
        }),
      });
      setInlineMsg('inject-feedback', `已注入 ${entry.tag} -> ${entry.topic}（${entry.statusMessage}）`, entry.delivered ? '' : 'error');
      await refreshAll();
    } catch (err) {
      setInlineMsg('inject-feedback', err.message, 'error');
    }
  });

  $('custom-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      const entry = await api('/api/sim/custom', {
        method: 'POST',
        body: JSON.stringify({
          stationCode: $('inject-station').value,
          deviceCode: $('inject-device').value,
          source: 'SIM',
          ph: Number($('c-ph').value),
          dissolvedOxygen: Number($('c-do').value),
          turbidity: Number($('c-turb').value),
          ammoniaNitrogen: Number($('c-nh3').value),
          waterTemperature: Number($('c-temp').value),
        }),
      });
      setInlineMsg('inject-feedback', `自定义报文已发往 ${entry.topic}（${entry.statusMessage}）`, entry.delivered ? '' : 'error');
      await refreshAll();
    } catch (err) {
      setInlineMsg('inject-feedback', err.message, 'error');
    }
  });

  $('btn-clear-logs').addEventListener('click', async () => {
    await api('/api/sim/logs', { method: 'DELETE' });
    logsCache = [];
    renderLogs();
  });

  $('log-tbody').addEventListener('click', (e) => {
    const btn = e.target.closest('.btn-view-json');
    if (!btn) return;
    const entry = logsCache.find((x) => String(x.seq) === btn.dataset.seq);
    if (!entry) return;
    $('payload-meta').textContent = `#${entry.seq} · ${entry.sentAt} · ${entry.stationCode} / ${entry.deviceCode || '未知设备'} · ${entry.topic} · ${entry.tag} · ${entry.statusMessage}`;
    try {
      $('payload-pre').textContent = JSON.stringify(JSON.parse(entry.payload), null, 2);
    } catch {
      $('payload-pre').textContent = entry.payload;
    }
    $('payload-dialog').showModal();
  });

  $('btn-open-add-station').addEventListener('click', openAddStationDialog);

  $('btn-add-device').addEventListener('click', () => {
    addDeviceRow(suggestedDeviceCode(deviceInputs().length));
  });

  $('s-code').addEventListener('input', () => {
    if (editingStationCode) return;
    deviceInputs().forEach((input, idx) => {
      if (!input.value.trim()) input.value = suggestedDeviceCode(idx);
    });
  });

  $('device-inputs').addEventListener('click', (e) => {
    const btn = e.target.closest('.btn-remove-device');
    if (!btn || deviceInputs().length <= 1) return;
    btn.closest('.device-row').remove();
    updateRemoveDeviceButtons();
  });

  $('btn-cancel-station').addEventListener('click', () => $('station-dialog').close());

  $('station-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const codes = deviceInputs().map((i) => i.value.trim()).filter(Boolean);
    if (codes.length === 0) {
      setInlineMsg('station-dialog-msg', '至少填写一台采样设备', 'error');
      return;
    }
    const dup = codes.find((v, i) => codes.indexOf(v) !== i);
    if (dup) {
      setInlineMsg('station-dialog-msg', `设备编号不能重复：${dup}`, 'error');
      return;
    }
    const code = $('s-code').value.trim();
    if (!code) {
      setInlineMsg('station-dialog-msg', '站点编号不能为空', 'error');
      return;
    }
    try {
      await api('/api/sim/stations', {
        method: 'POST',
        body: JSON.stringify({
          stationCode: code,
          stationName: $('s-name').value.trim(),
          deviceCodes: codes,
          waterBodyHint: $('s-hint').value.trim(),
          reportIntervalSeconds: Number($('s-interval').value),
          scenario: $('s-scenario').value,
        }),
      });
      $('station-dialog').close();
      await refreshAll();
    } catch (err) {
      setInlineMsg('station-dialog-msg', err.message, 'error');
    }
  });

  // Fallback for browsers without native closedby="any"
  if (!('closedBy' in HTMLDialogElement.prototype)) {
    for (const dialog of document.querySelectorAll('dialog[closedby="any"]')) {
      let outsideDown = false;
      const isOutside = (ev) => {
        const r = dialog.getBoundingClientRect();
        return ev.clientX < r.left || ev.clientX > r.right || ev.clientY < r.top || ev.clientY > r.bottom;
      };
      dialog.addEventListener('pointerdown', (ev) => { outsideDown = isOutside(ev); });
      dialog.addEventListener('pointerup', (ev) => { if (outsideDown && isOutside(ev)) dialog.close(); });
    }
  }
}

setupEvents();
refreshAll();
connectSse();

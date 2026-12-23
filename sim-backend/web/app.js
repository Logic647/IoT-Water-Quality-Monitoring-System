const $ = (id) => document.getElementById(id);

let statusData = null;
let logsCache = [];
let refreshTimer = null;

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

function populateScenarioSelect(selectEl, selectedCode) {
  if (!statusData) return;
  selectEl.innerHTML = statusData.scenarios
    .map((s) => `<option value="${s.code}" ${s.code === selectedCode ? 'selected' : ''}>${escapeHtml(s.label)}</option>`)
    .join('');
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
    .map((st) => `<option value="${escapeHtml(st.stationCode)}">${escapeHtml(st.stationCode)} · ${escapeHtml(st.stationName)}</option>`)
    .join('');
  if (prevInjectStation && statusData.stations.some((s) => s.stationCode === prevInjectStation)) {
    $('inject-station').value = prevInjectStation;
  }

  const counts = statusData.stationSentCounts || {};
  $('station-tbody').innerHTML = statusData.stations
    .map((st) => {
      const options = statusData.scenarios
        .map((sc) => `<option value="${sc.code}" ${sc.code === st.scenario ? 'selected' : ''}>${escapeHtml(sc.label)}</option>`)
        .join('');
      return `
        <tr>
          <td>
            <div class="code-main">${escapeHtml(st.stationCode)}</div>
            <div class="sub-text">${escapeHtml(st.stationName)}</div>
          </td>
          <td>
            <div>${escapeHtml(st.deviceCode)}</div>
            <div class="sub-text">${escapeHtml(st.waterBodyHint)}</div>
          </td>
          <td>${st.reportIntervalSeconds}s</td>
          <td>
            <select class="row-scenario" data-station="${escapeHtml(st.stationCode)}" aria-label="切换 ${escapeHtml(st.stationCode)} 场景">
              ${options}
            </select>
          </td>
          <td style="font-variant-numeric: tabular-nums;">${counts[st.stationCode] ?? 0}</td>
          <td>
            <div class="row-actions">
              <button type="button" class="btn btn-sm btn-once" data-station="${escapeHtml(st.stationCode)}">发 1 条</button>
              <button type="button" class="btn btn-sm btn-del" data-station="${escapeHtml(st.stationCode)}">移除</button>
            </div>
          </td>
        </tr>`;
    })
    .join('');
}

function renderLogs() {
  if (logsCache.length === 0) {
    $('log-tbody').innerHTML = '<tr><td colspan="7" class="sub-text" style="text-align:center;padding:18px;">暂无发包记录，点击「启动定时发数」或「发 1 条」开始模拟</td></tr>';
    return;
  }
  $('log-tbody').innerHTML = logsCache
    .map((entry) => `
      <tr>
        <td style="font-variant-numeric: tabular-nums;">#${entry.seq}</td>
        <td style="white-space:nowrap;font-variant-numeric: tabular-nums;">${escapeHtml(entry.sentAt.slice(11))}</td>
        <td class="code-main">${escapeHtml(entry.stationCode)}</td>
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
    $('inject-feedback').textContent = `刷新失败：${err.message}`;
    $('inject-feedback').className = 'inline-msg error';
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

function setupEvents() {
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
    const msg = $('transport-msg');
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
      msg.textContent = '传输配置已生效';
      msg.className = 'inline-msg';
      await refreshAll();
    } catch (err) {
      msg.textContent = err.message;
      msg.className = 'inline-msg error';
    }
  });

  $('interval-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const msg = $('interval-msg');
    try {
      const res = await api('/api/sim/interval', {
        method: 'POST',
        body: JSON.stringify({ reportIntervalSeconds: Number($('global-interval').value) }),
      });
      msg.textContent = `上报间隔已设为 ${res.reportIntervalSeconds} 秒`;
      msg.className = 'inline-msg';
      await refreshAll();
    } catch (err) {
      msg.textContent = err.message;
      msg.className = 'inline-msg error';
    }
  });

  $('btn-apply-global').addEventListener('click', async () => {
    await api('/api/sim/scenario', {
      method: 'POST',
      body: JSON.stringify({ stationCode: 'ALL', scenario: $('global-scenario').value }),
    });
    await refreshAll();
  });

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
    const fb = $('inject-feedback');
    try {
      const entry = await api('/api/sim/preset', {
        method: 'POST',
        body: JSON.stringify({ preset: btn.dataset.preset, stationCode: $('inject-station').value }),
      });
      fb.textContent = `已注入 ${entry.tag} -> ${entry.topic}（${entry.statusMessage}）`;
      fb.className = `inline-msg ${entry.delivered ? '' : 'error'}`;
      await refreshAll();
    } catch (err) {
      fb.textContent = err.message;
      fb.className = 'inline-msg error';
    }
  });

  $('custom-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const fb = $('inject-feedback');
    try {
      const entry = await api('/api/sim/custom', {
        method: 'POST',
        body: JSON.stringify({
          stationCode: $('inject-station').value,
          source: 'SIM',
          ph: Number($('c-ph').value),
          dissolvedOxygen: Number($('c-do').value),
          turbidity: Number($('c-turb').value),
          ammoniaNitrogen: Number($('c-nh3').value),
          waterTemperature: Number($('c-temp').value),
        }),
      });
      fb.textContent = `自定义报文已发往 ${entry.topic}（${entry.statusMessage}）`;
      fb.className = `inline-msg ${entry.delivered ? '' : 'error'}`;
      await refreshAll();
    } catch (err) {
      fb.textContent = err.message;
      fb.className = 'inline-msg error';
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
    $('payload-meta').textContent = `#${entry.seq} · ${entry.sentAt} · ${entry.topic} · ${entry.tag} · ${entry.statusMessage}`;
    try {
      $('payload-pre').textContent = JSON.stringify(JSON.parse(entry.payload), null, 2);
    } catch {
      $('payload-pre').textContent = entry.payload;
    }
    $('payload-dialog').showModal();
  });

  $('btn-open-add-station').addEventListener('click', () => {
    $('station-form').reset();
    $('s-interval').value = String(statusData?.reportIntervalSeconds ?? 10);
    $('station-dialog').showModal();
  });

  $('btn-cancel-station').addEventListener('click', () => $('station-dialog').close());

  $('station-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    await api('/api/sim/stations', {
      method: 'POST',
      body: JSON.stringify({
        stationCode: $('s-code').value.trim(),
        stationName: $('s-name').value.trim(),
        deviceCode: $('s-dev').value.trim(),
        waterBodyHint: $('s-hint').value.trim(),
        reportIntervalSeconds: Number($('s-interval').value),
        scenario: $('s-scenario').value,
      }),
    });
    $('station-dialog').close();
    await refreshAll();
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

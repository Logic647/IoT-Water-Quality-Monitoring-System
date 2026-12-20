// 离线零依赖高分屏 Canvas/SVG 图表模块（覆盖任务书功能 11 与方案 6 全部可视化）

export const CLASS_COLORS = {
  I: '#16a34a',
  II: '#2563eb',
  III: '#ca8a04',
  IV: '#ea580c',
  V: '#9333ea',
  INFERIOR_V: '#dc2626',
  NONE: '#94a3b8'
};

export const CLASS_LABELS = {
  I: 'Ⅰ类',
  II: 'Ⅱ类',
  III: 'Ⅲ类',
  IV: 'Ⅳ类',
  V: 'Ⅴ类',
  INFERIOR_V: '劣Ⅴ类',
  NONE: '无数据'
};

export const INDICATOR_META = {
  PH: { field: 'ph', label: 'pH 值', unit: '', scale: 2 },
  DISSOLVED_OXYGEN: { field: 'dissolvedOxygen', label: '溶解氧', unit: 'mg/L', scale: 2 },
  TURBIDITY: { field: 'turbidity', label: '浊度', unit: 'NTU', scale: 1 },
  AMMONIA_NITROGEN: { field: 'ammoniaNitrogen', label: '氨氮', unit: 'mg/L', scale: 3 },
  WATER_TEMPERATURE: { field: 'waterTemperature', label: '水温', unit: '℃', scale: 1 }
};

const SERIES_PALETTE = ['#0b6bcb', '#0d9488', '#7c3aed', '#d97706', '#0284c7', '#4f46e5'];

function setupCanvas(canvas) {
  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  const rect = canvas.getBoundingClientRect();
  const width = Math.max(240, Math.floor(rect.width || canvas.clientWidth || 440));
  const height = Math.max(180, Math.floor(rect.height || canvas.clientHeight || 260));
  if (canvas.width !== width * dpr || canvas.height !== height * dpr) {
    canvas.width = width * dpr;
    canvas.height = height * dpr;
  }
  const ctx = canvas.getContext('2d');
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  ctx.clearRect(0, 0, width, height);
  return { ctx, width, height };
}

function drawEmpty(ctx, width, height, text) {
  ctx.fillStyle = '#64748b';
  ctx.font = '13px "Segoe UI", "Microsoft YaHei", sans-serif';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(text, width / 2, height / 2);
}

/**
 * 1) 趋势曲线（单站含标准限值虚线与超界限区段变色；多站自动切换为同期对比曲线）
 */
export function renderTrendChart(canvas, legendEl, records, indicatorKey, limitsByStation) {
  const { ctx, width, height } = setupCanvas(canvas);
  const meta = INDICATOR_META[indicatorKey] || INDICATOR_META.PH;
  legendEl.innerHTML = '';

  const valid = (records || [])
    .filter(r => r && r.collectTime && typeof r[meta.field] === 'number')
    .slice()
    .sort((a, b) => String(a.collectTime).localeCompare(String(b.collectTime)));

  if (!valid.length) {
    drawEmpty(ctx, width, height, '暂无符合条件的监测数据');
    return;
  }

  const byStation = new Map();
  for (const r of valid) {
    const code = r.stationCode || '未知';
    if (!byStation.has(code)) byStation.set(code, []);
    byStation.get(code).push(r);
  }

  const singleStationCode = byStation.size === 1 ? [...byStation.keys()][0] : null;
  const activeLimit = singleStationCode && limitsByStation?.[singleStationCode]?.[indicatorKey]
    ? limitsByStation[singleStationCode][indicatorKey]
    : null;

  let minV = Infinity;
  let maxV = -Infinity;
  for (const r of valid) {
    const v = r[meta.field];
    if (v < minV) minV = v;
    if (v > maxV) maxV = v;
  }
  if (activeLimit?.lower != null) minV = Math.min(minV, activeLimit.lower);
  if (activeLimit?.upper != null) maxV = Math.max(maxV, activeLimit.upper);
  if (Math.abs(maxV - minV) < 1e-6) {
    minV -= 1;
    maxV += 1;
  }
  const padV = (maxV - minV) * 0.12;
  minV -= padV;
  maxV += padV;

  const pad = { top: 26, right: 18, bottom: 36, left: 56 };
  const plotW = width - pad.left - pad.right;
  const plotH = height - pad.top - pad.bottom;

  const parseTs = s => Date.parse(String(s).replace(' ', 'T'));
  const minT = parseTs(valid[0].collectTime);
  const maxT = parseTs(valid[valid.length - 1].collectTime);
  const spanT = Math.max(1000, maxT - minT);

  const toX = ts => pad.left + (valid.length === 1 ? plotW / 2 : ((ts - minT) / spanT) * plotW);
  const toY = v => pad.top + ((maxV - v) / (maxV - minV)) * plotH;

  // 网格与 Y 轴刻度
  ctx.font = '11px ui-monospace, Consolas, monospace';
  ctx.textBaseline = 'middle';
  for (let i = 0; i <= 4; i++) {
    const y = pad.top + (plotH * i) / 4;
    const val = maxV - ((maxV - minV) * i) / 4;
    ctx.strokeStyle = '#e2e8f0';
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.moveTo(pad.left, y);
    ctx.lineTo(pad.left + plotW, y);
    ctx.stroke();

    ctx.fillStyle = '#64748b';
    ctx.textAlign = 'right';
    ctx.fillText(val.toFixed(meta.scale), pad.left - 8, y);
  }

  // 标准界限参考线与超标阴影区（任务书方案 6）
  if (activeLimit) {
    ctx.save();
    ctx.fillStyle = 'rgba(220, 38, 38, 0.06)';
    if (activeLimit.upper != null) {
      const yLim = toY(activeLimit.upper);
      ctx.fillRect(pad.left, pad.top, plotW, Math.max(0, yLim - pad.top));
      drawLimitLine(ctx, pad.left, plotW, yLim, `上限 ${activeLimit.upper}`);
    }
    if (activeLimit.lower != null) {
      const yLim = toY(activeLimit.lower);
      ctx.fillRect(pad.left, yLim, plotW, Math.max(0, pad.top + plotH - yLim));
      drawLimitLine(ctx, pad.left, plotW, yLim, `下限 ${activeLimit.lower}`);
    }
    ctx.restore();
  }

  // 绘制每条站点折线（超界限区段变红）
  let sIdx = 0;
  for (const [code, list] of byStation.entries()) {
    const baseColor = SERIES_PALETTE[sIdx % SERIES_PALETTE.length];
    sIdx++;

    const stationLimit = limitsByStation?.[code]?.[indicatorKey] || null;
    const isPointExceeded = rec => {
      if (Array.isArray(rec.exceedItems) && rec.exceedItems.length > 0) {
        return rec.exceedItems.some(it => it.indicator === indicatorKey);
      }
      if (stationLimit) {
        const v = rec[meta.field];
        return (stationLimit.lower != null && v < stationLimit.lower)
          || (stationLimit.upper != null && v > stationLimit.upper);
      }
      return rec.exceeded === true;
    };

    ctx.lineWidth = 2.2;
    for (let i = 1; i < list.length; i++) {
      const prev = list[i - 1];
      const curr = list[i];
      const segExceeded = isPointExceeded(prev) || isPointExceeded(curr);
      ctx.strokeStyle = segExceeded ? '#dc2626' : baseColor;
      ctx.beginPath();
      ctx.moveTo(toX(parseTs(prev.collectTime)), toY(prev[meta.field]));
      ctx.lineTo(toX(parseTs(curr.collectTime)), toY(curr[meta.field]));
      ctx.stroke();
    }

    for (const rec of list) {
      const x = toX(parseTs(rec.collectTime));
      const y = toY(rec[meta.field]);
      const bad = isPointExceeded(rec);
      ctx.fillStyle = bad ? '#dc2626' : baseColor;
      ctx.beginPath();
      ctx.arc(x, y, bad ? 4.2 : 3.2, 0, Math.PI * 2);
      ctx.fill();
      if (bad) {
        ctx.strokeStyle = '#fff';
        ctx.lineWidth = 1.2;
        ctx.stroke();
      }
    }

    const chip = document.createElement('span');
    chip.className = 'legend-item';
    chip.innerHTML = `<span class="legend-swatch" style="background:${baseColor}"></span>${code}`;
    legendEl.appendChild(chip);
  }

  const redChip = document.createElement('span');
  redChip.className = 'legend-item';
  redChip.innerHTML = `<span class="legend-swatch" style="background:#dc2626"></span>超界限区段/超标点`;
  legendEl.appendChild(redChip);

  // 坐标轴与标题
  ctx.strokeStyle = '#94a3b8';
  ctx.lineWidth = 1;
  ctx.beginPath();
  ctx.moveTo(pad.left, pad.top);
  ctx.lineTo(pad.left, pad.top + plotH);
  ctx.lineTo(pad.left + plotW, pad.top + plotH);
  ctx.stroke();

  ctx.fillStyle = '#0f172a';
  ctx.font = 'bold 12px "Segoe UI", "Microsoft YaHei", sans-serif';
  ctx.textAlign = 'left';
  const modeTitle = byStation.size > 1 ? '多站点同期对比' : `${singleStationCode} 单站趋势`;
  ctx.fillText(`${meta.label}${meta.unit ? '（' + meta.unit + '）' : ''} · ${modeTitle}`, pad.left, 13);

  ctx.fillStyle = '#64748b';
  ctx.font = '11px ui-monospace, Consolas, monospace';
  ctx.textAlign = 'left';
  ctx.fillText(String(valid[0].collectTime).slice(5, 16), pad.left, height - 12);
  ctx.textAlign = 'right';
  ctx.fillText(String(valid[valid.length - 1].collectTime).slice(5, 16), pad.left + plotW, height - 12);
}

function drawLimitLine(ctx, left, plotW, y, label) {
  ctx.save();
  ctx.strokeStyle = '#ef4444';
  ctx.lineWidth = 1.2;
  ctx.setLineDash([5, 4]);
  ctx.beginPath();
  ctx.moveTo(left, y);
  ctx.lineTo(left + plotW, y);
  ctx.stroke();
  ctx.setLineDash([]);
  ctx.fillStyle = '#dc2626';
  ctx.font = '10px "Segoe UI", sans-serif';
  ctx.textAlign = 'right';
  ctx.textBaseline = 'bottom';
  ctx.fillText(label, left + plotW - 4, y - 2);
  ctx.restore();
}

/**
 * 2) 水质类别占比环形饼图（宽容器左右排版，窄容器自动上下排版，防止图例裁切）
 */
export function renderCategoryPie(canvas, shares) {
  const { ctx, width, height } = setupCanvas(canvas);
  const list = shares || [];
  const total = list.reduce((sum, s) => sum + (s.count || 0), 0);
  if (total === 0) {
    drawEmpty(ctx, width, height, '暂无已判定记录');
    return;
  }

  const compact = width < 330;
  const radius = compact
    ? Math.min(height * 0.28, width * 0.26, 54)
    : Math.min(height * 0.38, width * 0.22, 74);
  const cx = compact ? width * 0.5 : Math.max(radius + 18, width * 0.27);
  const cy = compact ? radius + 14 : height * 0.52;
  let angle = -Math.PI / 2;

  for (const s of list) {
    if (!s.count) continue;
    const sweep = (s.count / total) * Math.PI * 2;
    ctx.beginPath();
    ctx.moveTo(cx, cy);
    ctx.arc(cx, cy, radius, angle, angle + sweep);
    ctx.closePath();
    ctx.fillStyle = CLASS_COLORS[s.category] || '#94a3b8';
    ctx.fill();
    ctx.strokeStyle = '#ffffff';
    ctx.lineWidth = 1.5;
    ctx.stroke();
    angle += sweep;
  }

  // 环形中空 + 总数
  ctx.beginPath();
  ctx.arc(cx, cy, radius * 0.52, 0, Math.PI * 2);
  ctx.fillStyle = '#ffffff';
  ctx.fill();
  ctx.fillStyle = '#0f172a';
  ctx.font = compact ? 'bold 12px ui-monospace, Consolas, monospace' : 'bold 14px ui-monospace, Consolas, monospace';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(`${total}条`, cx, cy);

  // 图例（窄屏两列置底，宽屏置右）
  ctx.font = '11px "Segoe UI", "Microsoft YaHei", sans-serif';
  ctx.textAlign = 'left';
  if (compact) {
    const startY = cy + radius + 18;
    const colW = (width - 16) / 2;
    list.forEach((s, i) => {
      const col = i % 2;
      const row = Math.floor(i / 2);
      const x = 10 + col * colW;
      const y = startY + row * 20;
      ctx.fillStyle = CLASS_COLORS[s.category] || '#94a3b8';
      ctx.fillRect(x, y - 4, 9, 9);
      ctx.fillStyle = '#334155';
      const pct = ((s.ratio || 0) * 100).toFixed(0);
      ctx.fillText(`${CLASS_LABELS[s.category] || s.category} ${s.count} (${pct}%)`, x + 13, y);
    });
  } else {
    const lx = cx + radius + 22;
    list.forEach((s, i) => {
      const y = 24 + i * 28;
      ctx.fillStyle = CLASS_COLORS[s.category] || '#94a3b8';
      ctx.fillRect(lx, y - 5, 10, 10);
      ctx.fillStyle = '#334155';
      const pct = ((s.ratio || 0) * 100).toFixed(1);
      ctx.fillText(`${CLASS_LABELS[s.category] || s.category}  ${s.count}条 (${pct}%)`, lx + 16, y);
    });
  }
}

/**
 * 3) 超标因子柱状图
 */
export function renderExceedBarChart(canvas, factors) {
  const { ctx, width, height } = setupCanvas(canvas);
  const list = factors || [];
  if (!list.length) {
    drawEmpty(ctx, width, height, '暂无超标因子数据');
    return;
  }
  const maxCount = Math.max(1, ...list.map(f => f.count || 0));
  const pad = { top: 22, right: 16, bottom: 34, left: 36 };
  const plotW = width - pad.left - pad.right;
  const plotH = height - pad.top - pad.bottom;

  ctx.strokeStyle = '#cbd5e1';
  ctx.lineWidth = 1;
  ctx.beginPath();
  ctx.moveTo(pad.left, pad.top);
  ctx.lineTo(pad.left, pad.top + plotH);
  ctx.lineTo(pad.left + plotW, pad.top + plotH);
  ctx.stroke();

  const slotW = plotW / list.length;
  const barW = Math.min(36, slotW * 0.56);

  list.forEach((f, idx) => {
    const count = f.count || 0;
    const h = (count / maxCount) * (plotH - 12);
    const x = pad.left + idx * slotW + (slotW - barW) / 2;
    const y = pad.top + plotH - h;

    ctx.fillStyle = count > 0 ? '#dc2626' : '#cbd5e1';
    ctx.beginPath();
    ctx.roundRect ? ctx.roundRect(x, y, barW, Math.max(2, h), [4, 4, 0, 0]) : ctx.rect(x, y, barW, Math.max(2, h));
    ctx.fill();

    ctx.fillStyle = '#0f172a';
    ctx.font = '11px ui-monospace, Consolas, monospace';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'bottom';
    ctx.fillText(String(count), x + barW / 2, y - 3);

    const meta = INDICATOR_META[f.indicator] || { label: f.indicator };
    ctx.fillStyle = '#475569';
    ctx.font = '11px "Segoe UI", "Microsoft YaHei", sans-serif';
    ctx.textBaseline = 'top';
    ctx.fillText(meta.label, x + barW / 2, pad.top + plotH + 8);
  });
}

/**
 * 4) 站点分布示意图（交互式流域 SVG，按水质类别着色 + 离线标记）
 */
export function renderStationMap(container, stations, selectedCode, onSelect) {
  const list = stations || [];
  const positions = [
    { x: 96, y: 122 },
    { x: 235, y: 62 },
    { x: 375, y: 132 },
    { x: 495, y: 74 },
    { x: 170, y: 158 },
    { x: 315, y: 46 }
  ];

  const nodesMarkup = list.map((s, idx) => {
    const pos = positions[idx % positions.length];
    const cls = s.latestCategory || 'NONE';
    const fill = CLASS_COLORS[cls] || CLASS_COLORS.NONE;
    const isSel = s.stationCode === selectedCode;
    const ring = !s.online
      ? `<circle cx="${pos.x}" cy="${pos.y}" r="18" fill="none" stroke="#dc2626" stroke-width="2" stroke-dasharray="4 3" />`
      : (isSel ? `<circle cx="${pos.x}" cy="${pos.y}" r="17" fill="none" stroke="#0b6bcb" stroke-width="2.5" />` : '');
    const statusTag = s.online ? '' : ' [离线]';
    const title = `${s.stationName || s.stationCode}${statusTag}`;
    const sub = `${s.stationCode} · ${s.waterBodyTypeLabel || ''}`;

    return `
      <g class="map-node" data-code="${escapeHtml(s.stationCode)}" style="cursor:pointer">
        ${ring}
        <circle cx="${pos.x}" cy="${pos.y}" r="12" fill="${fill}" stroke="#ffffff" stroke-width="2.5" />
        <text x="${pos.x}" y="${pos.y + 4}" text-anchor="middle" fill="#ffffff" font-size="9" font-weight="700">${CLASS_LABELS[cls].replace('类', '')}</text>
        <rect x="${pos.x - 62}" y="${pos.y + 16}" width="124" height="29" rx="5" fill="rgba(255,255,255,0.9)" stroke="#dbeafe" stroke-width="1" />
        <text x="${pos.x}" y="${pos.y + 28}" text-anchor="middle" fill="#0f172a" font-size="10.5" font-weight="700">${escapeHtml(title)}</text>
        <text x="${pos.x}" y="${pos.y + 41}" text-anchor="middle" fill="#475569" font-size="9">${escapeHtml(sub)}</text>
      </g>`;
  }).join('');

  container.innerHTML = `
    <svg viewBox="0 0 580 205" role="img" aria-label="流域监测站点分布示意图">
      <defs>
        <linearGradient id="riverGrad" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0%" stop-color="#93c5fd" stop-opacity="0.7" />
          <stop offset="100%" stop-color="#60a5fa" stop-opacity="0.85" />
        </linearGradient>
      </defs>
      <!-- 水系河道与湖泊示意背景 -->
      <path d="M 15 135 C 95 145, 160 80, 245 75 C 330 70, 355 155, 445 115 C 495 92, 535 72, 570 78"
            fill="none" stroke="url(#riverGrad)" stroke-width="22" stroke-linecap="round" />
      <ellipse cx="245" cy="70" rx="52" ry="28" fill="#bfdbfe" opacity="0.65" />
      <ellipse cx="485" cy="80" rx="40" ry="24" fill="#bae6fd" opacity="0.65" />
      <text x="16" y="20" fill="#475569" font-size="10.5" font-weight="600">流域水系监测断面示意图</text>
      ${nodesMarkup}
    </svg>`;

  for (const node of container.querySelectorAll('.map-node')) {
    node.addEventListener('click', () => onSelect(node.dataset.code));
  }
}

function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

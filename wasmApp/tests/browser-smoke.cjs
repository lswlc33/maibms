'use strict';

// Run from the repository root AFTER the assembled static preview is served:
// BASE_URL=http://127.0.0.1:8127 node wasmApp/tests/browser-smoke.cjs
// stdout is the JSON report. Only Playwright screenshot APIs write artifacts.
// Exit: 0=all automatic checks passed, 1=failure, 2=incomplete/manual review needed.
const { chromium } = require(process.env.PLAYWRIGHT_CORE_PATH ||
  'C:/Users/lswlc/AppData/Local/npm-cache/_npx/13ab0715f9f30c2e/node_modules/playwright-core');
const { inflateSync } = require('node:zlib');
const { createHash } = require('node:crypto');
const BASE_URL = process.env.BASE_URL || 'http://127.0.0.1:8127';
const CHROMIUM = process.env.CHROMIUM_PATH ||
  'C:/Users/lswlc/AppData/Local/ms-playwright/chromium-1248/chrome-win64/chrome.exe';
const READY_MS = Number(process.env.READY_TIMEOUT_MS) || 90000;
const OUT = 'build/reports/device-ui-repair';
// SCREENSHOT_FILES=0 retains in-memory PNG/pixel checks without writing artifacts.
const SCREENSHOT_FILES = process.env.SCREENSHOT_FILES !== '0';
const KNOWN_KOTLIN_WASM_DEPRECATION = 'Accessing `memory` via `wasmExports` is deprecated. Use `kotlin.wasm.unsafe.wasmMemory` or update dependencies. Read more: https://kotl.in/vr3szr';
const report = { baseUrl: BASE_URL, startedAt: new Date().toISOString(), checks: [],
  cases: [], artifacts: [], limitations: [
    'Canvas screenshots require human review of Chinese glyphs, clipping and font appearance; CSS document fonts do not prove the Compose font.',
    'Chinese insertText verifies text transfer, not a real operating-system IME composition session.',
    'No Bluetooth chooser, GATT connection, device write or persisted input save is requested.',
    'A route diagnostic is read only after real input; it is never assigned by the test.'
  ] };
const started = Date.now();
function check(id, status, evidence) { report.checks.push({ id, status, evidence }); }
function message(error) { return String(error && error.message || error); }
function digest(bytes) { return createHash('sha256').update(bytes).digest('hex'); }

// Decode browser-returned PNG bytes in memory; no Node filesystem reads/writes.
function pixels(png) {
  if (png.subarray(0, 8).toString('hex') !== '89504e470d0a1a0a') throw Error('Screenshot is not PNG');
  let width, height, channels, depth, interlace;
  const idat = [];
  for (let p = 8; p + 12 <= png.length;) {
    const n = png.readUInt32BE(p), type = png.toString('ascii', p + 4, p + 8);
    const data = png.subarray(p + 8, p + 8 + n);
    if (type === 'IHDR') {
      width = data.readUInt32BE(0); height = data.readUInt32BE(4); depth = data[8];
      channels = data[9] === 6 ? 4 : data[9] === 2 ? 3 : 0; interlace = data[12];
    }
    if (type === 'IDAT') idat.push(data);
    p += n + 12;
  }
  if (depth !== 8 || !channels || interlace) throw Error('Unsupported screenshot PNG format');
  const raw = inflateSync(Buffer.concat(idat)), stride = width * channels;
  const decoded = Buffer.alloc(height * stride);
  const paeth = (a, b, c) => {
    const v = a + b - c, x = Math.abs(v - a), y = Math.abs(v - b), z = Math.abs(v - c);
    return x <= y && x <= z ? a : y <= z ? b : c;
  };
  for (let y = 0; y < height; y++) {
    const filter = raw[y * (stride + 1)];
    if (filter > 4) throw Error('Unsupported PNG row filter');
    for (let x = 0; x < stride; x++) {
      const i = y * stride + x, left = x >= channels ? decoded[i - channels] : 0;
      const up = y ? decoded[i - stride] : 0;
      const corner = y && x >= channels ? decoded[i - stride - channels] : 0;
      const prediction = filter === 1 ? left : filter === 2 ? up : filter === 3
        ? Math.floor((left + up) / 2) : filter === 4 ? paeth(left, up, corner) : 0;
      decoded[i] = (raw[y * (stride + 1) + x + 1] + prediction) & 255;
    }
  }
  const bins = new Map(); let opaque = 0, min = 255, max = 0;
  for (let i = 0; i < decoded.length; i += channels * 3) {
    if (channels === 4 && decoded[i + 3] < 20) continue;
    const r = decoded[i], g = decoded[i + 1], b = decoded[i + 2];
    const key = ((r >> 4) << 8) | ((g >> 4) << 4) | (b >> 4);
    bins.set(key, (bins.get(key) || 0) + 1); opaque++;
    const l = (r + g + b) / 3; min = Math.min(min, l); max = Math.max(max, l);
  }
  const dominant = Math.max(0, ...bins.values()) / Math.max(1, opaque);
  return { width, height, colorBins: bins.size, opaqueSamples: opaque, luminanceRange: max - min,
    dominantFraction: dominant, nonBlank: bins.size > 12 && max - min > 25 && dominant < 0.995, sha256: digest(png) };
}

async function state(page) {
  return page.evaluate(() => {
    const d = globalThis.maibmsWasmDiagnostics || {};
    const root = document.querySelector('#compose-root');
    const rect = root && root.getBoundingClientRect();
    return { ready: document.documentElement.dataset.wasmState, route: d.route, renderer: d.renderer,
      offline: d.offline, gattConnected: d.gattConnected, errors: d.errors || [],
      secure: globalThis.isSecureContext, bluetoothApi: !!navigator.bluetooth, bleProbe: d.bleProbe,
      probeDisabled: document.querySelector('#ble-probe')?.disabled,
      probeTitle: document.querySelector('#ble-probe')?.title,
      preset: document.querySelector('#preset')?.value, status: document.querySelector('#host-status')?.textContent,
      root: rect ? { x: rect.x, y: rect.y, width: rect.width, height: rect.height } : null,
      canvas: Array.from(root?.querySelectorAll('canvas') || [], c => { const b = c.getBoundingClientRect();
        return { width: c.width, height: c.height, cssWidth: b.width, cssHeight: b.height }; }),
      sharedText: root?.innerText || '' };
  });
}
async function canvas(page) {
  const list = page.locator('#compose-root canvas');
  let best = null, area = 0;
  for (let i = 0; i < await list.count(); i++) {
    const node = list.nth(i), b = await node.boundingBox();
    if (b && b.width * b.height > area) { best = node; area = b.width * b.height; }
  }
  if (!best || area < 10000) throw Error('Shared Compose canvas is absent or too small');
  return best;
}
async function shot(page, name, full = false) {
  const path = `${OUT}/wasm-${name}.png`;
  const options = SCREENSHOT_FILES ? { path, type: 'png' } : { type: 'png' };
  const bytes = full ? await page.screenshot(options) : await (await canvas(page)).screenshot(options);
  const result = { path: SCREENSHOT_FILES ? path : `memory:${name}`, ...pixels(bytes),
    scope: full ? 'host-and-shared-app' : 'shared-compose-canvas' };
  report.artifacts.push(result);
  return result;
}
async function ready(page) {
  await page.waitForFunction(() => ['ready', 'error'].includes(document.documentElement.dataset.wasmState), null, { timeout: READY_MS });
  const s = await state(page);
  if (s.ready !== 'ready') throw Error(`Wasm startup failed: ${s.status}`);
  await (await canvas(page)).waitFor({ state: 'visible' });
  await page.waitForTimeout(650); // Allow native COUI entrance/first render to settle before screenshot.
  return state(page);
}
async function semanticText(page) {
  try { return await page.locator('#compose-root').ariaSnapshot({ timeout: 3000 }); }
  catch (e) { return `Accessibility snapshot unavailable: ${message(e)}`; }
}
async function semanticPoint(page, candidate) {
  const geometry = await candidate.evaluate(e => {
    const a11y = e.closest('#cmp_a11y_root');
    if (!a11y) return null;
    const physical = a11y.firstElementChild;
    const logical = physical?.firstElementChild;
    if (!physical || !logical) return null;
    const p = physical.getBoundingClientRect(), l = logical.getBoundingClientRect(), n = e.getBoundingClientRect();
    if (![p.width, p.height, l.width, l.height, n.width, n.height].every(v => v > 0)) return null;
    const scaleX = p.width / l.width, scaleY = p.height / l.height;
    return { x: p.x + (n.x - l.x + n.width / 2) * scaleX,
      y: p.y + (n.y - l.y + n.height / 2) * scaleY, scaleX, scaleY,
      semanticBounds: { x: n.x, y: n.y, width: n.width, height: n.height },
      label: e.getAttribute('aria-label') || e.innerText || '' };
  });
  if (!geometry) return null;
  const b = await (await canvas(page)).boundingBox();
  const viewport = page.viewportSize();
  if (!b || !viewport || geometry.x <= Math.max(0, b.x) || geometry.x >= Math.min(viewport.width, b.x + b.width)
    || geometry.y <= Math.max(0, b.y) || geometry.y >= Math.min(viewport.height, b.y + b.height)) return null;
  return geometry;
}
async function clickText(page, label, exact = true) {
  const root = page.locator('#compose-root');
  // COUI navigation exposes the icon and label together (for example, "设置 设置").
  const escaped = label.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const name = exact ? new RegExp(`^${escaped}(?:\\s+${escaped})?$`) : new RegExp(`^${escaped}(?:\\s|$)`);
  const candidates = [root.getByRole('tab', { name }), root.getByRole('button', { name }),
    root.getByText(label, { exact })];
  for (const group of candidates) for (let i = 0; i < Math.min(await group.count(), 12); i++) {
    const candidate = group.nth(i);
    if (!await candidate.isVisible() || !await candidate.isEnabled()) continue;
    const point = await semanticPoint(page, candidate);
    if (point) {
      // Compose's transparent semantics layer has pointer-events:none and reports logical dp.
      // Map its measured bounds to the physical canvas; dispatch a real browser pointer event.
      await page.mouse.click(point.x, point.y);
      return { method: 'shared-semantic-bounds-pointer', label, ...point };
    }
    try { await candidate.click({ timeout: 1200 }); return { method: 'shared-semantic-target', label }; }
    catch (_) { /* Offscreen rows must be scrolled into view; never dispatch/force a DOM click. */ }
  }
  return null;
}
async function exitCluster(page) {
  const before = await semanticText(page);
  if (!before.includes('退出仪表 ✕')) return { verified: true, method: 'already-card-dashboard' };
  const clicked = await clickText(page, '退出仪表 ✕');
  await page.waitForTimeout(700);
  const after = await semanticText(page), s = await state(page);
  return { verified: !!clicked && /Dashboard/i.test(s.route || '') && !after.includes('退出仪表 ✕')
    && after.includes('设置 设置'), clicked, route: s.route, semantics: after };
}
async function nav(page, label, expected, index, count) {
  const before = await state(page), attempts = [];
  const matches = s => new RegExp(expected, 'i').test(s.route || '');
  if (matches(before)) return { verified: true, method: 'already-on-route', route: before.route };
  // The route and semantics labels can appear before COUI's animated target has nonzero bounds.
  const targetStarted = Date.now();
  let semantic = null;
  while (Date.now() - targetStarted < 3000) {
    semantic = await clickText(page, label);
    if (semantic) break;
    await page.waitForTimeout(100);
  }
  if (semantic) {
    const targetWaitMs = Date.now() - targetStarted, routeStarted = Date.now();
    let after = await state(page);
    while (!matches(after) && Date.now() - routeStarted < 2000) {
      await page.waitForTimeout(100); after = await state(page);
    }
    attempts.push({ ...semantic, targetWaitMs, route: after.route });
    if (matches(after)) return { verified: true, beforeRoute: before.route, ...semantic, targetWaitMs, route: after.route };
  }
  // Use only measured real targets and actual route observations; retain missing coverage on timeout.
  attempts.push({ method: 'measured-semantics-only', index, count });
  return { verified: false, beforeRoute: before.route, expected, attempts };
}
async function scrollAnchors(page) {
  return page.locator('#compose-root [role=button], #compose-root [role=heading], #compose-root [role=textbox]')
    .evaluateAll(nodes => nodes.map(e => {
      const r = e.getBoundingClientRect();
      return { key: `${e.getAttribute('role')}:${(e.getAttribute('aria-label') || e.textContent || '').replace(/\s+/g, ' ').trim()}`,
        y: r.y, x: r.x, width: r.width, height: r.height };
    }).filter(a => a.width > 0 && a.height > 0));
}
async function scroll(page, name) {
  // Route diagnostics update before the animated shared semantics tree has settled.
  await page.waitForTimeout(750);
  const beforeState = await state(page), before = await shot(page, `${name}-before-scroll`);
  const anchors = await scrollAnchors(page);
  const b = await (await canvas(page)).boundingBox(), distance = Math.max(650, b.height * 1.1);
  await page.mouse.move(b.x + b.width / 2, b.y + b.height * 0.55);
  // Sample during the same full wheel journey so continuously animated gauges cannot prove scrolling.
  await page.mouse.wheel(0, 60); await page.waitForTimeout(650);
  const middle = await scrollAnchors(page);
  await page.mouse.wheel(0, distance - 60); await page.waitForTimeout(650);
  const afterState = await state(page), after = await shot(page, `${name}-after-scroll`);
  const sameRoute = beforeState.route === afterState.route;
  const movedAnchors = anchors.flatMap(a => {
    const matches = middle.filter(m => m.key === a.key);
    if (matches.length !== 1 || anchors.filter(x => x.key === a.key).length !== 1) return [];
    const m = matches[0];
    return Math.abs(m.x - a.x) < 3 && m.y < a.y - 4
      ? [{ label: a.key, beforeY: a.y, middleY: m.y, deltaY: m.y - a.y }] : [];
  });
  check(`${name}/scroll-pixels`, sameRoute && before.sha256 !== after.sha256 && movedAnchors.length > 0 ? 'pass' : 'missing',
    { before: before.path, after: after.path, sameRoute, changed: before.sha256 !== after.sha256, movedAnchors, wheelDistance: distance,
      note: 'Pass requires stable shared semantic content to move upward as well as changed canvas pixels; inspect screenshots for reachable tail content.' });
  return { before, after };
}
async function scrollFittedDashboard(page, name) {
  const viewport = page.viewportSize();
  const tail = page.locator('#compose-root').getByText('最高/最低以颜色区分 · 均衡带绿点', { exact: true });
  await page.waitForTimeout(750);
  const count = await tail.count();
  const point = count === 1 ? await semanticPoint(page, tail) : null;
  const bounds = await (await canvas(page)).boundingBox();
  const physical = point ? { top: point.y - point.semanticBounds.height * point.scaleY / 2,
    bottom: point.y + point.semanticBounds.height * point.scaleY / 2,
    left: point.x - point.semanticBounds.width * point.scaleX / 2,
    right: point.x + point.semanticBounds.width * point.scaleX / 2 } : null;
  const fullyVisible = !!physical && physical.top >= bounds.y && physical.bottom <= bounds.y + bounds.height
    && physical.left >= bounds.x && physical.right <= bounds.x + bounds.width;
  const image = await shot(page, `${name}-fits-original-viewport`);
  check(`${name}/fits-original-viewport`, fullyVisible ? 'pass' : 'missing',
    { viewport, tail: '最高/最低以颜色区分 · 均衡带绿点', count, physical, canvas: bounds, screenshot: image.path,
      note: 'The complete final label is visible at the original viewport; lack of movement here is not evidence of broken scrolling.' });
  try {
    await page.setViewportSize({ width: viewport.width, height: 700 });
    await scroll(page, name);
  } finally { await page.setViewportSize(viewport); await page.waitForTimeout(750); }
}
async function findByScrolling(page, label, attempts = 7) {
  for (let n = 0; n < attempts; n++) {
    const clicked = await clickText(page, label, false); if (clicked) {
      await page.waitForTimeout(650); return { ...clicked, scrollAttempts: n };
    }
    const b = await (await canvas(page)).boundingBox();
    await page.mouse.move(b.x + b.width / 2, b.y + b.height * 0.5);
    await page.mouse.wheel(0, 460); await page.waitForTimeout(350);
  }
  return null;
}
async function focusedField(page) {
  return page.evaluate(() => {
    let e = document.activeElement;
    while (e?.shadowRoot?.activeElement) e = e.shadowRoot.activeElement;
    let ancestor = e;
    while (ancestor && !ancestor.closest?.('#compose-root')) ancestor = ancestor.getRootNode()?.host;
    return { tag: e?.tagName || null, role: e?.getAttribute('role') || null, label: e?.getAttribute('aria-label') || null,
      inSharedRoot: !!ancestor, editable: !!e && (e.tagName === 'TEXTAREA' || e.tagName === 'INPUT' || e.isContentEditable),
      value: e && 'value' in e ? e.value : e?.isContentEditable ? e.textContent : null };
  });
}
async function chineseInput(page, name) {
  const opened = await findByScrolling(page, '开发者与诊断');
  const route = (await state(page)).route;
  if (!opened || !/Developer/i.test(route || '')) {
    check(`${name}/shared-chinese-input`, 'missing', { reason: 'Could not verify real Developer navigation; no artificial input is inserted.', opened, route });
    return;
  }
  const root = page.locator('#compose-root');
  const text = '中文输入验证·麻衣电池';
  for (let n = 0; n < 7; n++) {
    const groups = [root.getByLabel('蓝宝匹配码'), root.getByRole('textbox'),
      root.locator('textarea, input:not([type=hidden]), [contenteditable=true]')];
    for (const group of groups) for (let i = 0; i < Math.min(await group.count(), 8); i++) {
      const field = group.nth(i);
      if (!await field.isVisible() || !await field.isEnabled()) continue;
      try {
        const point = await semanticPoint(page, field);
        if (point) await page.mouse.click(point.x, point.y);
        else {
          if (await field.evaluate(e => !!e.closest('#cmp_a11y_root'))) continue;
          await field.click({ timeout: 1500 });
        }
        await page.waitForTimeout(150);
        const focused = await focusedField(page);
        if (!focused.inSharedRoot || !focused.editable) continue;
        await page.keyboard.press('ControlOrMeta+A'); await page.keyboard.insertText(text);
        await page.waitForTimeout(400);
        const observed = await focusedField(page);
        const fieldText = await field.evaluate(e => 'value' in e ? e.value : e.textContent);
        const semantics = await semanticText(page);
        const verified = observed.inSharedRoot && observed.editable && observed.value === text
          && (fieldText === text || semantics.includes(text));
        const screenshot = await shot(page, `${name}-chinese-input`);
        check(`${name}/shared-chinese-input`, verified ? 'pass' : 'missing',
          { opened, route, method: 'real-shared-field-keyboard.insertText', text, point, focused, observed, fieldText, semantics, screenshot: screenshot.path, saved: false });
        // Restore only this focused unsaved local edit; never press a save button.
        await page.keyboard.press('ControlOrMeta+A'); await page.keyboard.insertText(focused.value || '');
        await page.waitForTimeout(150);
        const restored = await focusedField(page);
        check(`${name}/input-restored-unsaved`, restored.inSharedRoot && restored.value === (focused.value || '') ? 'pass' : 'fail',
          { before: focused.value, restored, saveClicked: false });
        return;
      } catch (e) { check(`${name}/input-attempt-${n}-${i}`, 'missing', { error: message(e) }); }
    }
    const b = await (await canvas(page)).boundingBox();
    await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
    await page.mouse.wheel(0, 420); await page.waitForTimeout(350);
  }
  check(`${name}/shared-chinese-input`, 'missing', { reason: 'Real COUI field not exposed/focusable in shared root. Need manual canvas/IME interaction; no host substitute.', route, semantics: await semanticText(page) });
}
async function fonts(page, name) {
  const evidence = await page.evaluate(async () => {
    await document.fonts.ready;
    return { documentFontStatus: document.fonts.status,
      documentFonts: Array.from(document.fonts, f => ({ family: f.family, status: f.status })),
      fontRequests: performance.getEntriesByType('resource').filter(e => /\.(ttf|otf|woff2?)(?:[?#]|$)|font/i.test(e.name))
        .map(e => ({ url: e.name, durationMs: e.duration, transferSize: e.transferSize })) };
  });
  const screenshot = await shot(page, `${name}-font-review`);
  check(`${name}/shared-chinese-font`, 'needs-review', { ...evidence, screenshot: screenshot.path,
    expectedSharedLabels: ['麻衣 BMS', '设置'],
    note: 'This is the real shared canvas. document.fonts/resource success cannot establish Skia Chinese glyph selection; lead must inspect this image.' });
}
function bleCheck(id, s) {
  const supported = s.secure && s.bluetoothApi;
  check(`${id}/ble-capability`, s.probeDisabled === !supported ? 'pass' : 'fail',
    { secure: s.secure, bluetoothApi: s.bluetoothApi, disabled: s.probeDisabled, title: s.probeTitle, chooserClicked: false });
  check(`${id}/offline-no-connection`, s.offline === true && s.gattConnected === false && s.bleProbe === 'idle' ? 'pass' : 'fail', s);
}
async function journey(browser, layout) {
  const context = await browser.newContext({ viewport: layout.viewport, deviceScaleFactor: 1, locale: 'zh-CN', colorScheme: 'light' });
  const page = await context.newPage(); page.setDefaultTimeout(5000);
  const runtime = { pageErrors: [], consoleErrors: [], failedRequests: [], httpErrors: [] };
  const deprecations = [];
  page.on('pageerror', e => runtime.pageErrors.push(message(e)));
  page.on('console', m => {
    if (m.type() !== 'error') return;
    if (m.text() === KNOWN_KOTLIN_WASM_DEPRECATION) deprecations.push({ text: m.text(), location: m.location() });
    else runtime.consoleErrors.push({ text: m.text(), location: m.location() });
  });
  page.on('requestfailed', r => runtime.failedRequests.push({ url: r.url(), error: r.failure()?.errorText }));
  page.on('response', r => { if (r.status() >= 400) runtime.httpErrors.push({ url: r.url(), status: r.status() }); });
  try {
    // Remove the query parameter so the first case verifies the real default ant entry.
    const url = new URL(BASE_URL); url.searchParams.delete('preset');
    await page.goto(url.href, { waitUntil: 'domcontentloaded', timeout: READY_MS });
    for (const preset of ['ant', 'luxing']) {
      const id = `${layout.name}-${preset}`;
      if (preset === 'luxing') {
        await Promise.all([page.waitForURL(u => u.searchParams.get('preset') === 'luxing', { timeout: READY_MS }),
          page.locator('#preset').selectOption('luxing')]);
        await page.waitForLoadState('domcontentloaded');
      }
      const s = await ready(page), semantics = await semanticText(page);
      report.cases.push({ id, viewport: layout.viewport, initial: s, semantics });
      check(`${id}/ready`, s.ready === 'ready' && s.renderer === 'Compose/Wasm' && /Dashboard/i.test(s.route || '')
        && s.errors.length === 0 ? 'pass' : 'fail', s);
      check(`${id}/preset`, s.preset === preset ? 'pass' : 'fail',
        { actual: s.preset, expected: preset, defaultEntry: preset === 'ant', changeMethod: preset === 'luxing' ? 'host preset select with real reload' : 'default URL',
          note: 'Selection/boot is verified; inspect shared screenshot/semantics to confirm Ant 72117 67% or Luxing 6045 85% data.' });
      const image = await shot(page, `${id}-dashboard`);
      check(`${id}/canvas-nonblank`, image.nonBlank ? 'pass' : 'fail', image);
      const expectedPack = preset === 'ant' ? '72117' : '6045';
      const expectedSoc = preset === 'ant' ? '67%' : '85%';
      const sharedContent = `${s.sharedText}\n${semantics}`;
      const hasPresetData = sharedContent.includes(expectedPack) && sharedContent.replace(/\s/g, '').includes(expectedSoc);
      check(`${id}/shared-preset-data`, hasPresetData ? 'pass' : 'needs-review',
        { expectedPack, expectedSoc, sharedSemanticsContainData: hasPresetData, screenshot: image.path,
          note: 'Host select text is excluded. When canvas accessibility omits data, inspect this real shared dashboard image.' });
      await shot(page, `${id}-viewport`, true);
      await fonts(page, id); bleCheck(id, s);
      const cards = await exitCluster(page);
      check(`${id}/card-dashboard`, cards.verified ? 'pass' : 'missing', cards);
      const tabs = preset === 'ant' ? 3 : 2;
      if (preset === 'ant') {
        const config = await nav(page, '配置', 'Config', 1, 3);
        check(`${id}/config-navigation`, config.verified ? 'pass' : 'missing', config);
        if (config.verified) await shot(page, `${id}-config`);
      }
      const settings = await nav(page, '设置', 'Settings', tabs - 1, tabs);
      check(`${id}/settings-navigation`, settings.verified ? 'pass' : 'missing', settings);
      if (settings.verified) {
        await scroll(page, `${id}-settings`);
        if (preset === 'luxing') await chineseInput(page, id);
      } else if (preset === 'luxing') {
        check(`${id}/shared-chinese-input`, 'missing', { reason: 'Settings navigation failed; no verified shared input path.' });
      }
      // Real browser back handles pushed pages before returning to a root tab.
      if (/Developer/i.test((await state(page)).route || '')) {
        const beforeBack = await state(page);
        await page.goBack(); await page.waitForTimeout(650);
        const afterBack = await state(page);
        check(`${id}/browser-back`, /Settings/i.test(afterBack.route || '') ? 'pass' : 'missing',
          { beforeRoute: beforeBack.route, route: afterBack.route, method: 'page.goBack' });
      }
      const dashboard = await nav(page, '麻衣 BMS', 'Dashboard', 0, tabs);
      check(`${id}/dashboard-navigation`, dashboard.verified ? 'pass' : 'missing', dashboard);
      if (dashboard.verified) {
        if (layout.name === 'desktop' && preset === 'luxing') await scrollFittedDashboard(page, `${id}-dashboard`);
        else await scroll(page, `${id}-dashboard`);
      }
      const final = await state(page); bleCheck(`${id}-final`, final);
      check(`${id}/host-errors`, final.errors.length === 0 ? 'pass' : 'fail', final.errors);
    }
  } catch (e) {
    check(`${layout.name}/journey`, 'fail', { error: message(e), stack: e?.stack });
    try { await shot(page, `${layout.name}-failure`, true); } catch (_) {}
  } finally {
    check(`${layout.name}/upstream-deprecations`, 'pass', { exactAllowlistedMessage: KNOWN_KOTLIN_WASM_DEPRECATION,
      observed: deprecations, note: 'Kotlin/Wasm reports an upstream dependency accessing the deprecated wasmExports.memory bridge. Only this exact console string is classified here; page exceptions, other console errors and network failures remain fatal.' });
    check(`${layout.name}/runtime-errors`, Object.values(runtime).every(a => a.length === 0) ? 'pass' : 'fail', runtime);
    await context.close();
  }
}
async function unsupportedBle() {
  // Browser feature flag, no page patching or simulated navigator/diagnostic values.
  const browser = await chromium.launch({ executablePath: CHROMIUM, headless: true, args: ['--disable-blink-features=WebBluetooth'] });
  try {
    const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
    await page.goto(BASE_URL, { waitUntil: 'domcontentloaded', timeout: READY_MS }); await ready(page);
    const s = await state(page);
    if (s.bluetoothApi) check('unsupported-ble/coverage', 'missing', { reason: 'Browser feature flag did not remove the API; unsupported branch not proven.', state: s });
    else bleCheck('unsupported-ble', s);
    await shot(page, 'unsupported-ble', true);
  } catch (e) { check('unsupported-ble/coverage', 'fail', { error: message(e) }); }
  finally { await browser.close(); }
}
module.exports = { chromium, CHROMIUM, ready, state, semanticPoint, clickText, exitCluster, nav, scroll, chineseInput, focusedField, report };
if (require.main === module) (async () => {
  let browser;
  try {
    browser = await chromium.launch({ executablePath: CHROMIUM, headless: true });
    for (const layout of [{ name: 'desktop', viewport: { width: 1365, height: 1000 } },
      { name: 'mobile', viewport: { width: 390, height: 844 } }]) await journey(browser, layout);
    await browser.close(); browser = null;
    await unsupportedBle();
  } catch (e) { check('runner', 'fail', { error: message(e), stack: e?.stack }); }
  finally {
    if (browser) await browser.close().catch(() => {});
    report.finishedAt = new Date().toISOString(); report.durationMs = Date.now() - started;
    report.counts = report.checks.reduce((a, c) => { a[c.status] = (a[c.status] || 0) + 1; return a; }, {});
    report.status = report.counts.fail ? 'fail' : report.counts.missing || report.counts['needs-review'] ? 'incomplete' : 'pass';
    process.stdout.write(JSON.stringify(report, null, 2) + '\n');
    process.exitCode = report.status === 'fail' ? 1 : report.status === 'incomplete' ? 2 : 0;
  }
})();

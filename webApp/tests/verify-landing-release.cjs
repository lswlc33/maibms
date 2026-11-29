#!/usr/bin/env node
'use strict';

/**
 * Black-box tests of the actual landing page, never extracted HTML or functions.
 *   node webApp/tests/verify-landing-release.cjs [--case substring] [--screenshots]
 * The supplied Playwright installation and Chromium are used without installing
 * dependencies. Only Playwright screenshots write files; the report is JSON stdout.
 * Init scripts seed obsolete browser cache and instrument the network capability.
 * No business variables, render functions, DOM state, or application routes are set.
 */
const assert = require('node:assert/strict');
const path = require('node:path');
const { performance } = require('node:perf_hooks');

const PLAYWRIGHT = process.env.PLAYWRIGHT_CORE_PATH ||
  'C:/Users/lswlc/AppData/Local/npm-cache/_npx/13ab0715f9f30c2e/node_modules/playwright-core';
const CHROMIUM = process.env.CHROMIUM_PATH ||
  'C:/Users/lswlc/AppData/Local/ms-playwright/chromium-1248/chrome-win64/chrome.exe';
const PAGE_URL = 'file:///E:/AI_Program/ant_bms_open/docs/index.html';
const API_ROUTE = 'https://api.github.com/repos/lswlc33/maibms/releases?**';
const RELEASES_URL = 'https://github.com/lswlc33/maibms/releases';
const REPORT_DIR = path.resolve(__dirname, '../../build/reports/device-ui-repair');
const BASE_TIME = Date.parse('2026-11-29T08:00:00Z');
const args = process.argv.slice(2);
let filter = '', screenshots = false;
for (let i = 0; i < args.length; i++) {
  if (args[i] === '--case' && args[i + 1]) filter = args[++i].toLowerCase();
  else if (args[i] === '--screenshots') screenshots = true;
  else throw new Error('Usage: node verify-landing-release.cjs [--case substring] [--screenshots]');
}

function release(version, beta, options = {}) {
  const tag = 'v' + version;
  const asset = (extension) => {
    const name = 'maibms-' + version + (extension === 'ipa' ? '-unsigned.ipa' : '.apk');
    return { name, size: extension === 'ipa' ? 22000123 : 17000456,
      browser_download_url: RELEASES_URL + '/download/' + tag + '/' + name };
  };
  return { id: Number(version.replace(/\D/g, '')) || 1, tag_name: tag,
    name: 'MAI BMS ' + version, prerelease: beta, draft: Boolean(options.draft),
    published_at: options.publishedAt || '2026-11-29T07:00:00Z',
    html_url: RELEASES_URL + '/tag/' + tag,
    assets: [...(options.apk === false ? [] : [asset('apk')]),
      ...(options.ipa === false ? [] : [asset('ipa')])] };
}
const STABLE = release('8.4.1', false);
const BETA = release('8.5.0-beta.9', true);
const NEXT_STABLE = release('9.2.3', false);
const NEXT_BETA = release('9.3.0-beta.12', true);
const FULL = [BETA, STABLE];
const NEXT = [NEXT_BETA, NEXT_STABLE];
const OLD_CACHE = {
  stable: { tag: 'v0.0.1-cache-stable', ver: '0.0.1-cache-stable',
    apk: 'maibms-0.0.1-cache-stable.apk', ipa: 'maibms-0.0.1-cache-stable-unsigned.ipa',
    apkSize: 1, ipaSize: 1 },
  beta: { tag: 'v0.0.2-cache-beta', ver: '0.0.2-cache-beta',
    apk: 'maibms-0.0.2-cache-beta.apk', ipa: 'maibms-0.0.2-cache-beta-unsigned.ipa',
    apkSize: 1, ipaSize: 1 },
  ipaFallback: { tag: 'v0.0.2-cache-beta', asset: 'maibms-0.0.2-cache-beta-unsigned.ipa', size: 1 }
};
const assetUrl = (rel, extension) => rel.assets.find(a => a.name.endsWith('.' + extension))?.browser_download_url;
const delay = ms => new Promise(resolve => setTimeout(resolve, ms));
const deferred = () => { let resolve; const promise = new Promise(r => { resolve = r; }); return { promise, resolve }; };
async function eventually(check, message, timeout = 4500) {
  const until = performance.now() + timeout;
  let last;
  do {
    try { last = await check(); if (last) return last; } catch (error) { last = error.message; }
    await delay(35);
  } while (performance.now() < until);
  throw new Error(message + (last ? ': ' + String(last) : ''));
}

async function harness(browser, options = {}) {
  const context = await browser.newContext({ viewport: { width: 1280, height: 960 },
    permissions: ['clipboard-read', 'clipboard-write'] });
  const page = await context.newPage();
  page.setDefaultTimeout(4500);
  page.setDefaultNavigationTimeout(12000);
  // Playwright's browser clock exercises real timeout/refocus handlers, not app state.
  await page.clock.install({ time: BASE_TIME });
  const h = { context, page, requests: [], dialogs: [], pageErrors: [], observations: [], closed: false };
  page.on('pageerror', error => h.pageErrors.push(error.message));
  page.on('dialog', async dialog => {
    h.dialogs.push({ type: dialog.type(), message: dialog.message(), value: dialog.defaultValue() });
    await dialog.dismiss().catch(() => {});
  });
  await page.addInitScript(({ cache, cacheTime, noFetch, noAbortController, deferClipboard }) => {
    // The cache deliberately looks usable. It must never authorize a download.
    localStorage.setItem('mai-releases', JSON.stringify(cache));
    localStorage.setItem('mai-releases:ts', String(cacheTime));
    const probe = window.__landingReleaseNetworkProbe = { active: 0, peak: 0, calls: [] };
    if (noAbortController) window.AbortController = undefined;
    if (deferClipboard) {
      // Fault only the native browser capability; the page's copy handler is untouched.
      const nativeClipboard = navigator.clipboard;
      if (!nativeClipboard || typeof nativeClipboard.writeText !== 'function') {
        throw new Error('Native clipboard.writeText is required by the deferred capability fixture');
      }
      const copyProbe = window.__landingReleaseClipboardProbe = {
        nativeAvailable: true, calls: [], pending: []
      };
      Object.defineProperty(nativeClipboard, 'writeText', { configurable: true, value(value) {
        const call = { value: String(value), outcome: 'pending' };
        let resolve, reject;
        const promise = new Promise((ok, fail) => { resolve = ok; reject = fail; });
        copyProbe.calls.push(call);
        copyProbe.pending.push({ resolve, reject });
        return promise;
      } });
    }
    const originalFetch = window.fetch;
    if (noFetch) { window.fetch = undefined; return; } // Browser capability fault fixture.
    if (!originalFetch) return;
    window.fetch = function (input, init) {
      const url = typeof input === 'string' ? input : input.url;
      if (!/^https:\/\/api\.github\.com\/repos\/lswlc33\/maibms\/releases(?:\?|$)/.test(url)) {
        return originalFetch.apply(this, arguments);
      }
      const call = { url, cache: (init && init.cache) || null, startedAt: Date.now(), endedAt: null,
        status: null, error: null };
      probe.calls.push(call);
      probe.active++;
      probe.peak = Math.max(probe.peak, probe.active);
      let result;
      try { result = originalFetch.apply(this, arguments); }
      catch (error) { probe.active--; call.endedAt = Date.now(); call.error = String(error); throw error; }
      return result.then(response => { call.status = response.status; return response; }, error => {
        call.error = String(error); throw error;
      }).finally(() => { probe.active--; call.endedAt = Date.now(); });
    };
  }, { cache: OLD_CACHE, cacheTime: BASE_TIME - (options.cacheAge || 0), noFetch: Boolean(options.noFetch),
    noAbortController: Boolean(options.noAbortController), deferClipboard: Boolean(options.deferClipboard) });
  await page.route(API_ROUTE, async route => {
    const gate = deferred(), done = deferred();
    const request = { url: route.request().url(), arrivedAt: performance.now(), gate, done,
      released: false, response: null, routeError: null };
    h.requests.push(request);
    const action = await gate.promise;
    try {
      if (action.abort) await route.abort(action.abort);
      else await route.fulfill({ status: action.status || 200, contentType: 'application/json',
        headers: { 'access-control-allow-origin': '*', 'cache-control': 'no-store' },
        body: action.raw === undefined ? JSON.stringify(action.payload) : action.raw });
    } catch (error) { request.routeError = error.message; }
    finally { done.resolve(); }
  });
  h.go = async () => {
    await page.goto(PAGE_URL, { waitUntil: 'domcontentloaded' });
    await page.locator('#download').waitFor({ state: 'visible' });
    assert.equal(page.url(), PAGE_URL, 'The actual file page must be loaded');
  };
  h.close = async () => {
    h.closed = true;
    for (const request of h.requests) {
      if (!request.released) { request.released = true; request.gate.resolve({ abort: 'aborted' }); }
    }
    await context.close();
  };
  return h;
}

async function waitRequest(h, count) {
  await eventually(() => h.requests.length >= count, 'Expected API request #' + count);
  requestContract(h, count - 1);
  return h.requests[count - 1];
}
function requestContract(h, index) {
  const url = new URL(h.requests[index].url);
  assert.equal(url.origin + url.pathname, 'https://api.github.com/repos/lswlc33/maibms/releases');
  assert.ok([...url.searchParams].some(([key, value]) => key !== 'per_page' && value.length > 0),
    'Every release check needs a nonempty query nonce');
  assert.ok(h.requests.slice(0, index).every(r => r.url !== url.href),
    'A new check must use a new query nonce');
}
async function respond(h, index, payload, extra = {}) {
  const request = await waitRequest(h, index + 1);
  assert.equal(request.released, false, 'Each deferred API response is released only once');
  request.released = true;
  request.response = extra.abort ? 'network-abort' : (extra.raw === undefined ? (extra.status || 200) : 'raw-json');
  request.gate.resolve({ payload, ...extra });
  await request.done.promise;
}
async function probe(h) {
  return h.page.evaluate(() => window.__landingReleaseNetworkProbe);
}
async function snapshot(h) {
  return h.page.evaluate(() => {
    const card = id => { const el = document.querySelector(id); return {
      href: el.getAttribute('href'), disabled: el.getAttribute('aria-disabled'), text: el.innerText }; };
    return { state: document.querySelector('#download').getAttribute('data-release-state'),
      apk: card('#cardApk'), ipa: card('#cardIpa'),
      copyDisabled: document.querySelector('#copyBtn').disabled,
      info: document.querySelector('#verInfo').innerText,
      selectedChannel: document.querySelector('#verSeg button.on')?.getAttribute('data-ver') || null,
      selectedNode: document.querySelector('#chips .chip.on')?.innerText || null };
  });
}
async function stateIs(h, expected) {
  await h.page.waitForFunction(value => document.querySelector('#download')?.getAttribute('data-release-state') === value,
    expected);
  const s = await snapshot(h);
  assert.equal(s.state, expected);
  return s;
}
function disabledCard(card, label) {
  assert.equal(card.href, null, label + ' must remove its href attribute entirely');
  assert.equal(card.disabled, 'true', label + ' must expose aria-disabled=true');
}
async function locked(h, expected = 'checking') {
  const s = await stateIs(h, expected);
  disabledCard(s.apk, 'APK');
  disabledCard(s.ipa, 'IPA');
  assert.equal(s.copyDisabled, true, 'Copy must be a disabled native button');
  return s;
}
async function enabled(h, rel, expected = {}) {
  const s = await stateIs(h, 'ready');
  for (const [extension, card] of [['apk', s.apk], ['ipa', s.ipa]]) {
    const wanted = Object.hasOwn(expected, extension) ? expected[extension] : assetUrl(rel, extension);
    if (!wanted) disabledCard(card, extension.toUpperCase());
    else {
      assert.ok(card.href && card.href.endsWith(wanted), extension + ' must identify the API-confirmed asset');
      assert.notEqual(card.disabled, 'true', extension + ' must be enabled after confirmation');
      assert.ok(!card.href.includes('cache-'), 'Cached assets must not become live links');
    }
  }
  assert.equal(s.copyDisabled, !assetUrl(rel, 'apk'), 'Copy availability follows only the selected APK');
  return s;
}
async function choose(h, channel) {
  await h.page.locator('#verSeg button[data-ver="' + channel + '"]').click();
  const info = await h.page.locator('#verInfo').innerText();
  assert.match(info, channel === 'beta' ? /测试版/ : /正式版/, 'Version text follows the clicked channel');
}
async function official(h) {
  const chip = h.page.locator('#chips .chip').filter({ hasText: /官方/ });
  assert.equal(await chip.count(), 1, 'There must be one official download node');
  await chip.click();
}
async function allNodesLocked(h, state) {
  const chips = h.page.locator('#chips .chip');
  assert.ok(await chips.count() >= 2, 'Exercise at least one mirror and the official node');
  for (let i = 0; i < await chips.count(); i++) {
    await chips.nth(i).click();
    await locked(h, state);
  }
}
async function errorUi(h) {
  await locked(h, 'error');
  const refresh = h.page.locator('#refreshBtn');
  assert.ok(await refresh.isVisible(), 'Failure must offer a visible retry control');
  assert.ok(await refresh.isEnabled(), 'Failure retry must be actionable');
  assert.match(await refresh.innerText(), /重试|重新|检查|刷新/);
  const releases = h.page.locator('#download a[href="' + RELEASES_URL + '"]');
  assert.ok(await releases.count() > 0, 'Failure must retain an official Releases escape route');
  assert.ok(await releases.first().isVisible(), 'Official Releases link must be visible');
}
async function retry(h, requestCount) {
  await h.page.locator('#refreshBtn').click();
  await waitRequest(h, requestCount);
  await locked(h);
}
async function seedClipboard(h) {
  const sentinel = 'landing-release-disabled-' + Math.random().toString(36).slice(2);
  try {
    await h.page.evaluate(async value => { await navigator.clipboard.writeText(value); }, sentinel);
    return sentinel;
  } catch (_) { return null; }
}
async function clipboard(h) {
  try { return await h.page.evaluate(() => navigator.clipboard.readText()); }
  catch (_) { return null; }
}
async function blockedCopy(h) {
  assert.equal(await h.page.locator('#copyBtn').isDisabled(), true);
  const before = await seedClipboard(h), prompts = h.dialogs.length;
  await h.page.locator('#copyBtn').scrollIntoViewIfNeeded();
  const box = await h.page.locator('#copyBtn').boundingBox();
  assert.ok(box, 'Disabled copy is visible');
  // A physical pointer action respects native disabled semantics; no forced event.
  await h.page.mouse.click(box.x + box.width / 2, box.y + box.height / 2);
  await delay(80);
  assert.equal(h.dialogs.length, prompts, 'Disabled copy must not open a URL prompt');
  if (before !== null) assert.equal(await clipboard(h), before, 'Disabled copy must not alter the clipboard');
}
async function copied(h, expected) {
  assert.equal(await h.page.locator('#copyBtn').isEnabled(), true);
  await seedClipboard(h);
  const prompts = h.dialogs.length;
  await h.page.locator('#copyBtn').click();
  const actual = await eventually(async () => {
    const dialog = h.dialogs.slice(prompts).find(item => item.type === 'prompt');
    if (dialog) return dialog.value;
    const value = await clipboard(h);
    return value === expected ? value : false;
  }, 'Copy must produce the selected channel and node URL');
  assert.equal(actual, expected);
  h.observations.push({ copied: actual, mechanism: h.dialogs.length > prompts ? 'native-prompt' : 'native-clipboard' });
}
async function burst(h) {
  // Dispatch browser lifecycle events only; application state stays inaccessible.
  await h.page.evaluate(() => {
    for (let i = 0; i < 4; i++) {
      window.dispatchEvent(new Event('focus'));
      document.dispatchEvent(new Event('visibilitychange'));
      window.dispatchEvent(new Event('pageshow'));
    }
  });
}
async function noNewRequests(h, count) {
  await delay(250);
  assert.equal(h.requests.length, count, 'Repeated events/selections must not launch concurrent checks');
  const p = await probe(h);
  assert.ok(p.peak <= 1, 'Native fetch observation proves at most one check in flight');
}

const cases = [];
function test(name, run, options = {}) { cases.push({ name, run, options }); }

test('01-delayed-initial-check-ignores-warm-cache', async h => {
  await waitRequest(h, 1);
  await locked(h);
  await blockedCopy(h);
  const start = performance.now();
  await delay(650); // Real delay: the pending request must not authorize stale assets.
  await locked(h);
  assert.ok(performance.now() - start >= 600);
  await noNewRequests(h, 1);
  await respond(h, 0, FULL);
  const s = await enabled(h, STABLE);
  assert.match(s.info, /8\.4\.1/);
  await copied(h, s.apk.href); // The selected mirror must copy the same current asset.
  await official(h);
  assert.equal((await snapshot(h)).apk.href, assetUrl(STABLE, 'apk'));
  await copied(h, assetUrl(STABLE, 'apk'));
  h.observations.push({ realDeferredMs: Math.round(performance.now() - start) });
});

test('02-channel-and-node-clicks-cannot-bypass-pending-check', async h => {
  await waitRequest(h, 1);
  await choose(h, 'beta');
  await allNodesLocked(h, 'checking');
  await choose(h, 'stable'); await locked(h);
  await choose(h, 'beta'); await blockedCopy(h);
  await noNewRequests(h, 1);
  await respond(h, 0, FULL);
  await official(h);
  const s = await enabled(h, BETA);
  assert.equal(s.apk.href, assetUrl(BETA, 'apk'));
  assert.match(s.info, /8\.5\.0-beta\.9/);
  await copied(h, assetUrl(BETA, 'apk'));
}, { cacheAge: 48 * 60 * 60 * 1000 });

test('03-http-error-remains-disabled-and-real-retry-recovers', async h => {
  await respond(h, 0, { message: 'controlled-unavailable' }, { status: 503 });
  await errorUi(h);
  await choose(h, 'beta');
  await allNodesLocked(h, 'error');
  await blockedCopy(h);
  await retry(h, 2);
  await delay(250); await locked(h);
  await respond(h, 1, FULL);
  await official(h); await enabled(h, BETA);
  await copied(h, assetUrl(BETA, 'apk'));
});

test('04-network-failure-recovers-without-cached-links', async h => {
  await respond(h, 0, null, { abort: 'failed' });
  await errorUi(h);
  await retry(h, 2);
  await respond(h, 1, NEXT);
  await official(h); await enabled(h, NEXT_STABLE);
  await copied(h, assetUrl(NEXT_STABLE, 'apk'));
});

test('05-bad-json-invalid-shape-and-empty-list-need-successful-retry', async h => {
  await respond(h, 0, null, { raw: '{broken-json' });
  await errorUi(h);
  await retry(h, 2);
  await respond(h, 1, { message: 'not-a-release-list' });
  await errorUi(h);
  await retry(h, 3);
  await respond(h, 2, [null]); // Invalid release entries are errors, not an empty success.
  await errorUi(h);
  await retry(h, 4);
  await respond(h, 3, []);
  await locked(h, 'ready'); // A valid empty API list confirms that neither channel exists.
  await blockedCopy(h);
  await retry(h, 5);
  await respond(h, 4, FULL);
  await enabled(h, STABLE);
});

test('06-no-fetch-capability-never-enables-fallback', async h => {
  await errorUi(h);
  assert.equal(h.requests.length, 0);
  await choose(h, 'beta'); await allNodesLocked(h, 'error');
  await h.page.locator('#refreshBtn').click();
  await errorUi(h); await blockedCopy(h);
  assert.equal(h.requests.length, 0);
  assert.equal((await probe(h)).calls.length, 0);
}, { noFetch: true });

test('07-timeout-stays-locked-ignores-late-response-and-recovers', async h => {
  await waitRequest(h, 1);
  await locked(h);
  await h.page.clock.fastForward(16000);
  await errorUi(h);
  await eventually(async () => (await probe(h)).active === 0, 'Timed out native fetch must finish');
  await respond(h, 0, FULL); // A cancelled/late response must not resurrect a link.
  await delay(100); await locked(h, 'error');
  await retry(h, 2);
  await respond(h, 1, NEXT);
  await official(h); await enabled(h, NEXT_STABLE);
  await copied(h, assetUrl(NEXT_STABLE, 'apk'));
});

test('08-explicit-refresh-removes-previous-success-until-new-response', async h => {
  await respond(h, 0, FULL); await enabled(h, STABLE);
  await retry(h, 2);
  await choose(h, 'beta'); await allNodesLocked(h, 'checking');
  await blockedCopy(h);
  await delay(350); await locked(h);
  await respond(h, 1, NEXT);
  await official(h); await enabled(h, NEXT_BETA);
  await copied(h, assetUrl(NEXT_BETA, 'apk'));
});

test('09-lifecycle-event-bursts-keep-native-fetch-single-flight', async h => {
  await waitRequest(h, 1); await burst(h); await noNewRequests(h, 1);
  await respond(h, 0, FULL); await enabled(h, STABLE);
  await h.page.clock.fastForward(6 * 60 * 1000);
  await burst(h); await waitRequest(h, 2); await locked(h);
  await burst(h); await noNewRequests(h, 2);
  await respond(h, 1, NEXT); await enabled(h, NEXT_STABLE);
  await burst(h); await noNewRequests(h, 2);
});

test('10-missing-channels-discard-cache-and-previous-live-data', async h => {
  await respond(h, 0, FULL); await enabled(h, STABLE);
  await retry(h, 2); await respond(h, 1, [NEXT_STABLE]);
  await choose(h, 'beta'); await locked(h, 'ready'); await blockedCopy(h);
  await official(h); await locked(h, 'ready');
  await choose(h, 'stable'); await enabled(h, NEXT_STABLE);
  await retry(h, 3); await respond(h, 2, [NEXT_BETA]);
  await locked(h, 'ready'); await blockedCopy(h);
  await choose(h, 'beta'); await enabled(h, NEXT_BETA);
  await copied(h, assetUrl(NEXT_BETA, 'apk'));
});

test('11-missing-selected-apk-cannot-copy-other-channel', async h => {
  const betaIpaOnly = release('8.6.0-beta.3', true, { apk: false });
  await respond(h, 0, [betaIpaOnly, BETA, STABLE]); await enabled(h, STABLE);
  await choose(h, 'beta'); await official(h);
  const s = await enabled(h, betaIpaOnly);
  assert.equal(s.ipa.href, assetUrl(betaIpaOnly, 'ipa'));
  await blockedCopy(h);
  await choose(h, 'stable'); await enabled(h, STABLE);
  await copied(h, assetUrl(STABLE, 'apk'));
});

test('12-ipa-fallback-needs-current-api-proof-and-beta-never-inherits-old-ipa', async h => {
  const stableNoIpa = release('8.7.0', false, { ipa: false });
  const betaNoIpa = release('8.8.0-beta.10', true, { ipa: false });
  const olderBeta = release('8.8.0-beta.8', true,
    { publishedAt: '2026-11-28T07:00:00Z' });
  await respond(h, 0, [BETA, stableNoIpa, STABLE]); await official(h);
  const first = await enabled(h, stableNoIpa, { ipa: assetUrl(BETA, 'ipa') });
  assert.equal(first.ipa.href, assetUrl(BETA, 'ipa'));
  assert.match(first.ipa.text, /测试版/, 'Formal-channel IPA must disclose its beta source');
  assert.ok(first.ipa.text.includes('8.5.0-beta.9'), 'IPA provenance identifies its actual beta asset/version');
  await retry(h, 2);
  await respond(h, 1, [betaNoIpa, stableNoIpa, olderBeta, STABLE]);
  await choose(h, 'beta');
  const missing = await enabled(h, betaNoIpa);
  disabledCard(missing.ipa, 'Latest beta IPA');
  await copied(h, assetUrl(betaNoIpa, 'apk'));
  await choose(h, 'stable');
  const withOlder = await enabled(h, stableNoIpa);
  disabledCard(withOlder.ipa, 'Stable IPA when latest beta has no IPA');
  // Older beta/stable IPA assets exist in this response and still cannot be used.
  await retry(h, 3); await respond(h, 2, [betaNoIpa, stableNoIpa]);
  await enabled(h, stableNoIpa);
  await choose(h, 'beta'); await enabled(h, betaNoIpa);
});

async function pendingClipboard(h, count, expectedUrl) {
  const observed = await eventually(async () => {
    return h.page.evaluate(expected => {
      const capability = window.__landingReleaseClipboardProbe;
      return capability && capability.calls.length >= expected
        ? { nativeAvailable: capability.nativeAvailable, calls: capability.calls } : null;
    }, count);
  }, 'The real copy click must call native clipboard.writeText #' + count);
  assert.equal(observed.nativeAvailable, true);
  assert.equal(observed.calls.length, count, 'Only the actual copy click may use the deferred capability');
  assert.equal(observed.calls[count - 1].value, expectedUrl);
  assert.equal(observed.calls[count - 1].outcome, 'pending');
}
async function finishClipboard(h, index, outcome) {
  await h.page.evaluate(({ callIndex, result }) => {
    const capability = window.__landingReleaseClipboardProbe;
    const call = capability.calls[callIndex];
    const pending = capability.pending[callIndex];
    if (!call || !pending || call.outcome !== 'pending') throw new Error('Clipboard fixture already settled');
    call.outcome = result;
    if (result === 'reject') pending.reject(new DOMException('Controlled delayed clipboard rejection', 'NotAllowedError'));
    else pending.resolve();
  }, { callIndex: index, result: outcome });
}

test('13-pending-clipboard-reject-and-resolve-cannot-publish-stale-copy-result', async h => {
  await respond(h, 0, FULL); await official(h); await enabled(h, STABLE);
  let current = STABLE;
  for (const [index, outcome] of ['reject', 'resolve'].entries()) {
    const oldUrl = assetUrl(current, 'apk');
    const dialogsBefore = h.dialogs.length;
    assert.equal(await h.page.locator('#copyBtn').isEnabled(), true);
    await h.page.locator('#copyBtn').click(); // The production handler creates the pending Promise.
    await pendingClipboard(h, index + 1, oldUrl);
    await retry(h, index + 2);
    assert.doesNotMatch(await h.page.locator('#copyBtn').innerText(), /已复制/);
    await finishClipboard(h, index, outcome);
    await delay(150); // Let the actual rejection/success continuation run while API stays deferred.
    await locked(h);
    const checkingLabel = await h.page.locator('#copyBtn').innerText();
    assert.doesNotMatch(checkingLabel, /已复制/, 'A late clipboard ' + outcome + ' must not acknowledge an old URL');
    assert.equal(h.dialogs.length, dialogsBefore, 'A late clipboard rejection must not prompt an old URL');
    await respond(h, index + 1, NEXT);
    current = NEXT_STABLE;
    await enabled(h, current);
    assert.doesNotMatch(await h.page.locator('#copyBtn').innerText(), /已复制/,
      'Re-enabling a current download must not reveal a stale copy acknowledgement');
    h.observations.push({ staleClipboardOutcome: outcome, staleUrl: oldUrl,
      checkingLabel, promptCountBefore: dialogsBefore, promptCountAfter: h.dialogs.length });
  }
  // The same capability can still complete a new, current copy after both stale outcomes.
  await h.page.locator('#copyBtn').click();
  await pendingClipboard(h, 3, assetUrl(NEXT_STABLE, 'apk'));
  await finishClipboard(h, 2, 'resolve');
  await eventually(async () => /已复制/.test(await h.page.locator('#copyBtn').innerText()),
    'A fresh ready-state clipboard success must still acknowledge the current URL');
  assert.equal(h.dialogs.length, 0);
}, { deferClipboard: true });

test('14-without-abortcontroller-timeout-ignores-late-data-and-retry-recovers', async h => {
  assert.equal(await h.page.evaluate(() => typeof window.AbortController), 'undefined');
  await waitRequest(h, 1); await locked(h);
  await h.page.clock.fastForward(16000);
  await errorUi(h);
  const timedOut = await probe(h);
  assert.equal(timedOut.active, 1, 'Without AbortController the timed-out native request is still pending');
  assert.equal(timedOut.calls[0].endedAt, null);
  await respond(h, 0, FULL); // Release old transport BEFORE retry: no false physical-fetch peak=2.
  await eventually(async () => (await probe(h)).active === 0, 'The late old transport must finish first');
  await delay(100); await locked(h, 'error');
  assert.equal(h.requests.length, 1, 'Late old success must not start a second check or enable stale data');
  await retry(h, 2);
  await respond(h, 1, NEXT);
  await official(h); await enabled(h, NEXT_STABLE);
  await copied(h, assetUrl(NEXT_STABLE, 'apk'));
  assert.equal((await probe(h)).peak, 1);
  h.observations.push({ capability: 'no-AbortController', timeoutActiveFetches: timedOut.active,
    lateResponseState: 'error', releasedBeforeRetry: true });
}, { noAbortController: true });

(async () => {
  const report = { suite: 'landing-release-black-box', page: PAGE_URL,
    startedAt: new Date().toISOString(), playwright: PLAYWRIGHT, chromium: CHROMIUM,
    cases: [], passed: 0, failed: 0 };
  const started = performance.now();
  let browser;
  try {
    const selected = cases.filter(item => !filter || item.name.toLowerCase().includes(filter));
    assert.ok(selected.length, 'No test case matches --case ' + filter);
    const { chromium } = require(PLAYWRIGHT);
    browser = await chromium.launch({ executablePath: CHROMIUM, headless: true });
    report.browserVersion = browser.version();
    for (const item of selected) {
      const entry = { name: item.name, status: 'running' };
      const since = performance.now();
      let h;
      try {
        h = await harness(browser, item.options);
        await h.go();
        await item.run(h);
        assert.deepEqual(h.pageErrors, [], 'The actual page must not throw unhandled JS errors');
        const observed = await probe(h);
        assert.ok(observed.peak <= 1, 'All scenarios retain one native API fetch in flight');
        entry.status = 'passed';
        report.passed++;
      } catch (error) {
        entry.status = 'failed';
        entry.error = { message: error.message, stack: String(error.stack).split('\n').slice(0, 9) };
        report.failed++;
      } finally {
        if (h) {
          entry.final = await snapshot(h).catch(error => ({ error: error.message }));
          entry.network = await probe(h).catch(error => ({ error: error.message }));
          entry.requests = h.requests.map(request => ({ url: request.url, response: request.response,
            // A timed-out request can reject fulfillment when deliberately released late.
            routeError: request.routeError }));
          entry.observations = h.observations;
          if (screenshots || entry.status === 'failed') {
            const filename = 'website-release-' + item.name + '.png';
            try {
              entry.screenshot = path.join(REPORT_DIR, filename);
              await h.page.locator('#download').screenshot({ path: entry.screenshot, animations: 'disabled', timeout: 5000 });
            } catch (error) { entry.screenshotError = error.message; delete entry.screenshot; }
          }
          await h.close().catch(error => { entry.cleanupError = error.message; });
        }
        entry.durationMs = Math.round(performance.now() - since);
        report.cases.push(entry);
      }
    }
  } catch (error) {
    report.error = { message: error.message, stack: String(error.stack).split('\n').slice(0, 9) };
    report.failed++;
  } finally {
    if (browser) await browser.close().catch(error => { report.browserCloseError = error.message; });
    report.durationMs = Math.round(performance.now() - started);
    report.status = report.failed ? 'failed' : 'passed';
    console.log(JSON.stringify(report, null, 2));
    process.exitCode = report.failed ? 1 : 0;
  }
})();

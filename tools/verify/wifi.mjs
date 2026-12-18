// Wi-Fi sheet with a mocked bridge: start, upload events, expiry, stop, and
// closing while a start is still in flight. No network, no device.
// Usage: node tools/verify/wifi.mjs "http://localhost:8129/"
import puppeteer from '/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js';

const url = process.argv[2];
const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new', args: ['--no-sandbox', '--disable-gpu'] });
const page = await browser.newPage();
await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 3, isMobile: true, hasTouch: true });
const out = { steps: [], errs: [] };
page.on('pageerror', (e) => out.errs.push('PAGEERROR: ' + e.message));
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

await page.goto(url, { waitUntil: 'networkidle2', timeout: 40000 });
await page.waitForSelector('#view', { timeout: 20000 });

// A bridge that records what the sheet asks of it.
await page.evaluate(() => {
  const listeners = new Map();
  let seq = 0;
  window.__bridge = { calls: [], emit(event, data) { for (const [, l] of listeners) if (l.event === event) l.fn(data); } };
  window.Capacitor = {
    isNativePlatform: () => true,
    Plugins: {
      VenxMedia: {
        startWifiTransfer: async () => { window.__bridge.calls.push('start'); await new Promise((r) => setTimeout(r, 300)); return { ok: true, id: 'sess1', url: 'http://10.0.0.5:41234/?c=12345678', code: '12345678' }; },
        stopWifiTransfer: async (o) => { window.__bridge.calls.push('stop:' + (o?.id || 'none')); return { ok: true }; },
        addListener: async (event, fn) => {
          const id = 'l' + (++seq);
          listeners.set(id, { event, fn });
          window.__bridge.calls.push('listen:' + event);
          return { remove: async () => { listeners.delete(id); window.__bridge.calls.push('remove:' + event); } };
        },
      },
    },
  };
});

const run = async () => {
  const open = await page.evaluate(async () => {
    const { openWifiSheet } = await import('./js/views.js');
    await openWifiSheet();
    return !!document.querySelector('#wifiToggle');
  });
  out.steps.push({ check: 'sheet opens with a start button', ok: open });
  await page.click('#wifiToggle');
  await wait(700);
  const running = await page.evaluate(() => ({
    state: document.querySelector('#wifiState')?.textContent,
    url: document.querySelector('#wifiUrl')?.textContent,
    code: document.querySelector('#wifiCode')?.textContent,
    qr: !document.querySelector('#wifiQr')?.hidden,
    label: document.querySelector('#wifiToggle')?.textContent,
  }));
  out.steps.push({ running });
  out.steps.push({ check: 'address and code are shown only while running', ok: running.url.startsWith('http://10.0.0.5:41234') && running.code.includes('12345678') && running.qr });

  await page.evaluate(() => window.__bridge.emit('wifiUpload', { id: 'sess1', name: 'a.mp3', size: 10 }));
  await wait(400);
  out.steps.push({ check: 'an upload is counted', ok: (await page.evaluate(() => document.querySelector('#wifiCount')?.textContent || '')).length > 0 });

  await page.evaluate(() => window.__bridge.emit('wifiExpired', { id: 'sess1' }));
  await wait(400);
  const expired = await page.evaluate(() => ({ state: document.querySelector('#wifiState')?.textContent, url: document.querySelector('#wifiUrl')?.textContent, label: document.querySelector('#wifiToggle')?.textContent }));
  out.steps.push({ expired });
  out.steps.push({ check: 'expiry clears the address and resets the button', ok: expired.url === '' && expired.label.length > 0 });

  // Close the sheet while a start request is still pending.
  await page.evaluate(() => { window.__bridge.calls.length = 0; document.querySelector('#wifiToggle').click(); });
  await wait(60);
  await page.evaluate(async () => { const { closeSheet } = await import('./js/ui.js'); closeSheet(); });
  await wait(700);
  const afterClose = await page.evaluate(() => window.__bridge.calls.slice());
  out.steps.push({ afterClose });
  out.steps.push({ check: 'a session started after closing is stopped', ok: afterClose.includes('stop:sess1') });
  out.steps.push({ check: 'listeners are removed when the sheet closes', ok: afterClose.filter((c) => c.startsWith('remove:')).length >= 2 });
};

try { await run(); } catch (e) { out.errs.push('SCRIPT: ' + e.message); }
out.ok = out.errs.length === 0 && out.steps.every((s) => s.ok !== false);
console.log(JSON.stringify(out, null, 2));
await browser.close();

// bTUNES für Linux: Fenster, Zugriff auf Musikordner, Cover, Podcast-Downloads.
// Die Oberfläche ist dieselbe index.html wie in der Android-App.
import { createHash } from 'node:crypto';
import { app, BrowserWindow, ipcMain, dialog, shell, nativeImage, session } from 'electron';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { scanFolders, findCover } from './lib.mjs';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
app.setName('bTUNES');
// Grafikkarte auch dann nutzen, wenn Chromium sie vorsichtshalber sperrt (z. B. NVIDIA unter Linux) – sonst ruckelt die drehende Platte
app.commandLine.appendSwitch('ignore-gpu-blocklist');
app.commandLine.appendSwitch('enable-gpu-rasterization');

if (!app.requestSingleInstanceLock()) app.quit();

const dataDir = () => app.getPath('userData');
const readJSON = (f, d) => { try { return JSON.parse(fs.readFileSync(path.join(dataDir(), f), 'utf8')); } catch { return d; } };
const writeJSON = (f, v) => { try { fs.writeFileSync(path.join(dataDir(), f), JSON.stringify(v)); } catch { /* egal */ } };

/* Musikordner: Standard ist ~/Musik (bzw. ~/Music), sonst selbst gewählt */
function getFolders() {
  const s = readJSON('settings.json', {});
  if (Array.isArray(s.folders)) return s.folders;
  const guess = [app.getPath('music'), path.join(os.homedir(), 'Musik'), path.join(os.homedir(), 'Music')]
    .filter((p, i, a) => p && a.indexOf(p) === i && fs.existsSync(p));
  return guess.slice(0, 1);
}
function setFolders(f) { const s = readJSON('settings.json', {}); s.folders = f; writeJSON('settings.json', s); }

let win;
const paths = new Map(); // Titel-Nummer -> Datei

function createWindow() {
  const st = readJSON('window.json', {});
  win = new BrowserWindow({
    width: st.w || 460, height: st.h || 940, x: st.x, y: st.y,
    minWidth: 360, minHeight: 620,
    backgroundColor: '#14110f', title: 'bTUNES', autoHideMenuBar: true,
    icon: path.join(__dirname, 'build', 'icon.png'),
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      // Die Seite ist lokal; abgeschaltet, damit News- und Podcast-Feeds anderer Seiten geladen werden können
      webSecurity: false,
    },
  });
  win.loadFile(path.join(__dirname, 'app', 'index.html'));
  win.webContents.setWindowOpenHandler(({ url }) => { shell.openExternal(url); return { action: 'deny' }; });
  win.webContents.on('will-navigate', (e, url) => { if (!url.startsWith('file:')) { e.preventDefault(); shell.openExternal(url); } });
  win.on('close', () => { const b = win.getBounds(); writeJSON('window.json', { w: b.width, h: b.height, x: b.x, y: b.y }); });
}

app.on('second-instance', () => { if (win) { if (win.isMinimized()) win.restore(); win.focus(); } });
/* Podcasts und Radiosender liegen auf fremden Servern. Damit die Lichtorgel deren Ton auswerten darf
   (sonst schaltet Chromium den Ton stumm, sobald er durch die Klanganalyse läuft), bekommt jede Antwort
   eine CORS-Freigabe. */
function allowCors() {
  session.defaultSession.webRequest.onHeadersReceived({ urls: ['http://*/*', 'https://*/*'] }, (d, cb) => {
    const h = {};
    for (const [k, v] of Object.entries(d.responseHeaders || {})) if (!/^access-control-allow-(origin|headers|methods)$/i.test(k)) h[k] = v;
    h['Access-Control-Allow-Origin'] = ['*'];
    h['Access-Control-Allow-Headers'] = ['*'];
    h['Access-Control-Allow-Methods'] = ['GET, HEAD, OPTIONS'];
    cb({ responseHeaders: h });
  });
}
/* TV-Programm: die ZDF-Schnittstelle antwortet nur Anfragen, die wie von zdf.de kommen */
function epgHeaders() {
  session.defaultSession.webRequest.onBeforeSendHeaders({ urls: ['https://api.zdf.de/*'] }, (d, cb) => {
    const h = { ...d.requestHeaders, Origin: 'https://www.zdf.de', Referer: 'https://www.zdf.de/' };
    cb({ requestHeaders: h });
  });
}
/* Selbst-Update der Linux-Version: neueste Ausgabe auf GitHub suchen und auf Wunsch installieren */
const REL = 'https://api.github.com/repos/BarneyGamble332/btunes/releases/tags/linux-latest';
const vnum = v => String(v).split('.').map(x => parseInt(x, 10) || 0);
const newer = (a, b) => { const x = vnum(a), y = vnum(b); for (let i = 0; i < 3; i++) { if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) > (y[i] || 0); } return false; };
const updSums = new Map();                          // Download-Adresse → SHA-256 laut GitHub
ipcMain.handle('updCheck', async () => {
  const r = await fetch(REL, { headers: { 'User-Agent': 'bTUNES', Accept: 'application/vnd.github+json' } });
  if (!r.ok) throw new Error('GitHub antwortet nicht (' + r.status + ')');
  const j = await r.json(), assets = j.assets || [];
  const rpm = assets.find(a => /\.rpm$/.test(a.name)), img = assets.find(a => /\.AppImage$/.test(a.name));
  for (const a of [rpm, img]) if (a) updSums.set(a.browser_download_url, String(a.digest || '').replace(/^sha256:/, ''));
  const m = ((rpm || img || {}).name || '').match(/bTUNES-([\d.]+)\./);
  const latest = m ? m[1] : null, current = app.getVersion();
  return { current, latest, newer: !!latest && newer(latest, current), kind: process.env.APPIMAGE ? 'appimage' : 'rpm',
    url: process.env.APPIMAGE ? (img && img.browser_download_url) : (rpm && rpm.browser_download_url) };
});
async function fetchTo(url, file, ev) {
  const r = await fetch(url, { headers: { 'User-Agent': 'bTUNES' } });
  if (!r.ok) throw new Error('Download fehlgeschlagen (' + r.status + ')');
  const total = +r.headers.get('content-length') || 0; let done = 0, last = 0;
  const out = fs.createWriteStream(file);
  for await (const chunk of r.body) { out.write(chunk); done += chunk.length; if (done - last > 1e6) { last = done; ev.sender.send('updProgress', { done, total }); } }
  await new Promise(ok => out.end(ok));
}
/* Nur installieren, was wirklich unverändert von GitHub kommt */
async function verify(url, file) {
  const want = updSums.get(url), h = createHash('sha256');
  if (want) for await (const c of fs.createReadStream(file)) h.update(c);
  if (!want || h.digest('hex') !== want) { try { fs.unlinkSync(file); } catch (e) {} throw new Error('Prüfsumme stimmt nicht – Update abgebrochen'); }
}
ipcMain.handle('updInstall', async (ev, url) => {
  if (process.env.APPIMAGE) {                       // AppImage: Datei ersetzen und neu starten
    const tgt = process.env.APPIMAGE, tmp = tgt + '.neu';
    await fetchTo(url, tmp, ev); await verify(url, tmp); fs.chmodSync(tmp, 0o755); fs.renameSync(tmp, tgt);
    app.relaunch({ execPath: tgt }); app.exit(0); return { ok: true };
  }
  const tmp = path.join(app.getPath('temp'), 'bTUNES-update.rpm');   // rpm: direkt mit rpm (ohne Fedora-Paketquellen), Linux fragt nach dem Passwort (pkexec)
  await fetchTo(url, tmp, ev); await verify(url, tmp);
  // Ab Fedora 44 lehnt rpm unsignierte Pakete ab; die Echtheit haben wir oben über die Prüfsumme geprüft
  const { spawn } = await import('node:child_process');
  const code = await new Promise(ok => { const p = spawn('pkexec', ['rpm', '-U', '--nosignature', '--replacepkgs', tmp], { stdio: 'ignore' }); p.on('error', () => ok(-1)); p.on('exit', ok); });
  if (code !== 0) return { ok: false, cmd: 'sudo rpm -Uvh --nosignature ' + tmp };
  app.relaunch(); app.exit(0); return { ok: true };
});
app.whenReady().then(() => { allowCors(); epgHeaders(); createWindow(); });
app.on('window-all-closed', () => app.quit());

ipcMain.handle('getFolders', () => getFolders());
ipcMain.handle('setFolders', (e, f) => { setFolders(f.filter(x => typeof x === 'string')); return getFolders(); });
ipcMain.handle('pickFolder', async (e, title) => {
  const r = await dialog.showOpenDialog(win, { title: typeof title === 'string' ? title : 'Musikordner wählen', properties: ['openDirectory', 'multiSelections'], defaultPath: os.homedir() });
  return r.canceled ? [] : r.filePaths;
});

ipcMain.handle('scan', async (e) => {
  const cache = readJSON('tags.json', {});
  const tracks = await scanFolders(getFolders(), cache, (n, total) => e.sender.send('scanProgress', { n, total }));
  writeJSON('tags.json', cache);
  paths.clear();
  for (const t of tracks) paths.set(t[0], t[11]);
  return { tracks, folders: getFolders() };
});

ipcMain.handle('art', async (e, id, size) => {
  const p = paths.get(id);
  if (!p) return null;
  const buf = await findCover(p);
  if (!buf) return null;
  let img = nativeImage.createFromBuffer(buf);
  if (img.isEmpty()) return null;
  const s = img.getSize();
  if (Math.max(s.width, s.height) > size * 1.3) img = img.resize(s.width >= s.height ? { width: size, quality: 'good' } : { height: size, quality: 'good' });
  return 'data:image/jpeg;base64,' + img.toJPEG(85).toString('base64');
});

/* ---------- Podcast-Downloads ---------- */
const dlDir = () => { const d = path.join(dataDir(), 'Podcasts'); fs.mkdirSync(d, { recursive: true }); return d; };
const safe = k => String(k).replace(/[^A-Za-z0-9._-]/g, '_');
/* Podcast-Dateien brauchen die richtige Endung, sonst spielt Chromium sie nicht ab (früher alles „.audio“) */
const AUDIO_EXT = ['.mp3', '.m4a', '.aac', '.ogg', '.opus', '.wav', '.flac', '.audio'];
function sniffExt(file) {
  try {
    const fd = fs.openSync(file, 'r'), b = Buffer.alloc(12); fs.readSync(fd, b, 0, 12, 0); fs.closeSync(fd);
    if (b.slice(4, 8).toString() === 'ftyp') return '.m4a';
    if (b.slice(0, 4).toString() === 'OggS') return '.ogg';
    if (b.slice(0, 4).toString() === 'fLaC') return '.flac';
    if (b.slice(0, 4).toString() === 'RIFF') return '.wav';
    if (b[0] === 0xff && (b[1] & 0xf6) === 0xf0) return '.aac';
    return '.mp3';                                    // ID3-Kopf oder MPEG-Rahmen
  } catch { return '.mp3'; }
}
function withExt(file) {
  if (!file.endsWith('.audio')) return file;
  const nf = file.slice(0, -6) + sniffExt(file);
  try { fs.renameSync(file, nf); return nf; } catch { return file; }
}
const dlFile = key => { for (const x of AUDIO_EXT) { const p = path.join(dlDir(), safe(key) + x); if (fs.existsSync(p)) return p; } return null; };
const running = new Map();

ipcMain.handle('download', async (e, key, url) => {
  const ac = new AbortController();
  running.set(key, ac);
  const out = path.join(dlDir(), safe(key) + '.audio'), part = out + '.part';
  try {
    const r = await fetch(url, { signal: ac.signal, redirect: 'follow', headers: { 'User-Agent': 'bTUNES/1.0 (Linux)' } });
    if (!r.ok) throw new Error('HTTP ' + r.status);
    const total = +r.headers.get('content-length') || 0;
    const ws = fs.createWriteStream(part);
    const reader = r.body.getReader();
    let got = 0, last = 0;
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      got += value.length;
      if (!ws.write(value)) await new Promise(res => ws.once('drain', res));
      if (Date.now() - last > 400) { last = Date.now(); e.sender.send('dl', { key, got, total }); }
    }
    await new Promise((res, rej) => ws.end(err => (err ? rej(err) : res())));
    fs.renameSync(part, out);
    const fin = withExt(out);
    return { path: fin, size: fs.statSync(fin).size };
  } catch (err) {
    try { fs.unlinkSync(part); } catch { /* egal */ }
    throw new Error(ac.signal.aborted ? 'abgebrochen' : 'Download fehlgeschlagen: ' + err.message);
  } finally { running.delete(key); }
});
ipcMain.handle('cancelDownload', (e, key) => { const a = running.get(key); if (a) a.abort(); });
ipcMain.handle('deleteDownload', (e, key) => { try { const p = dlFile(key); if (p) fs.unlinkSync(p); } catch { /* egal */ } });
ipcMain.handle('listDownloads', () => {
  const files = [];
  for (const n of fs.readdirSync(dlDir())) {
    const p = path.join(dlDir(), n);
    if (n.endsWith('.part')) { try { fs.unlinkSync(p); } catch { /* egal */ } continue; }
    const ext = AUDIO_EXT.find(x => n.endsWith(x));
    if (!ext) continue;
    const fp = withExt(p);
    files.push({ name: n.slice(0, -ext.length), path: fp, size: fs.statSync(fp).size });
  }
  let free = 0;
  try { const s = fs.statfsSync(dlDir()); free = s.bavail * s.bsize; } catch { /* egal */ }
  return { files, free };
});
ipcMain.handle('openExternal', (e, url) => { if (/^https?:/.test(url)) shell.openExternal(url); });

/* ---------- Radio: laufenden Titel aus dem Sender-Stream lesen (ICY-Metadaten) ---------- */
ipcMain.handle('icy', async (e, url) => {
  const ac = new AbortController();
  const timer = setTimeout(() => ac.abort(), 12000);
  try {
    const r = await fetch(url, { signal: ac.signal, headers: { 'Icy-MetaData': '1', 'User-Agent': 'bTUNES/1.0 (Linux)' } });
    const metaint = +r.headers.get('icy-metaint') || 0;
    if (!metaint || !r.body) { ac.abort(); return ''; }
    const reader = r.body.getReader();
    let buf = Buffer.alloc(0);
    while (buf.length < metaint + 1 + 4080) {
      const { done, value } = await reader.read();
      if (done) break;
      buf = Buffer.concat([buf, Buffer.from(value)]);
      if (buf.length > metaint) {
        const len = buf[metaint] * 16;
        if (buf.length >= metaint + 1 + len) {
          const meta = buf.slice(metaint + 1, metaint + 1 + len).toString('utf8');
          const m = meta.match(/StreamTitle='([^']*)';/);
          ac.abort();
          return m ? m[1].trim() : '';
        }
      }
    }
    ac.abort();
    return '';
  } catch { return ''; } finally { clearTimeout(timer); }
});

/* ---------- Orga: Datei speichern (z. B. Kalender-Export) ---------- */
ipcMain.handle('saveFile', async (e, name, text) => {
  const r = await dialog.showSaveDialog(win, { defaultPath: path.join(app.getPath('downloads'), name) });
  if (r.canceled || !r.filePath) return '';
  fs.writeFileSync(r.filePath, text, 'utf8');
  return r.filePath;
});

/* ---------- Diktieren: Whisper-Spracherkennung läuft lokal; die Programmteile liegen in app/asr ---------- */
ipcMain.handle('asrPaths', () => {
  const dir = path.join(__dirname, 'app', 'asr').replace('app.asar' + path.sep, 'app.asar.unpacked' + path.sep);
  return {
    lib: pathToFileURL(path.join(dir, 'transformers.min.js')).href,
    mjs: pathToFileURL(path.join(dir, 'ort-wasm-simd-threaded.asyncify.mjs')).href,
    wasm: pathToFileURL(path.join(dir, 'ort-wasm-simd-threaded.asyncify.wasm')).href,
    model: 'onnx-community/whisper-base',
  };
});
ipcMain.handle('asrWasm', () => {
  const dir = path.join(__dirname, 'app', 'asr').replace('app.asar' + path.sep, 'app.asar.unpacked' + path.sep);
  return fs.readFileSync(path.join(dir, 'ort-wasm-simd-threaded.asyncify.wasm'));
});


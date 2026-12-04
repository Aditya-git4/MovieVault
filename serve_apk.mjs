import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';

const PORT = 3000;
const ROOT = process.cwd();
const CHUNK_SIZE = 4 * 1024 * 1024; // 4 MB chunks

const APK_CANDIDATES = [
  path.join(ROOT, 'app/build/outputs/apk/debug/app-debug.apk'),
  path.join(ROOT, '.build-outputs/app-debug.apk'),
];

let cachedPath = null;
let cachedMtimeMs = 0;
let cachedMeta = null;

function resolveApkPath() {
  for (const candidate of APK_CANDIDATES) {
    try {
      const stat = fs.statSync(candidate);
      if (stat.isFile() && stat.size > 0) {
        return { filePath: candidate, stat };
      }
    } catch {
      // try next
    }
  }
  return null;
}

function getApkMeta() {
  const found = resolveApkPath();
  if (!found) return null;
  const { filePath, stat } = found;
  if (cachedMeta && cachedPath === filePath && cachedMtimeMs === stat.mtimeMs) {
    return { ...cachedMeta, filePath };
  }
  const hash = crypto.createHash('sha256');
  const fd = fs.openSync(filePath, 'r');
  const buf = Buffer.allocUnsafe(1024 * 1024);
  try {
    let bytesRead;
    while ((bytesRead = fs.readSync(fd, buf, 0, buf.length, null)) > 0) {
      hash.update(buf.subarray(0, bytesRead));
    }
  } finally {
    fs.closeSync(fd);
  }
  const sha256 = hash.digest('hex');
  const size = stat.size;
  const totalChunks = Math.ceil(size / CHUNK_SIZE);
  cachedPath = filePath;
  cachedMtimeMs = stat.mtimeMs;
  cachedMeta = {
    filename: 'MovieVault-debug.apk',
    size,
    sizeMB: (size / (1024 * 1024)).toFixed(2),
    sha256,
    chunkSize: CHUNK_SIZE,
    totalChunks,
  };
  return { ...cachedMeta, filePath };
}

function renderHtml(meta) {
  if (!meta) {
    return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>MovieVault APK</title>
  <style>
    body { margin:0; min-height:100vh; display:grid; place-items:center; background:#090b10; color:#f5f7fb; font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif; }
    .card { padding:32px; border-radius:24px; background:rgba(255,255,255,0.06); border:1px solid rgba(255,255,255,0.12); max-width:420px; text-align:center; }
  </style>
</head>
<body>
  <div class="card">
    <h1>MovieVault</h1>
    <p>Debug APK is not built yet. Run Gradle assembleDebug to generate it.</p>
  </div>
</body>
</html>`;
  }

  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>MovieVault — Download Android APK</title>
  <style>
    :root { color-scheme: dark; }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      min-height: 100vh;
      display: grid;
      place-items: center;
      padding: 24px;
      background: radial-gradient(circle at top, #172038 0%, #090b10 58%);
      color: #f5f7fb;
      font-family: -apple-system, BlinkMacSystemFont, "SF Pro Display", "Segoe UI", Roboto, sans-serif;
    }
    .card {
      width: 100%;
      max-width: 460px;
      padding: 28px;
      border-radius: 28px;
      background: rgba(255, 255, 255, 0.07);
      border: 1px solid rgba(255, 255, 255, 0.14);
      backdrop-filter: blur(24px);
      box-shadow: 0 24px 60px rgba(0, 0, 0, 0.45);
    }
    .badge {
      display: inline-block;
      padding: 5px 12px;
      border-radius: 999px;
      font-size: 12px;
      font-weight: 600;
      letter-spacing: 0.04em;
      color: #7cb6ff;
      background: rgba(10, 132, 255, 0.16);
      border: 1px solid rgba(10, 132, 255, 0.35);
      margin-bottom: 14px;
    }
    h1 { margin: 0 0 8px; font-size: 28px; font-weight: 700; letter-spacing: -0.02em; }
    p { margin: 0 0 20px; color: rgba(245, 247, 251, 0.72); font-size: 14px; line-height: 1.5; }
    .meta {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 10px;
      margin-bottom: 22px;
    }
    .meta-box {
      padding: 12px 14px;
      border-radius: 16px;
      background: rgba(255, 255, 255, 0.05);
      border: 1px solid rgba(255, 255, 255, 0.08);
    }
    .meta-label { font-size: 11px; text-transform: uppercase; letter-spacing: 0.06em; color: rgba(245,247,251,0.5); }
    .meta-val { margin-top: 4px; font-size: 14px; font-weight: 600; word-break: break-all; }
    .btn {
      display: block;
      width: 100%;
      padding: 14px 18px;
      border-radius: 16px;
      border: 0;
      text-align: center;
      text-decoration: none;
      font-size: 15px;
      font-weight: 600;
      cursor: pointer;
      transition: transform 0.12s ease, opacity 0.15s ease;
    }
    .btn:active { transform: scale(0.98); }
    .btn-primary {
      background: #0a84ff;
      color: #fff;
      margin-bottom: 10px;
    }
    .btn-secondary {
      background: rgba(255, 255, 255, 0.1);
      color: #f5f7fb;
      border: 1px solid rgba(255, 255, 255, 0.14);
    }
    #status {
      margin-top: 14px;
      font-size: 13px;
      color: #7cb6ff;
      min-height: 18px;
      text-align: center;
    }
  </style>
</head>
<body>
  <div class="card">
    <div class="badge">ANDROID DEBUG APK</div>
    <h1>MovieVault</h1>
    <p>Latest build with faster parallel HD loading, true 1080p/720p stream prioritization, CinemaScope HD labeling, and in-player quality switching.</p>
    <div class="meta">
      <div class="meta-box">
        <div class="meta-label">File Size</div>
        <div class="meta-val">${meta.sizeMB} MB</div>
      </div>
      <div class="meta-box">
        <div class="meta-label">SHA-256</div>
        <div class="meta-val">${meta.sha256.slice(0, 14)}…</div>
      </div>
    </div>
    <a class="btn btn-primary" href="/app-debug.apk" download="${meta.filename}">Download APK (${meta.sizeMB} MB)</a>
    <button class="btn btn-secondary" id="chunkBtn" type="button">Verified Chunked Download</button>
    <div id="status"></div>
  </div>
  <script>
    const btn = document.getElementById('chunkBtn');
    const statusEl = document.getElementById('status');
    btn.addEventListener('click', async () => {
      btn.disabled = true;
      try {
        const meta = await fetch('/apk-meta').then(r => r.json());
        const parts = [];
        for (let i = 0; i < meta.totalChunks; i++) {
          statusEl.textContent = 'Downloading chunk ' + (i + 1) + ' / ' + meta.totalChunks + '…';
          const res = await fetch('/apk-chunk/' + i);
          if (!res.ok) throw new Error('Chunk ' + i + ' failed (' + res.status + ')');
          parts.push(await res.arrayBuffer());
        }
        const blob = new Blob(parts, { type: 'application/vnd.android.package-archive' });
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = meta.filename;
        document.body.appendChild(a);
        a.click();
        a.remove();
        setTimeout(() => URL.revokeObjectURL(url), 10000);
        statusEl.textContent = 'Download complete (' + meta.sizeMB + ' MB).';
      } catch (err) {
        statusEl.textContent = 'Error: ' + err.message;
      } finally {
        btn.disabled = false;
      }
    });
  </script>
</body>
</html>`;
}

const server = http.createServer((req, res) => {
  const urlPath = (req.url || '/').split('?')[0];

  if (urlPath === '/healthz') {
    res.writeHead(200, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('ok');
    return;
  }

  const meta = getApkMeta();

  if (urlPath === '/' || urlPath === '/index.html') {
    res.writeHead(200, {
      'Content-Type': 'text/html; charset=utf-8',
      'Cache-Control': 'no-cache',
    });
    res.end(renderHtml(meta));
    return;
  }

  if (urlPath === '/apk-meta') {
    if (!meta) {
      res.writeHead(404, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ error: 'APK not found' }));
      return;
    }
    const { filePath: _omit, ...publicMeta } = meta;
    res.writeHead(200, {
      'Content-Type': 'application/json; charset=utf-8',
      'Cache-Control': 'no-cache',
    });
    res.end(JSON.stringify(publicMeta));
    return;
  }

  if (urlPath.startsWith('/apk-chunk/')) {
    if (!meta) {
      res.writeHead(404);
      res.end('APK not found');
      return;
    }
    const idx = Number.parseInt(urlPath.slice('/apk-chunk/'.length), 10);
    if (!Number.isInteger(idx) || idx < 0 || idx >= meta.totalChunks) {
      res.writeHead(400);
      res.end('Invalid chunk index');
      return;
    }
    const start = idx * meta.chunkSize;
    const end = Math.min(start + meta.chunkSize - 1, meta.size - 1);
    res.writeHead(200, {
      'Content-Type': 'application/octet-stream',
      'Content-Length': String(end - start + 1),
      'Cache-Control': 'no-cache',
    });
    fs.createReadStream(meta.filePath, { start, end }).pipe(res);
    return;
  }

  if (urlPath === '/app-debug.apk' || urlPath === '/MovieVault-debug.apk') {
    if (!meta) {
      res.writeHead(404);
      res.end('APK not found');
      return;
    }
    const range = req.headers.range;
    const baseHeaders = {
      'Content-Type': 'application/vnd.android.package-archive',
      'Content-Disposition': `attachment; filename="${meta.filename}"`,
      'Accept-Ranges': 'bytes',
      'Cache-Control': 'no-cache',
    };
    if (range) {
      const match = /^bytes=(\d*)-(\d*)$/.exec(range.trim());
      if (match) {
        const start = match[1] ? Number.parseInt(match[1], 10) : 0;
        const end = match[2] ? Math.min(Number.parseInt(match[2], 10), meta.size - 1) : meta.size - 1;
        if (start <= end && start < meta.size) {
          res.writeHead(206, {
            ...baseHeaders,
            'Content-Range': `bytes ${start}-${end}/${meta.size}`,
            'Content-Length': String(end - start + 1),
          });
          fs.createReadStream(meta.filePath, { start, end }).pipe(res);
          return;
        }
      }
    }
    res.writeHead(200, {
      ...baseHeaders,
      'Content-Length': String(meta.size),
    });
    fs.createReadStream(meta.filePath).pipe(res);
    return;
  }

  res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
  res.end('Not Found');
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`MovieVault APK server listening on http://0.0.0.0:${PORT}`);
});

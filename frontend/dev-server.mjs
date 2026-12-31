import http from 'node:http';
import https from 'node:https';
import { readFile } from 'node:fs/promises';
import { fileURLToPath, pathToFileURL } from 'node:url';
import path from 'node:path';
import { brotliCompressSync, gzipSync, constants as zlibConstants } from 'node:zlib';
import { templePhotos } from './temple-photos.js';

const root = path.dirname(fileURLToPath(import.meta.url));
const publicFiles = new Map([
  ['index.html', 'text/html; charset=utf-8'], ['styles.css', 'text/css; charset=utf-8'],
  ['favicon.ico', 'image/x-icon'], ['favicon.png', 'image/png'], ['favicon.svg', 'image/svg+xml'],
  ['provinces.js', 'text/javascript; charset=utf-8'],
  ['journey-map.js', 'text/javascript; charset=utf-8'], ['journey-map.css', 'text/css; charset=utf-8'],
  ['app.js', 'text/javascript; charset=utf-8'], ['helpers.js', 'text/javascript; charset=utf-8'],
  ['audio.js', 'text/javascript; charset=utf-8'], ['woodblock3d.js', 'text/javascript; charset=utf-8'],
  ['temple3d.js', 'text/javascript; charset=utf-8'], ['checkin.js', 'text/javascript; charset=utf-8'],
  ['progress-window.js', 'text/javascript; charset=utf-8'], ['progress-window.css', 'text/css; charset=utf-8'],
  ['temple-photos.js', 'text/javascript; charset=utf-8'], ['photos/unavailable.svg', 'image/svg+xml'],
  ['vendor/mediapipe/vision_bundle.mjs', 'text/javascript; charset=utf-8'],
  ['vendor/mediapipe/selfie_segmenter.tflite', 'application/octet-stream'],
  ['vendor/mediapipe/wasm/vision_wasm_internal.js', 'text/javascript; charset=utf-8'],
  ['vendor/mediapipe/wasm/vision_wasm_internal.wasm', 'application/wasm'],
  ['vendor/mediapipe/wasm/vision_wasm_module_internal.js', 'text/javascript; charset=utf-8'],
  ['vendor/mediapipe/wasm/vision_wasm_module_internal.wasm', 'application/wasm'],
  ...Object.keys(templePhotos).map(id => [`photos/${id}.jpg`, 'image/jpeg'])
]);
const compressibleTypes = new Set([
  'text/html; charset=utf-8',
  'text/css; charset=utf-8',
  'text/javascript; charset=utf-8',
  'image/svg+xml',
  'application/wasm',
  'application/octet-stream',
]);
const compressedCache = new Map();
function compressAsset(filename, contentType, rawBody, acceptEncoding) {
  if (!compressibleTypes.has(contentType) || rawBody.length < 1024) {
    return { encoding: null, body: rawBody };
  }
  const accept = String(acceptEncoding || '').toLowerCase();
  const encoding = accept.includes('br') ? 'br' : accept.includes('gzip') ? 'gzip' : null;
  if (!encoding) return { encoding: null, body: rawBody };
  const cacheable = filename.startsWith('vendor/mediapipe/') || filename === 'provinces.js';
  const cacheKey = `${filename}:${encoding}`;
  if (cacheable && compressedCache.has(cacheKey)) {
    return { encoding, body: compressedCache.get(cacheKey) };
  }
  const body = encoding === 'br'
    ? brotliCompressSync(rawBody, { params: { [zlibConstants.BROTLI_PARAM_QUALITY]: 4 } })
    : gzipSync(rawBody, { level: 6 });
  if (cacheable) compressedCache.set(cacheKey, body);
  return { encoding, body };
}
const hopHeaders = new Set(['connection', 'keep-alive', 'proxy-authenticate', 'proxy-authorization', 'te', 'trailer', 'transfer-encoding', 'upgrade']);
const cleanHeaders = headers => Object.fromEntries(Object.entries(headers).filter(([name]) => !hopHeaders.has(name.toLowerCase())));
function jsonError(response, status, error) {
  if (response.headersSent) {response.destroy(); return;}
  response.writeHead(status, {'content-type':'application/json; charset=utf-8'});
  response.end(JSON.stringify({error}));
}
/**
 * 创建云上巡礼前端静态资源与 /api 反向代理服务。
 *
 * @param {object} [options] 服务配置
 * @param {string} [options.backendURL] 后端服务基址，默认读取 BACKEND_URL
 * @param {number} [options.proxyTimeout] 代理超时毫秒数
 * @returns {http.Server} HTTP 服务实例
 */
export function createFrontendServer({backendURL = process.env.BACKEND_URL || 'http://127.0.0.1:8080', proxyTimeout} = {}) {
  const backend = new URL(backendURL);
  if (!['http:', 'https:'].includes(backend.protocol) || backend.username || backend.password) throw new Error('BACKEND_URL 必须是不含账号密码的 HTTP(S) 地址');
  return http.createServer(async (request, response) => {
    response.setHeader('x-content-type-options', 'nosniff');
    response.setHeader('referrer-policy', 'same-origin');
    response.setHeader('cache-control', 'no-store');
    const rawPath = (request.url || '/').split('?')[0];
    if (rawPath.startsWith('/api/')) {
      const target = new URL(backend.href);
      target.pathname = rawPath;
      target.search = (request.url || '').includes('?') ? request.url.slice(request.url.indexOf('?')) : '';
      const headers = cleanHeaders(request.headers);
      if (request.headers.host) headers['x-forwarded-host'] = request.headers.host;
      else delete headers['x-forwarded-host'];
      const incomingProto = String(request.headers['x-forwarded-proto'] || '').split(',')[0].trim().toLowerCase();
      headers['x-forwarded-proto'] = incomingProto === 'https' || incomingProto === 'http'
        ? incomingProto
        : (request.socket.encrypted ? 'https' : 'http');
      headers.host = target.host;
      headers['x-forwarded-for'] = request.socket.remoteAddress;
      const transport = target.protocol === 'https:' ? https : http;
      const upstream = transport.request(target, {method:request.method, headers}, incoming => {
        response.writeHead(incoming.statusCode || 502, cleanHeaders(incoming.headers));
        incoming.pipe(response);
        incoming.on('error', () => response.destroy());
      });
      const timer = setTimeout(() => {upstream.destroy(new Error('代理请求超时'));}, proxyTimeout ?? (rawPath.startsWith('/api/import/') || rawPath.startsWith('/api/checkins/') ? 60000 : 15000));
      timer.unref();
      const clear = () => clearTimeout(timer);
      response.on('close', () => {clear(); upstream.destroy();});
      upstream.on('error', () => {clear(); jsonError(response, 502, '暂时连接不到行脚服务，请稍后重试。');});
      upstream.on('close', clear);
      request.on('aborted', () => upstream.destroy());
      request.on('error', () => upstream.destroy());
      request.pipe(upstream);
      return;
    }
    if (request.method === 'POST' && rawPath === '/') {
      response.writeHead(303, { location: '/', 'cache-control': 'no-store' });
      response.end();
      return;
    }
    if (!['GET','HEAD'].includes(request.method)) {jsonError(response,405,'不支持此请求方法');return;}
    const rawQuery = (request.url || '').includes('?') ? request.url.slice(request.url.indexOf('?') + 1) : '';
    if (rawPath === '/' && /(?:^|&)(?:password|username)=/i.test(rawQuery)) {
      response.writeHead(302, { location: '/', 'cache-control': 'no-store' });
      response.end();
      return;
    }
    let decoded;
    try {decoded = decodeURIComponent(rawPath);} catch {jsonError(response,400,'无效路径');return;}
    const filename = decoded === '/' ? 'index.html' : decoded.slice(1);
    if (decoded.includes('\\') || decoded.includes('\0') || !publicFiles.has(filename)) {jsonError(response,404,'页面不存在');return;}
    try {
      const rawBody = await readFile(path.join(root, filename));
      const contentType = publicFiles.get(filename);
      const { encoding, body } = compressAsset(filename, contentType, rawBody, request.headers['accept-encoding']);
      response.setHeader('content-type', contentType);
      response.setHeader('content-length', body.length);
      response.setHeader('vary', 'Accept-Encoding');
      if (encoding) response.setHeader('content-encoding', encoding);
      if (filename.startsWith('vendor/mediapipe/')) response.setHeader('cache-control', 'public, max-age=86400');
      response.setHeader('content-security-policy',"default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; connect-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'");
      response.end(request.method === 'HEAD' ? undefined : body);
    } catch {jsonError(response,404,'页面不存在');}
  });
}
if (process.argv[1] && import.meta.url === pathToFileURL(path.resolve(process.argv[1])).href) {
  const host = process.env.HOST || '127.0.0.1';
  const port = Number(process.env.PORT || 5173);
  if (!Number.isInteger(port) || port < 0 || port > 65535) throw new Error('PORT 必须为 0..65535 的整数');
  const server = createFrontendServer();
  server.on('error', error => {console.error(`前端服务启动失败：${error.message}`);process.exitCode=1;});
  server.listen(port,host,()=>console.log(`云上巡礼前端：http://${host}:${server.address().port}`));
}

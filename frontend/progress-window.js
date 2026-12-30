import { escapeHTML, formatETA } from './helpers.js';

const number = value => Number.isFinite(Number(value)) ? Number(value) : 0;
const decimal = value => number(value).toLocaleString('zh-CN',{minimumFractionDigits:1,maximumFractionDigits:1});

export function journeyVisible(mainHidden, miniVisible) {return !mainHidden || miniVisible;}

function cardValues(model = {}) {
  const complete = Boolean(model.started && !model.target);
  const percent = complete ? 100 : Math.round(Math.max(0,Math.min(1,number(model.ratio))) * 100);
  const status = model.status || (complete ? '已圆满' : model.started ? '行脚中' : '待出发');
  const name = model.name || (complete ? '古刹皆相逢' : '山河，在前方');
  const remaining = complete ? '山河走遍，此刻圆满' : model.started
    ? `全部走完约 ${formatETA(model.secondsForRest)}` : '选择起点，开启行脚';
  return {percent,status,name,remaining,km:decimal(model.legKm),total:decimal(model.legTotal),day:Math.max(1,Math.round(number(model.day)))};
}

export function renderProgressCard(model = {}) {
  const {percent,status,name,remaining,km,total,day} = cardValues(model);
  return `<main class="progress-card" aria-label="巡礼进度小窗">
    <header class="card-heading"><span class="card-seal" aria-hidden="true">巡</span><div class="card-title"><h1>${escapeHTML(name)}</h1><p>${escapeHTML(status)}</p></div></header>
    <div class="card-track" role="progressbar" aria-label="本程进度" aria-valuemin="0" aria-valuemax="100" aria-valuenow="${percent}"><span style="width:${percent}%"></span></div>
    <p class="card-distance"><strong>${km}</strong><span>/ ${total} 公里</span></p>
    <p class="card-meta"><span>第 ${day} 天</span><span aria-hidden="true">·</span><span>${escapeHTML(remaining)}</span></p>
    <footer><button data-return type="button" aria-label="点开完整行脚页面">点开 <span aria-hidden="true">↗</span></button></footer>
  </main>`;
}

export function createProgressWindow({host = window, onChange = () => {}, onPulse = () => {}, onReturn = () => {}} = {}) {
  let current = null, opening = null, generation = 0, model = {};
  const isVisible = () => Boolean(current && !current.closed && !current.document.hidden);
  function update(next) {
    model = next || {};
    if (!current || current.closed) return;
    const document = current.document;
    if (!document.querySelector('.progress-card')) {document.body.innerHTML = renderProgressCard(model);return;}
    const values = cardValues(model);
    for (const [selector,value] of [
      ['.card-title h1',values.name],['.card-title p',values.status],
      ['.card-distance strong',values.km],['.card-distance > span',`/ ${values.total} 公里`],
      ['.card-meta span:first-child',`第 ${values.day} 天`],['.card-meta span:last-child',values.remaining]
    ]) {
      const element = document.querySelector(selector);
      if (element.textContent !== value) element.textContent = value;
    }
    document.querySelector('.card-track').setAttribute('aria-valuenow',String(values.percent));
    document.querySelector('.card-track span').style.width = `${values.percent}%`;
  }
  function close() {
    generation++;
    if (current && !current.closed) current.close();
  }
  function open() {
    if (current && !current.closed) {current.focus();return Promise.resolve();}
    if (opening) return opening;
    if (!host.isSecureContext) return Promise.reject(new Error('置顶小窗需要 HTTPS 安全连接。当前局域网 HTTP 地址无法开启；请用 HTTPS 地址访问。本机可使用 http://localhost:5173。'));
    if (!host.documentPictureInPicture?.requestWindow) return Promise.reject(new Error('当前浏览器不支持置顶小窗。请使用支持文档画中画的桌面版 Chrome 或 Edge。'));
    const version = ++generation;
    const request = (async () => {
      const next = await host.documentPictureInPicture.requestWindow({width:400,height:220});
      // A logout or expired session may have happened while the browser opened it.
      if (version !== generation) {next.close();return;}
      try {
        next.document.title = '云上巡礼 · 行脚小窗';
        next.document.documentElement?.setAttribute('lang','zh-CN');
        const stylesheet = next.document.createElement('link');
        stylesheet.rel = 'stylesheet';stylesheet.href = '/progress-window.css';
        next.document.head.append(stylesheet);
        current = next;update(model);
        const pulse = next.setInterval(() => {if (isVisible()) onPulse();},2000);
        const visibility = () => {if (current === next) onChange();};
        const returnToJourney = event => {
          if (!event.target.closest?.('[data-return]')) return;
          host.focus();onReturn();close();
        };
        next.document.addEventListener('visibilitychange',visibility);
        next.document.addEventListener('click',returnToJourney);
        next.addEventListener('pagehide',() => {
          next.clearInterval(pulse);
          next.document.removeEventListener('visibilitychange',visibility);
          next.document.removeEventListener('click',returnToJourney);
          if (current === next) {current = null;onChange();}
        },{once:true});
        onChange();
      } catch (error) {next.close();if (current === next) current = null;throw error;}
    })();
    opening = request;
    const done = () => {if (opening === request) opening = null;};
    request.then(done,done);
    return request;
  }
  return {open,close,isVisible,update,isOpen:() => Boolean(current && !current.closed)};
}

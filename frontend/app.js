import { escapeHTML as e, formatETA, filterCities, createHeartbeatController } from './helpers.js';
import { createAudio } from './audio.js';
import { createProgressWindow, journeyVisible } from './progress-window.js';
import { templePhotos, templePhotoURL } from './temple-photos.js';
import { createJourneyMap } from './journey-map.js';
import { createCheckinStudio } from './checkin.js';

const $ = id => document.getElementById(id);
const text = (id, value) => {$(id).textContent = value ?? '';};
const numeric = value => Number.isFinite(Number(value)) ? Number(value) : 0;
const decimal = value => numeric(value).toLocaleString('zh-CN', {minimumFractionDigits:1,maximumFractionDigits:1});
const integer = value => Math.round(numeric(value)).toLocaleString('zh-CN');
const photoAlt = temple => `${temple.name}的实景照片${Object.hasOwn(templePhotos,temple.id)?'':'（暂不可用）'}`;
function setTemplePhoto(image, temple) {
  if (image.dataset.templeId === temple.id) return;
  image.dataset.templeId = temple.id;
  image.alt = photoAlt(temple);image.src = templePhotoURL(temple.id);
}
document.addEventListener('error', event => {
  const image = event.target;
  if (image.tagName !== 'IMG' || image.dataset.templePhoto === undefined || image.getAttribute('src') === '/photos/unavailable.svg') return;
  image.alt = '实景照片暂不可用';image.src = '/photos/unavailable.svg';
}, true);
const audio = createAudio();
const journeyMap = createJourneyMap({root:$('map-scene'),onOpen:openTemple});
const tabId = globalThis.crypto?.randomUUID?.() || `tab-${Date.now()}-${Math.random().toString(36).slice(2)}`;
let user = null, state = null, catalog = null, temples = new Map(), sessionEpoch = 0;
let paused = false, authMode = 'login', selectedCity = '', importMode = 'manual', currentView = 'journey';
let albumKey = '', preferencesKey = '', lastStateTime = 0, mutationCount = 0, activeTempleId = null;
let resumeDialog = null, previousUserId = null, toastTimer, pageLeaving = false;
const progressWindow = createProgressWindow({
  onChange:() => {updateActivity();if (isWalking()) heartbeat.tick();else stopBeacon();},
  onPulse:() => heartbeat.tick(),
  onReturn:() => {setView('journey');$('main').focus();}
});
const checkinStudio = createCheckinStudio({
  onSave: async (templeId, blob) => {
    const epoch = sessionEpoch;
    const next = await api(`/checkins/${encodeURIComponent(templeId)}`, { method: 'POST', file: blob });
    if (epoch === sessionEpoch) {
      connectionGood();
      applyState(next);
      if (activeTempleId === templeId && $('temple-dialog').open) renderTempleCheckin(templeId);
      toast('云上打卡照已保存到云端行脚册。');
    }
  }
});

class ApiError extends Error {
  constructor(message, status = 0) {super(message);this.status = status;}
}
async function api(path, {method = 'GET', data, file, signal} = {}) {
  const epoch = sessionEpoch;
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), file ? 60000 : 15000);
  const options = {method, credentials:'same-origin', signal:signal || controller.signal, headers:{Accept:'application/json'}};
  if (file) {options.body = file;options.headers['Content-Type'] = file.type || 'application/octet-stream';options.headers['X-Filename'] = encodeURIComponent(file.name || 'checkin.jpg');}
  else if (method !== 'GET') options.body = new URLSearchParams(data || {});
  try {
    const response = await fetch(`/api${path}`, options);
    let payload;
    try {payload = await response.json();} catch {throw new ApiError('服务返回了无效内容，请稍后重试。', response.status);}
    if (!response.ok) {
      if (response.status === 401 && user && epoch === sessionEpoch) expireSession();
      throw new ApiError(payload.error || '请求未能完成，请重试。', response.status);
    }
    return payload;
  } catch (error) {
    if (error instanceof ApiError) throw error;
    throw new ApiError(error.name === 'AbortError' ? '连接超时，请检查网络后重试。' : '暂时连接不到服务，请检查网络后重试。');
  } finally {clearTimeout(timer);}
}
function toast(message) {
  text('toast', message);$('toast').hidden = false;
  clearTimeout(toastTimer);toastTimer = setTimeout(() => {$('toast').hidden = true;}, 3800);
}
function connectionError(error) {
  if (!user || error.status === 401) return;
  text('connection-message', `${error.message} 已显示最后保存的进度；连接恢复后继续。`);
  $('connection-banner').hidden = false;
  updateActivity();
}
function connectionGood() {$('connection-banner').hidden = true;}
const WOOD_AUTO_KEY = 'xunli_wood_auto', WOOD_INTERVAL_KEY = 'xunli_wood_interval_sec';
const clampWoodInterval = value => {const n = Math.round(Number(value));return Number.isFinite(n) && n >= 1 ? Math.min(3600, n) : 10;};
let woodAutoEnabled = true, woodIntervalSec = 10, woodAutoTimer = null, woodAutoActiveMs = 0;
try {
  const savedAuto = localStorage.getItem(WOOD_AUTO_KEY);
  if (savedAuto === '0' || savedAuto === '1') woodAutoEnabled = savedAuto === '1';
  const savedInterval = localStorage.getItem(WOOD_INTERVAL_KEY);
  if (savedInterval !== null) woodIntervalSec = clampWoodInterval(savedInterval);
} catch { /* Storage may be disabled in private contexts. */ }
function syncWoodAuto(reset = false) {
  const toggle = $('wood-auto-toggle'), input = $('wood-interval'), caption = $('wood-caption');
  if (toggle) {
    toggle.textContent = `自动敲 · ${woodAutoEnabled ? '开' : '关'}`;
    toggle.setAttribute('aria-pressed', String(woodAutoEnabled));
  }
  if (input) {
    input.disabled = !woodAutoEnabled;
    if (document.activeElement !== input) input.value = String(woodIntervalSec);
  }
  if (caption) caption.textContent = woodAutoEnabled ? `每 ${woodIntervalSec} 秒自动敲 · 也可手动敲` : '敲一声木鱼，安心当下';
  const shouldRun = Boolean(user && !pageLeaving && !document.hidden && currentView === 'journey' && woodAutoEnabled);
  const targetMs = woodIntervalSec * 1000;
  if (!shouldRun) {
    if (woodAutoTimer !== null) {clearInterval(woodAutoTimer);woodAutoTimer = null;woodAutoActiveMs = 0;}
    return;
  }
  if (reset || woodAutoTimer === null || woodAutoActiveMs !== targetMs) {
    if (woodAutoTimer !== null) clearInterval(woodAutoTimer);
    woodAutoActiveMs = targetMs;
    woodAutoTimer = setInterval(() => {
      if (!user || pageLeaving || document.hidden || currentView !== 'journey' || !woodAutoEnabled) return;
      $('wood')?.dispatchEvent(new CustomEvent('wood-strike'));
    }, targetMs);
  }
}
function isWalking() {return Boolean(user && state?.started && !state?.firstRun && !paused && !pageLeaving && journeyVisible(document.hidden,progressWindow.isVisible()));}
function updateActivity() {
  const active = isWalking();
  audio.setActive(active && !document.hidden);
  syncWoodAuto();
  const caption = !state?.started || state?.firstRun ? '待出发' : paused ? '歇脚中' : !journeyVisible(document.hidden,progressWindow.isVisible()) ? '已停步' : !$('connection-banner').hidden ? '连接中断' : !state?.targetId ? '已圆满' : '行脚中';
  text('running-indicator',caption);$('running-indicator').classList.toggle('paused',!active || !$('connection-banner').hidden || !state?.targetId);
  text('pause-toggle',paused ? '▷ 继续行脚' : 'Ⅱ 暂停片刻');$('pause-toggle').setAttribute('aria-pressed',String(paused));
  text('progress-window-open',progressWindow.isOpen() ? '▣ 小窗已开' : '▣ 小窗');
  $('progress-window-open').setAttribute('aria-pressed',String(progressWindow.isOpen()));
  progressWindow.update(user && state ? {
    name:temples.get(state.targetId)?.name,status:caption,started:state.started && !state.firstRun,
    target:Boolean(state.targetId),legKm:state.legKm,legTotal:state.legTotal,
    ratio:state.ratio,day:state.day,secondsForRest:state.secondsForRest
  } : {});
}
function stopBeacon() {
  if (!user || !state?.started) return;
  const body = new URLSearchParams({tabId, active:'false'});
  if (navigator.sendBeacon) navigator.sendBeacon('/api/journey/heartbeat', body);
  else fetch('/api/journey/heartbeat',{method:'POST',body,credentials:'same-origin',keepalive:true}).catch(() => {});
}
function expireSession() {
  previousUserId = user?.id;
  resumeDialog = document.querySelector('dialog[open]')?.id || null;
  if (user?.username) $('auth-username').value = user.username;
  showAuth('登录已过期，请重新登录。刚才填写的内容会保留。');
}
function showAuth(message = '') {
  sessionEpoch++;journeyMap.hidePreview();
  document.querySelectorAll('dialog[open]').forEach(dialog => dialog.close());
  user = null;paused = false;audio.setActive(false);syncWoodAuto();progressWindow.close();
  $('navigation').hidden = true;$('account-actions').hidden = true;$('app-screen').hidden = true;$('auth-screen').hidden = false;
  text('auth-error',message);$('auth-password').value = '';
  setAuthMode('login',false);
}
function setAuthMode(mode, clearError = true) {
  authMode = mode;
  $('login-tab').setAttribute('aria-selected',String(mode === 'login'));
  $('register-tab').setAttribute('aria-selected',String(mode === 'register'));
  text('auth-kicker',mode === 'login' ? '欢迎归来' : '初次相逢');
  text('auth-title',mode === 'login' ? '继续你的山河之旅' : '开启自己的山河之旅');
  text('auth-submit',mode === 'login' ? '登录，继续行脚 →' : '注册，从此出发 →');
  $('auth-password').autocomplete = mode === 'login' ? 'current-password' : 'new-password';
  if (clearError) text('auth-error','');
}
async function loadJourney(authenticatedUser) {
  const epoch = ++sessionEpoch;
  const restoreDialogId = previousUserId === authenticatedUser.id ? resumeDialog : null;
  const [nextCatalog,nextState] = await Promise.all([catalog ? Promise.resolve(catalog) : api('/catalog'),api('/state')]);
  if (epoch !== sessionEpoch) return;
  if (previousUserId && previousUserId !== authenticatedUser.id) {
    resumeDialog = null;
    $('manual-form').reset();$('image-form').reset();$('health-form').reset();
    $('import-preview-form').hidden = true;setImportMode('manual');
  }
  user = authenticatedUser;previousUserId = user.id;catalog = nextCatalog;
  temples = new Map(catalog.temples.map(temple => [temple.id,temple]));
  albumKey = '';preferencesKey = '';lastStateTime = 0;state = null;
  text('username',user.username);
  $('auth-screen').hidden = true;$('app-screen').hidden = false;$('navigation').hidden = false;$('account-actions').hidden = false;
  $('restore-session').hidden = true;$('auth-password').value = '';connectionGood();
  journeyMap.setCatalog(catalog);applyState(nextState);setView('journey');
  resumeDialog = null;
  if (restoreDialogId === 'city-dialog') {renderCities();$('city-dialog').showModal();}
  else if (nextState.firstRun || !nextState.started) openCity();
  else if (restoreDialogId && $(restoreDialogId)) $(restoreDialogId).showModal();
  heartbeat.tick();
}
function applyState(next) {
  if (!next || !user) return;
  const stamp = typeof next.serverTime === 'number' ? next.serverTime : Date.parse(next.serverTime);
  if (Number.isFinite(stamp) && stamp < lastStateTime) return;
  if (Number.isFinite(stamp)) lastStateTime = stamp;
  const previousVisited = state ? new Set(state.visited) : null;
  state = next;
  const target = temples.get(state.targetId), last = temples.get(state.lastVisitedId);
  const ratio = Math.max(0,Math.min(1,numeric(state.ratio))), percentage = Math.round(ratio * 100);
  text('phase-label',state.phase?.label || '山河无言，步履有声');
  text('journey-day',`行脚第 ${integer(Math.max(1,numeric(state.day)))} 日`);
  text('calendar-date',new Intl.DateTimeFormat('zh-CN',{month:'long',day:'numeric',weekday:'long'}).format(new Date()));
  text('destination-location',target ? `${target.province} · ${target.city}` : state.started ? '一程山河 · 已然圆满' : '请选择出发城市');
  text('destination-heading',target?.name || (state.started ? '古刹皆相逢' : '山河，在前方'));
  text('destination-feature',target?.feature || (state.started ? '山河走遍，心中自有回响。' : '一程山水，一程自在。'));
  text('leg-km',decimal(state.legKm));text('leg-total',decimal(state.legTotal));
  $('progress-fill').style.width = `${percentage}%`;$('journey-progress').setAttribute('aria-valuenow',String(percentage));text('progress-percent',`${percentage}%`);
  text('target-eta',target ? `约 ${formatETA(numeric(state.secondsToTarget))}抵达` : '山河，来日再相逢');
  text('home-city',state.homeCity ? `${state.homeCity}出发` : '尚未出发');
  document.querySelectorAll('[data-speed]').forEach(button=> {const selected=Number(button.dataset.speed) === numeric(state.speedMode);button.classList.toggle('selected',selected);button.setAttribute('aria-pressed',String(selected));});
  text('speed-caption',`${state.speedCaption || ''} · 步幅 ${decimal(numeric(state.stride) * 100)} cm`);
  text('total-km',decimal(state.totalKm));text('today-steps',integer(state.todaySteps));text('total-steps',integer(state.totalSteps));text('kcal',integer(state.kcal));
  text('album-count',(state.visited || []).length);text('map-visited',`已访 ${(state.visited || []).length} / ${catalog.temples.length} 处胜境`);
  text('map-caption',state.targetId ? `余下 ${decimal(state.remainingKm)} 公里，约 ${formatETA(numeric(state.secondsForRest))}。` : state.started ? '走遍山河古刹，收下此刻圆满。' : '从脚下的城市，到远方的古刹。');
  text('footer-streak',numeric(state.streak) > 1 ? `连续行脚 ${integer(state.streak)} 日` : '');
  const prefs = JSON.stringify(state.preferences);
  if (preferencesKey !== prefs) {preferencesKey=prefs;audio.setPreferences(state.preferences);}
  text('sound-toggle',`木鱼声 · ${state.preferences?.sound ? '开' : '关'}`);$('sound-toggle').setAttribute('aria-pressed',String(Boolean(state.preferences?.sound)));
  text('music-toggle',`山间清音 · ${state.preferences?.music ? '开' : '关'}`);$('music-toggle').setAttribute('aria-pressed',String(Boolean(state.preferences?.music)));
  if (last) {
    const visit = (state.visits || []).find(item=>item.templeId===last.id);
    $('arrival-image').hidden = false;$('arrival-empty').hidden = true;$('arrival-open').disabled = false;
    setTemplePhoto($('arrival-image'),last);
    text('arrival-day',visit ? `第 ${integer(visit.day)} 日抵达` : '已抵达');text('arrival-location',`${last.province} · ${last.city}`);text('arrival-name',last.name);text('arrival-blurb',last.blurb?.split('\n')[0] || '');
  } else {
    $('arrival-image').hidden = true;$('arrival-image').removeAttribute('src');delete $('arrival-image').dataset.templeId;$('arrival-empty').hidden = false;$('arrival-open').disabled = true;
    text('arrival-day','静候初逢');text('arrival-location','第一座古刹 · 正在前方');text('arrival-name','有缘，自会相见');text('arrival-blurb','每到一座古刹，收下一幅山水，记住一段来历。');
  }
  journeyMap.update(state);renderAlbum();updateActivity();
  if (previousVisited) {
    const arrived = (state.visited || []).filter(id=>!previousVisited.has(id));
    if (arrived.length) toast(`抵达${temples.get(arrived.at(-1))?.name || '一座古刹'}，已收入行脚册。`);
  }
}
function renderAlbum() {
  const key=JSON.stringify([state.visited,state.targetId,state.visits,state.route,state.checkins]);
  if (key===albumKey) return;
  albumKey=key;
  const visited=new Set(state.visited || []);
  const checkins=state.checkins || {};
  const ordered=[...(state.route || []),...catalog.temples.map(t=>t.id)];
  const unique=[...new Set(ordered)].map(id=>temples.get(id)).filter(Boolean);
  const checkinCount=Object.keys(checkins).length;
  text('album-summary',`已相逢 ${visited.size} 处${checkinCount?` · 已打卡 ${checkinCount} 处`:''} · 还有 ${catalog.temples.length - visited.size} 处静候脚步`);
  $('album-grid').innerHTML = unique.map(temple=> {
    const arrived=visited.has(temple.id),visit=(state.visits || []).find(v=>v.templeId===temple.id);
    const checkedIn=Object.hasOwn(checkins,temple.id);
    const status=arrived?`第 ${integer(visit?.day || 1)} 日抵达`:temple.id===state.targetId?'正前往':'待相逢';
    return `<button class="album-card ${arrived?'':'locked'}" data-temple="${e(temple.id)}" type="button">${checkedIn?'<span class="album-checkin-badge">已打卡</span>':''}<img data-temple-photo src="${templePhotoURL(temple.id)}" alt="${e(photoAlt(temple))}" loading="lazy"><div class="album-card-copy"><div class="album-card-top"><h3>${e(temple.name)}</h3><span class="album-status">${e(status)}</span></div><p>${e(temple.province)} · ${e(temple.city)}</p><p class="card-feature">${e(temple.feature)}</p></div></button>`;
  }).join('');
}
function setView(view) {
  currentView=view;journeyMap.hidePreview();$('journey-view').hidden=view!=='journey';$('album-view').hidden=view!=='album';
  text('page-title',view==='album'?'走过的路，皆是风景。':'今日，亦在途中。');
  document.querySelectorAll('[data-view]').forEach(button=>{const active=button.dataset.view===view;button.classList.toggle('selected',active);if(active)button.setAttribute('aria-current','page');else button.removeAttribute('aria-current');});
  syncWoodAuto();
}
function renderTempleCheckin(id) {
  const temple=temples.get(id);
  const visited=new Set(state?.visited || []).has(id);
  $('temple-checkin-locked').hidden=visited;
  $('temple-checkin-unlocked').hidden=!visited;
  if (!visited || !temple) {
    $('temple-checkin-preview').hidden=true;
    $('temple-checkin-image').removeAttribute('src');
    return;
  }
  const stamp=state?.checkins?.[id];
  if (stamp) {
    const url=`/api/checkins/${encodeURIComponent(id)}?v=${encodeURIComponent(stamp)}`;
    text('temple-checkin-time',`云端打卡留影 · ${stamp}`);
    text('temple-checkin-open','重新打卡');
    $('temple-checkin-image').src=url;
    $('temple-checkin-image').alt=`${temple.name}云上打卡留影`;
    $('temple-checkin-download').href=url;
    $('temple-checkin-download').download=`云上打卡-${temple.name}.jpg`;
    $('temple-checkin-preview').hidden=false;
  } else {
    text('temple-checkin-time','上传照片，将人像融入此寺实景并同步到云端');
    text('temple-checkin-open','云上打卡');
    $('temple-checkin-preview').hidden=true;
    $('temple-checkin-image').removeAttribute('src');
  }
}
function openTemple(id) {
  const temple=temples.get(id);if(!temple)return;
  activeTempleId=id;
  setTemplePhoto($('temple-image'),temple);
  const photo=Object.hasOwn(templePhotos,id)?templePhotos[id]:null;
  $('temple-photo-credit').hidden=!photo;
  $('temple-photo-credit').innerHTML=photo ? `摄影：${e(photo.author)}${photo.credit?` · ${e(photo.credit)}`:''}<br><a href="${e(photo.sourceUrl)}" target="_blank" rel="noopener noreferrer">Wikimedia Commons 原图</a> · <a href="${e(photo.licenseUrl)}" target="_blank" rel="noopener noreferrer">${e(photo.license)}</a><br>${e(photo.changes)}` : '';
  text('temple-title',temple.name);text('temple-location',`${temple.province} · ${temple.city}`);text('temple-feature',temple.feature);text('temple-blurb',temple.blurb);
  const visit=(state.visits || []).find(v=>v.templeId===id);
  text('temple-visit',visit?`第 ${integer(visit.day)} 日 · 行至 ${decimal(visit.km)} 公里时抵达`:id===state.targetId?'正在前往此处。':'山河有约，静候相逢。');
  renderTempleCheckin(id);
  if (!$('temple-dialog').open) $('temple-dialog').showModal();
}
$('temple-checkin-open').addEventListener('click',()=>{
  if (!activeTempleId) return;
  const temple=temples.get(activeTempleId);
  if (!temple || !new Set(state?.visited || []).has(temple.id)) return;
  checkinStudio.open(temple);
});
$('temple-checkin-delete').addEventListener('click',async()=>{
  if (!activeTempleId) return;
  const button=$('temple-checkin-delete');
  if (button.disabled) return;
  button.disabled=true;
  try {
    await mutate(`/checkins/${encodeURIComponent(activeTempleId)}/delete`,{});
    connectionGood();
    renderTempleCheckin(activeTempleId);
    toast('已删除这张云上打卡照。');
  } catch (error) {
    connectionError(error);
    toast(error.message);
  } finally {
    button.disabled=false;
  }
});
function openCity() {
  if (!catalog) return;
  selectedCity=state?.firstRun?'':state?.homeCity || '';
  text('city-title',state?.firstRun || !state?.started?'从哪里出发？':'换一座出发城市');
  text('city-note',state?.firstRun || !state?.started?'选一座熟悉的城市，开启自己的行脚路线。':'尚未抵达第二座寺时，更改起点会重新计算初程；已有的多寺到访记录会保留。');
  $('city-search').value='';text('city-error','');renderCities();
  if (!$('city-dialog').open) $('city-dialog').showModal();
}
function renderCities() {
  const cities=filterCities(catalog.cities,$('city-search').value);
  $('city-list').innerHTML=cities.length ? cities.map(city=>`<button class="city-button ${city.name===selectedCity?'selected':''}" type="button" data-city="${e(city.name)}" aria-pressed="${city.name===selectedCity}"><span>${e(city.name)}</span><small>${e(city.province)}</small></button>`).join(''):'<p class="no-results">没有找到这座城市，试试省份名称。</p>';
  text('city-selection',selectedCity?`已选择：${selectedCity}`:'尚未选择城市');$('city-submit').disabled=!selectedCity;
}
function setImportMode(mode) {
  importMode=mode;
  for(const kind of ['manual','image','health']) $(`${kind}-form`).hidden=kind!==mode;
  $('import-preview-form').hidden=true;
  document.querySelectorAll('[data-import]').forEach(button=>button.setAttribute('aria-selected',String(button.dataset.import===mode)));
  text('backfill-error','');
}
async function submitAction(button, errorId, action) {
  if(button.disabled)return;
  button.disabled=true;mutationCount++;text(errorId,'');
  try {await action();connectionGood();} catch(error) {text(errorId,error.message);if(!error.status)connectionError(error);}
  finally {mutationCount--;button.disabled=false;updateActivity();}
}
async function mutate(path,data) {
  const epoch=sessionEpoch,result=await api(path,{method:'POST',data});
  if(epoch===sessionEpoch)applyState(result);
  return result;
}
const heartbeat=createHeartbeatController({
  isActive:()=>isWalking() && mutationCount===0,
  request:async()=>{const epoch=sessionEpoch;const result=await api('/journey/heartbeat',{method:'POST',data:{tabId,active:'true'}});if(epoch===sessionEpoch && !isWalking())stopBeacon();return epoch===sessionEpoch?result:null;},
  onState:next=>{if(next){connectionGood();applyState(next);}},
  onError:connectionError
});

if (location.search && /(?:^|[?&])(password|username)=/i.test(location.search)) {
  history.replaceState(null, '', location.pathname + location.hash);
}
$('login-tab').addEventListener('click',()=>setAuthMode('login'));
$('register-tab').addEventListener('click',()=>setAuthMode('register'));
$('auth-form').addEventListener('submit',event=> {
  event.preventDefault();
  submitAction($('auth-submit'),'auth-error',async()=> {
    const result=await api(`/auth/${authMode}`,{method:'POST',data:new FormData(event.currentTarget)});
    try {await loadJourney(result.user);}
    catch(error) {setAuthMode('login',false);$('restore-session').hidden=false;throw error;}
  });
});
$('auth-submit').disabled=false;
$('logout').addEventListener('click',async()=> {
  const button=$('logout');if(button.disabled)return;button.disabled=true;stopBeacon();
  try {await api('/auth/logout',{method:'POST'});resumeDialog=null;previousUserId=null;state=null;showAuth();$('auth-form').reset();document.querySelectorAll('dialog form').forEach(form=>form.reset());toast('已退出，山河下次再见。');}
  catch(error){if(user)connectionError(error);else text('auth-error',error.message);}
  finally{button.disabled=false;}
});
$('restore-session').addEventListener('click',restoreSession);
$('progress-window-open').addEventListener('click',async () => {
  const button=$('progress-window-open');if(button.disabled || !user)return;
  button.disabled=true;
  try {await progressWindow.open();}
  catch(error) {
    text('progress-window-error',error.message?.includes('HTTPS') || error.message?.includes('浏览器') ? error.message : '小窗未能打开。请允许浏览器打开画中画窗口，然后重试。');
    if(user && !$('progress-window-help').open)$('progress-window-help').showModal();
  } finally {button.disabled=false;}
});
$('connection-retry').addEventListener('click',async()=> {
  const button=$('connection-retry');button.disabled=true;
  try {const epoch=sessionEpoch,next=await api('/state');if(epoch===sessionEpoch){connectionGood();applyState(next);heartbeat.tick();}}
  catch(error){connectionError(error);}finally{button.disabled=false;}
});
for(const button of document.querySelectorAll('[data-view]'))button.addEventListener('click',()=>setView(button.dataset.view));
$('album-open').addEventListener('click',()=>{setView('album');$('page-title').scrollIntoView({block:'start',behavior:matchMedia('(prefers-reduced-motion: reduce)').matches?'instant':'smooth'});});
$('arrival-open').addEventListener('click',()=>openTemple(state.lastVisitedId));
$('album-grid').addEventListener('click',event=> {const item=event.target.closest('[data-temple]');if(item)openTemple(item.dataset.temple);});
$('city-open').addEventListener('click',openCity);
$('city-search').addEventListener('input',renderCities);
$('city-list').addEventListener('click',event=> {const button=event.target.closest('[data-city]');if(button){selectedCity=button.dataset.city;renderCities();}});
$('city-form').addEventListener('submit',event=>{event.preventDefault();if(!selectedCity)return;submitAction($('city-submit'),'city-error',async()=>{await mutate('/journey/start',{city:selectedCity});$('city-dialog').close();toast(`从${selectedCity}出发，山河有约。`);heartbeat.tick();});});
$('profile-open').addEventListener('click',()=>{if(!state)return;$('height').value=state.height;$('weight').value=state.weight;text('profile-error','');text('body-note',`身高用于估算步幅，体重用于估算热量。当前步频约 ${integer(state.cadence)} 步/分，步速 ${decimal(state.paceKmh)} 公里/小时。`);$('profile-dialog').showModal();});
$('profile-form').addEventListener('submit',event=>{event.preventDefault();submitAction(event.currentTarget.querySelector('[type=submit]'),'profile-error',async()=>{await mutate('/journey/body',new FormData(event.currentTarget));$('profile-dialog').close();toast('行脚设置已保存。');});});
for(const button of document.querySelectorAll('[data-speed]'))button.addEventListener('click',async()=>{if(button.disabled)return;button.disabled=true;try{await mutate('/journey/speed',{mode:button.dataset.speed});connectionGood();}catch(error){connectionError(error);toast(error.message);}finally{button.disabled=false;}});
$('pause-toggle').addEventListener('click',()=>{paused=!paused;if(paused)stopBeacon();else heartbeat.tick();updateActivity();});
for(const preference of ['sound','music'])$(`${preference}-toggle`).addEventListener('click',async()=>{audio.unlock();const button=$(`${preference}-toggle`);if(button.disabled || !state)return;button.disabled=true;try{await mutate('/journey/preferences',{sound:String(preference==='sound'?!state.preferences?.sound:Boolean(state.preferences?.sound)),music:String(preference==='music'?!state.preferences?.music:Boolean(state.preferences?.music))});connectionGood();}catch(error){connectionError(error);toast(error.message);}finally{button.disabled=false;}});
$('backfill-open').addEventListener('click',()=>{text('backfill-error','');if(!$('health-date').value){const now=new Date();$('health-date').value=`${now.getFullYear()}-${String(now.getMonth()+1).padStart(2,'0')}-${String(now.getDate()).padStart(2,'0')}`;}$('backfill-dialog').showModal();});
for(const button of document.querySelectorAll('[data-import]'))button.addEventListener('click',()=>setImportMode(button.dataset.import));
async function saveSteps(form) {
  const value=new FormData(form).get('steps');
  await mutate('/journey/backfill',{steps:value});
  $('backfill-dialog').close();form.reset();setImportMode('manual');toast(`记下 ${integer(value)} 步，继续前行。`);
}
for(const id of ['manual-form','import-preview-form'])$(id).addEventListener('submit',event=>{event.preventDefault();submitAction(event.currentTarget.querySelector('[type=submit]'),'backfill-error',()=>saveSteps(event.currentTarget));});
for(const kind of ['image','health'])$(`${kind}-form`).addEventListener('submit',event=> {
  event.preventDefault();const form=event.currentTarget;
  submitAction(form.querySelector('[type=submit]'),'backfill-error',async()=>{
    const file=$(`${kind}-file`).files[0];if(!file)throw new Error('请先选择文件。');
    if(file.size>20*1024*1024)throw new Error('文件超过 20 MB，请选择更小的文件。');
    const query=kind==='health'?`?date=${encodeURIComponent($('health-date').value)}`:'';
    const preview=await api(`/import/${kind}${query}`,{method:'POST',file});
    if(!user)return;
    form.hidden=true;$('import-preview-form').hidden=false;$('confirmed-steps').value=Math.max(0,Math.round(numeric(preview.steps)));
    text('import-preview-note',[preview.note,preview.source?`来源：${preview.source}`:'',preview.confidence!=null?`识别置信度：${Math.round(numeric(preview.confidence)*100)}%`:'','请核对步数。确认后才会计入行脚，重复导入会重复增加。'].filter(Boolean).join(' '));
    const source=preview.preview;
    if(typeof source==='string' && /^data:image\/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+$/.test(source)){$('import-preview-image').src=source;$('import-preview-image').hidden=false;}else{$('import-preview-image').hidden=true;$('import-preview-image').removeAttribute('src');}
    $('confirmed-steps').focus();
  });
});
$('import-back').addEventListener('click',()=>setImportMode(importMode));
$('reset-open').addEventListener('click',()=>{text('reset-error','');$('reset-dialog').showModal();});
$('reset-confirm').addEventListener('click',()=>submitAction($('reset-confirm'),'reset-error',async()=>{stopBeacon();await mutate('/journey/reset',{confirm:'true'});$('reset-dialog').close();$('profile-dialog').close();paused=false;openCity();toast('旧卷收起，新程从这里开始。');}));
for(const button of document.querySelectorAll('[data-close]'))button.addEventListener('click',()=>$(button.dataset.close).close());
for(const dialog of document.querySelectorAll('dialog'))dialog.addEventListener('click',event=>{if(event.target===dialog){const rect=dialog.getBoundingClientRect();if(event.clientX<rect.left || event.clientX>rect.right || event.clientY<rect.top || event.clientY>rect.bottom)dialog.close();}});
// Loading a page never opens an audio device. Only a user's gesture may unlock it.
document.addEventListener('pointerdown',()=>audio.unlock(),{passive:true});
document.addEventListener('keydown',event=>{if(['Enter',' '].includes(event.key))audio.unlock();});
$('wood-auto-toggle').addEventListener('click',()=>{
  audio.unlock();
  woodAutoEnabled=!woodAutoEnabled;
  try {localStorage.setItem(WOOD_AUTO_KEY,woodAutoEnabled?'1':'0');} catch {}
  syncWoodAuto(true);
});
function commitWoodInterval(normalize) {
  const input=$('wood-interval');
  const raw=input.value.trim();
  if (!raw && !normalize) return;
  const parsed=Number(raw);
  if (!normalize && (!Number.isInteger(parsed) || parsed<1 || parsed>3600)) return;
  woodIntervalSec=raw==='' ? woodIntervalSec : clampWoodInterval(parsed);
  if (normalize) input.value=String(woodIntervalSec);
  try {localStorage.setItem(WOOD_INTERVAL_KEY,String(woodIntervalSec));} catch {}
  syncWoodAuto(true);
}
$('wood-interval').addEventListener('input',()=>commitWoodInterval(false));
$('wood-interval').addEventListener('change',()=>commitWoodInterval(true));
$('wood-interval').addEventListener('blur',()=>commitWoodInterval(true));
$('wood-interval').addEventListener('keydown',event=>{if(event.key==='Enter'){event.preventDefault();event.currentTarget.blur();}});
$('wood').addEventListener('wood-hit',event=>{audio.hit(Boolean(event.detail?.manual));if(event.detail?.manual)syncWoodAuto(true);});
document.addEventListener('visibilitychange',()=>{if(!isWalking())stopBeacon();else heartbeat.tick();updateActivity();});
window.addEventListener('pagehide',()=>{pageLeaving=true;stopBeacon();syncWoodAuto();progressWindow.close();});
window.addEventListener('pageshow',()=>{pageLeaving=false;updateActivity();heartbeat.tick();});
window.addEventListener('online',()=>heartbeat.tick());
syncWoodAuto();
// While visible, the PiP window drives the same controller to avoid background timer throttling.
setInterval(()=>{if(!progressWindow.isVisible())heartbeat.tick();},2000);
async function restoreSession() {
  $('restore-session').disabled=true;
  try {const result=await api('/auth/me');await loadJourney(result.user);}
  catch(error){if(error.status===401)showAuth();else{showAuth(error.message);$('restore-session').hidden=false;}}
  finally{$('restore-session').disabled=false;}
}
restoreSession();

import {escapeHTML as e, projectPoint} from './helpers.js';
import {templePhotoURL, templePhotos} from './temple-photos.js';

import {provinces,southSea} from './provinces.js';

const width=760,height=545;
// Hand-placed label centres leave room for coastal cities and dense routes.
const centres={
  新疆:[175,177],西藏:[154,300],内蒙古:[494,177],青海:[292,277],甘肃:[350,233],
  宁夏:[423,260],陕西:[456,275],四川:[362,343],云南:[356,447],贵州:[433,391],
  广西:[466,445],广东:[551,445],海南:[490,505],重庆:[447,356],湖南:[504,391],
  湖北:[508,342],河南:[518,310],安徽:[555,330],江苏:[598,301],浙江:[610,374],
  福建:[593,400],江西:[554,389],山东:[575,263],山西:[495,255],河北:[534,259],
  北京:[532,200],天津:[573,227],辽宁:[610,188],吉林:[658,152],黑龙江:[639,80],
  上海:[662,325],台湾:[610,443],香港:[574,468],澳门:[525,484]
};
const pigments=['jade','sage','mist-green','sage','jade','sage','jade','mist-green',
  'sage','jade','mist-green','sage','jade','mist-green','sage','jade','mist-green',
  'sage','jade','mist-green','jade','sage','jade','mist-green','sage','jade',
  'mist-green','sage','mist-green','jade','sage','jade','sage','mist-green'];
const projection=item=>projectPoint(item.lon,item.lat);

function drawLand(land,sea) {
  land.innerHTML=provinces.map(({name,d},i)=>
    `<path class="province" data-region="${name}" fill="url(#${pigments[i]})" d="${d}"/>`).join('');
  sea.innerHTML=`<rect width="89" height="103" rx="2" fill="#f6f3e9" stroke="#99ac9f"/>
    <g clip-path="url(#sea-frame)"><path fill="#c4d4c5" stroke="#759388" stroke-width=".6" d="${southSea.islands}"/>
    <path fill="#789488" stroke="#789488" stroke-width=".8" d="${southSea.dashes}"/></g>
    <text x="44.5" y="98" text-anchor="middle">南海诸岛</text>`;
}

function drawNames({catalog,state,layer,screen,labels,callout,compact,zoom}) {
  const used=[],names=[];
  const box=(x,y,w,h)=>({x,y,w,h});
  const free=b=>b.x>b.w/2 && b.x<width-b.w/2 && b.y>b.h/2 && b.y<height-b.h/2 &&
    !used.some(a=>Math.abs(a.x-b.x)*2<a.w+b.w && Math.abs(a.y-b.y)*2<a.h+b.h);
  if(zoom===1)used.push(box(710,471,92,108));
  for(const t of catalog.temples)used.push(box(...screen(projection(t)),11,11));
  const target=catalog.temples.find(t=>t.id===state.targetId);
  callout.innerHTML='';
  if(target) {
    const [x,y]=screen(projection(target)), title=target.name;
    if(x>=0 && x<=width && y>=0 && y<=height) {
      const size=compact?24:16,w=title.length*size+20,h=size+12;
      const cx=clamp(x,w/2+2,width-w/2-2);
      const above=box(cx,y-16-h/2,w+5,h+5),below=box(cx,y+16+h/2,w+5,h+5);
      const left=box(x-16-w/2,y,w+5,h+5),right=box(x+16+w/2,y,w+5,h+5);
      // Try offsets beyond a dense cluster before covering any temple dots.
      const candidates=[above,below,left,right];
      for(const offset of [24,48,72]){
        for(const sign of [1,-1]){
          candidates.push(box(cx+sign*offset,above.y,w+5,h+5),box(cx+sign*offset,below.y,w+5,h+5),
            box(cx,above.y-offset,w+5,h+5),box(cx,below.y+offset,w+5,h+5));
        }
      }
      const b=candidates.find(free) || (above.y>h/2?above:below);
      used.push(b);
      callout.innerHTML=`<path d="M${x} ${y}L${b.x} ${b.y}" stroke="var(--red)" stroke-width="1.5"/>
        <rect x="${b.x-w/2}" y="${b.y-h/2}" width="${w}" height="${h}" rx="4"/>
        <text x="${b.x}" y="${b.y}" dy=".35em" font-size="${size}">${e(title)}</text>`;
    }
  }
  if(layer==='province'){
    for(const [name,point] of Object.entries(centres)){
      const [x,y]=screen(point), large=['西藏','新疆','青海','内蒙古','黑龙江','四川'].includes(name);
      const size=compact?(large?25:22):(large?17:14);
      const b=[[0,0],[0,-4],[0,4],[-5,0],[5,0],[-8,-5],[8,5],[0,-9],[0,9]]
        .map(([u,v])=>box(x+u,y+v,name.length*(size+1)+2,size+1)).find(free);
      if(!b)continue;
      used.push(b);
      names.push(`<text x="${b.x}" y="${b.y}" dy=".35em" font-size="${size}">${name}</text>`);
    }
  }else{
    const size=compact?23:15;
    const priority=[state.homeCity,'北京','上海','成都','广州','杭州','拉萨','西安','武汉','昆明','南京','台北','哈尔滨','重庆','西宁','敦煌','乌鲁木齐'];
    const rank=c=>priority.includes(c.name)?priority.indexOf(c.name):priority.length;
    for(const city of [...(catalog.cities||[])].sort((a,b)=>rank(a)-rank(b))){
      const [x,y]=screen(projection(city)),w=city.name.length*size+6,h=size+4;
      if(x<0||y<0||x>width||y>height)continue;
      const dx=w/2+7,dy=h/2+7;
      const b=[[dx,0],[-dx,0],[0,-dy],[0,dy],[dx,dy],[-dx,-dy],[dx,-dy],[-dx,dy]].map(([u,v])=>box(x+u,y+v,w,h)).find(free);
      if(!b)continue;
      used.push(b,box(x,y,8,8));
      names.push(`<circle cx="${x}" cy="${y}" r="3"/><text x="${b.x}" y="${b.y}" dy=".35em" font-size="${size}">${e(city.name)}</text>`);
    }
  }
  labels.innerHTML=names.join('');
}

const coordinates=points=>points.map(([x,y])=>`${x.toFixed(2)},${y.toFixed(2)}`).join(' ');
const clamp=(value,min,max)=>Math.max(min,Math.min(max,value));
export function previewPosition(point,viewport,card) {
  const left=point.x+18+card.width<=viewport.width-8?point.x+18:point.x-card.width-18;
  return {left:clamp(left,8,Math.max(8,viewport.width-card.width-8)),top:clamp(point.y-card.height/2,8,Math.max(8,viewport.height-card.height-8))};
}

export function createJourneyMap({root,onOpen}) {
  const svg=root.querySelector('svg'),land=root.querySelector('#map-outlines'),routes=root.querySelector('#map-routes'),pins=root.querySelector('#map-points');
  const card=root.querySelector('.map-preview'),image=card.querySelector('img');
  const name=card.querySelector('.map-preview-name'),location=card.querySelector('.map-preview-location'),status=card.querySelector('.map-preview-status'),credit=card.querySelector('.map-preview-credit');
  const nearby=card.querySelector('.map-nearby');
  const doc=root.ownerDocument,host=doc.defaultView;
  let catalog={temples:[],cities:[]},state={},key='',activeId=null,pinElements=new Map(),hideTimer,pointer=null;
  const terrain=root.querySelector('#map-terrain'),labels=root.querySelector('#map-labels'),callout=root.querySelector('#map-callout');
  const sea=root.querySelector('#map-sea'),scenery=root.querySelector('#map-scenery');
  const province=root.querySelector('#map-province'),city=root.querySelector('#map-city');
  const plus=root.querySelector('#map-plus'),minus=root.querySelector('#map-minus'),reset=root.querySelector('#map-reset');
  let zoom=1,dx=0,dy=0,layer='province';
  const screen=([x,y])=>[x*zoom+dx,y*zoom+dy];
  function redraw() {
    dx=clamp(dx,width*(1-zoom),0);dy=clamp(dy,height*(1-zoom),0);
    terrain.setAttribute('transform',`translate(${dx} ${dy}) scale(${zoom})`);
    const compact=svg.getBoundingClientRect().width<480;
    for(const temple of catalog.temples){
      const [x,y]=screen(projection(temple));
      const pin=pinElements.get(temple.id);
      pin.setAttribute('transform',`translate(${x.toFixed(2)} ${y.toFixed(2)}) scale(${compact?1.4:1})`);
    }
    sea.style.display=scenery.style.display=zoom===1?'':'none';
    svg.classList.toggle('zoomed',zoom>1);
    plus.disabled=zoom>=8;minus.disabled=reset.disabled=zoom===1;
    drawNames({catalog,state,layer,screen,labels,callout,compact,zoom});
    placePreview();
  }
  function changeZoom(next){
    hidePreview();
    const target=catalog.temples.find(t=>t.id===state.targetId);
    const [x,y]=zoom===1 && target?projection(target):[(width/2-dx)/zoom,(height/2-dy)/zoom];
    zoom=clamp(next,1,8);
    dx=width/2-x*zoom;dy=height/2-y*zoom;
    redraw();
  }
  plus.addEventListener('click',()=>changeZoom(zoom*2));
  minus.addEventListener('click',()=>changeZoom(zoom/2));
  reset.addEventListener('click',()=>changeZoom(1));
  for(const [button,mode] of [[province,'province'],[city,'city']]){
    button.addEventListener('click',()=>{
      layer=mode;hidePreview();
      province.setAttribute('aria-pressed',layer==='province');
      city.setAttribute('aria-pressed',layer==='city');
      redraw();
    });
  }
  const statusText=id=>id===state.targetId?'正前往':(state.visited || []).includes(id)?'已抵达':'待相逢';
  function hidePreview() {clearTimeout(hideTimer);activeId=null;card.hidden=true;for(const pin of pinElements.values())pin.classList.remove('previewing');}
  function deferHide() {clearTimeout(hideTimer);hideTimer=host.setTimeout(hidePreview,220);}
  function placePreview() {
    if(!activeId || card.hidden)return;
    const temple=catalog.temples.find(item=>item.id===activeId);if(!temple)return;
    const [x,y]=screen(projection(temple));
    const rect=svg.getBoundingClientRect(),bounds=root.getBoundingClientRect(),scale=Math.min(rect.width/width,rect.height/height);
    const point={x:rect.left-bounds.left+(rect.width-width*scale)/2+x*scale,y:rect.top-bounds.top+(rect.height-height*scale)/2+y*scale};
    const position=previewPosition(point,bounds,{width:card.offsetWidth,height:card.offsetHeight});
    card.style.left=`${position.left}px`;card.style.top=`${position.top}px`;
  }
  function showPreview(id) {
    const temple=catalog.temples.find(item=>item.id===id);if(!temple)return;
    clearTimeout(hideTimer);
    if(activeId!==id) {
      for(const [pinId,pin] of pinElements)pin.classList.toggle('previewing',pinId===id);
      image.src=templePhotoURL(id);image.alt=`${temple.name}的实景照片`;
      name.textContent=temple.name;location.textContent=`${temple.province} · ${temple.city}`;
      const [x,y]=projection(temple);
      const neighbours=catalog.temples.filter(other=>{
        const [u,v]=projection(other);
        return other!==temple && Math.hypot(x-u,y-v)*zoom<13;
      });
      nearby.hidden=!neighbours.length;
      nearby.innerHTML='附近古刹 '+neighbours.map(other=>
        `<button type="button" data-nearby="${e(other.id)}">${e(other.name)}</button>`).join('');
      const photo=templePhotos[id];credit.textContent=photo?`摄影：${photo.author} · ${photo.license}`:'实景照片暂不可用';
    }
    activeId=id;status.textContent=statusText(id);card.hidden=false;placePreview();
  }
  function setCatalog(next) {
    if(catalog===next)return;
    catalog=next;key='';hidePreview();
    zoom=1;dx=dy=0;
    drawLand(land,sea);
    pins.innerHTML=catalog.temples.map(temple=>{
      return `<g class="map-temple" role="button" tabindex="0" data-map-temple="${e(temple.id)}" aria-controls="temple-dialog"><circle class="map-hit-area" r="12"/><circle class="halo" r="8"/><circle class="point" r="3"/></g>`;
    }).join('');
    pinElements=new Map([...pins.querySelectorAll('[data-map-temple]')].map(pin=>[pin.dataset.mapTemple,pin]));
    update(state);
  }
  function update(next) {
    state=next;
    const nextKey=JSON.stringify([state.visited,state.targetId,state.lastVisitedId,state.route]);
    if(nextKey===key)return;
    key=nextKey;const visited=new Set(state.visited || []);
    for(const temple of catalog.temples) {
      const pin=pinElements.get(temple.id);if(!pin)continue;
      const target=temple.id===state.targetId,arrived=visited.has(temple.id);
      pin.classList.toggle('target',target);pin.classList.toggle('visited',arrived);pin.classList.toggle('last-visited',temple.id===state.lastVisitedId);
      pin.querySelector('.point').setAttribute('r',target?4.5:arrived?3.5:3);
      pin.setAttribute('aria-label',`${temple.name}，${temple.province}${temple.city}，${statusText(temple.id)}，查看详情`);
    }
    const byId=new Map(catalog.temples.map(t=>[t.id,t]));
    const route=(state.route || []).map(id=>byId.get(id)).filter(Boolean);
    const line=list=>coordinates(list.map(temple=>projectPoint(temple.lon,temple.lat)));
    routes.innerHTML=`<polyline class="route-line" points="${line(route)}"/>`+route.slice(1).flatMap((temple,i)=>visited.has(temple.id)&&visited.has(route[i].id)?[`<polyline class="route-line route-completed" points="${line([route[i],temple])}"/>`]:[]).join('');
    const target=catalog.temples.find(t=>t.id===state.targetId);
    for(const region of land.querySelectorAll('[data-region]')){
      region.classList.toggle('destination',region.dataset.region===target?.province);
    }
    // Keep the destination clickable even when several sites share a city.
    const current=pinElements.get(state.targetId);
    if(current && pins.lastElementChild!==current && !current.contains(doc.activeElement))pins.append(current);
    redraw();
    if(activeId)showPreview(activeId);
  }
  root.addEventListener('pointerdown',event=>{
    pointer={x:event.clientX,y:event.clientY,type:event.pointerType,moved:false,dx,dy,
      drag:zoom>1 && svg.contains(event.target),id:event.pointerId};
  });
  root.addEventListener('pointermove',event=>{
    if(!pointer || pointer.id!==event.pointerId || event.buttons===0)return;
    const x=event.clientX-pointer.x,y=event.clientY-pointer.y;
    if(Math.hypot(x,y)>5)pointer.moved=true;
    if(!pointer.drag || !pointer.moved)return;
    svg.setPointerCapture(event.pointerId);if(activeId)hidePreview();
    const rect=svg.getBoundingClientRect(),scale=Math.min(rect.width/width,rect.height/height);
    dx=pointer.dx+x/scale;dy=pointer.dy+y/scale;redraw();
  });
  root.addEventListener('pointerup',()=>{if(pointer)pointer.drag=false;});
  root.addEventListener('lostpointercapture',()=>{if(pointer)pointer.drag=false;});
  root.addEventListener('pointercancel',()=>{pointer=null;});
  root.addEventListener('click',event=>{
    const neighbour=event.target.closest('[data-nearby]');
    if(neighbour){hidePreview();onOpen(neighbour.dataset.nearby);return;}
    if(event.target.closest('.map-preview-open') && activeId) {const id=activeId;hidePreview();onOpen(id);return;}
    const pin=event.target.closest('[data-map-temple]');
    if(pin) {
      if(event.detail!==0 && pointer?.moved)return;
      if(event.detail!==0 && (event.pointerType || pointer?.type)==='touch')showPreview(pin.dataset.mapTemple);
      else {hidePreview();onOpen(pin.dataset.mapTemple);}
    } else if(event.target===svg)hidePreview();
  });
  pins.addEventListener('pointerover',event=>{const pin=event.target.closest('[data-map-temple]');if(pin && event.pointerType!=='touch')showPreview(pin.dataset.mapTemple);});
  pins.addEventListener('pointerout',event=>{if(event.pointerType!=='touch' && !event.target.closest('[data-map-temple]')?.contains(event.relatedTarget))deferHide();});
  pins.addEventListener('focusin',event=>{const pin=event.target.closest('[data-map-temple]');if(pin){
    const t=catalog.temples.find(t=>t.id===pin.dataset.mapTemple);
    const [x,y]=screen(projection(t));
    if(x<0||x>width||y<0||y>height){dx+=width/2-x;dy+=height/2-y;redraw();}
    showPreview(pin.dataset.mapTemple);
  }});
  pins.addEventListener('focusout',deferHide);
  card.addEventListener('pointerenter',()=>clearTimeout(hideTimer));card.addEventListener('pointerleave',event=>{if(event.pointerType!=='touch')deferHide();});
  card.addEventListener('focusin',()=>clearTimeout(hideTimer));card.addEventListener('focusout',deferHide);
  root.addEventListener('pointerleave',event=>{if(event.pointerType!=='touch')deferHide();});
  root.addEventListener('keydown',event=>{
    if(event.key==='Escape') {hidePreview();return;}
    if(zoom>1 && ['ArrowLeft','ArrowRight','ArrowUp','ArrowDown'].includes(event.key)){
      event.preventDefault();hidePreview();
      dx+=event.key==='ArrowLeft'?60:event.key==='ArrowRight'?-60:0;
      dy+=event.key==='ArrowUp'?60:event.key==='ArrowDown'?-60:0;
      redraw();return;
    }
    const pin=event.target.closest('[data-map-temple]');
    if(pin && ['Enter',' '].includes(event.key)) {event.preventDefault();hidePreview();onOpen(pin.dataset.mapTemple);}
  });
  image.addEventListener('error',()=>{if(!image.src.endsWith('/photos/unavailable.svg')){image.src='/photos/unavailable.svg';image.alt='实景照片暂不可用';}});
  const observer=new host.ResizeObserver(redraw);observer.observe(root);
  doc.addEventListener('visibilitychange',()=>{hidePreview();pointer=null;});
  return {setCatalog,update,hidePreview};
}

export function escapeHTML(value) {
  return String(value ?? '').replace(/[&<>"']/g, character => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[character]));
}
export function formatETA(seconds) {
  if (!Number.isFinite(Number(seconds)) || Number(seconds) < 0) return '—';
  if (Number(seconds) <= 0) return '即将抵达';
  const minutes = Math.ceil(Number(seconds) / 60);
  if (minutes < 60) return `${minutes} 分钟`;
  return `${Math.floor(minutes / 60)} 小时 ${minutes % 60} 分`;
}
// Two-standard-parallel conic projection fitted to the 760 × 545 map.
// The offline province paths and live journey coordinates share this transform.
const rad = Math.PI / 180;
const parallel1 = Math.sin(25 * rad), parallel2 = Math.sin(47 * rad);
const n = (parallel1 + parallel2) / 2;
export function projectPoint(lon, lat) {
  const rho = Math.sqrt(1 + parallel1 * parallel2 - 2 * n * Math.sin(lat * rad)) / n;
  const angle = n * (lon - 105) * rad;
  return [410 + 900 * rho * Math.sin(angle), 790 * rho * Math.cos(angle) - 810];
}
export function filterCities(cities, query) {
  const normalize = value => String(value).replace(/\s/g, '').toLocaleLowerCase();
  const term = normalize(query);
  if (!term) return cities;
  const stripped = term.replace(/(特别行政区|自治区|自治州|自治县|地区|林区|省|市|盟)/g, '');
  return cities.filter(city => {
    const key = normalize(`${city.province}${city.name}`);
    return key.includes(term) || (stripped.length > 0 && key.includes(stripped));
  });
}
export function createHeartbeatController({isActive, request, onState = () => {}, onError = () => {}}) {
  let inFlight = false;
  return {
    async tick() {
      if (inFlight || !isActive()) return;
      inFlight = true;
      try {onState(await request());} catch(error) {onError(error);} finally {inFlight = false;}
    }
  };
}

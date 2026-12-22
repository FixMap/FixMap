import { readBuildings, readPlaces, readPins, readReport } from './api.js';
import { $, el, pin, badge, statusName } from './dom.js';
import { drawPlaces, enablePlaceTooltip, fitPlaceLabels, placeAt } from './places.js';
import { setupReportForm } from './report-form.js';
import { setupReportDetail } from './report-detail.js';

async function start() {
  const buildings = (await readBuildings()).filter(building => Array.isArray(building.floors) && building.floors.length);
  if (!buildings.length) throw new Error('등록된 건물과 층이 없습니다.');
  const stage = $('#map-stage'), viewport = $('#map-scroll'), form = $('#report-form');
  const buildingTabs = $('#building-tabs'), floorTabs = $('#floor-tabs');
  const params = new URLSearchParams(location.search);
  const linkedId = params.get('report');
  const linkedReport = /^[1-9]\d{0,18}$/.test(linkedId || '') ? await readReport(linkedId).catch(() => null) : null;
  const linkedBuilding = linkedReport && buildings.find(item => item.floors.some(floor => floor.id === linkedReport.floorId));
  const linkedFloor = linkedBuilding && linkedBuilding.floors.find(floor => floor.id === linkedReport.floorId);
  const requestedLevel = linkedFloor?.level ?? Number(document.body.dataset.level);
  let building = linkedBuilding || buildings.find(item => item.code === params.get('building'))
    || buildings.find(item => item.floors.some(floor => floor.level === requestedLevel))
    || buildings[0];
  let floor = floorFor(building, requestedLevel);
  const MIN_ZOOM = 100, MAX_ZOOM = 400;
  let view, draft = null, selected = null, reports = [], activeGroup = null, version = 0, zoom = MIN_ZOOM;
  let picking = null, editPin = null;
  const detail = setupReportDetail(close, async changed => {
    const loaded = loadLevel(), request = version;
    await loaded;
    const report = reports.find(item => item.id === changed.id);
    if (request === version && report) chooseReport(report, true);
  }, onPick => {
    picking = onPick; editPin = null; $('#map-status').textContent = '지도에서 새 위치를 눌러 주세요.';
    return () => { picking = null; editPin = null; renderPins(); };
  });
  const hideTooltip = enablePlaceTooltip(viewport);
  $('#place-back').addEventListener('click', () => {
    activeGroup = null;
    rows();
    renderPins();
    $('#location-title').focus();
  });
  const composer = setupReportForm({
    onCancel: close, getPosition: () => draft,
    onBusy(value) {
      stage.inert = value;
      document.querySelectorAll('#map-controls button').forEach(button => { button.disabled = value; });
    },
    async onCreated(created) {
      draft = null;
      $('#action-status').textContent = '신고 #' + created.id + '이 접수되었습니다.'; $('#action-status').hidden = false;
      const loaded = loadLevel();
      const request = version;
      await loaded;
      const report = reports.find(item => item.id === created.id);
      if (request === version) chooseReport(report || created);
    }
  });
  const locationName = () => building.name + ' ' + floor.name;
  function floorFor(item, level) {
    return item.floors.find(floor => floor.level === level) || item.floors[0];
  }
  function mode(value) { $('#location-panel').hidden = value !== 'list'; $('#selection-panel').hidden = value !== 'detail'; form.hidden = value !== 'write'; }
  function close() {
    if (composer.busy || (draft && !composer.canDiscard())) return;
    draft = null; selected = null; detail.reset(); composer.reset(); mode('list'); rows(); renderPins();
    (activeGroup ? $('#location-title') : stage).focus({ preventScroll: true });
  }
  function chooseReport(report, fromPin = false) {
    if (composer.busy || (draft && !composer.canDiscard())) return;
    if (fromPin) activeGroup = null;
    draft = null; composer.reset(); selected = report.id; mode('detail'); renderPins();
    detail.show(report, activeGroup ? '이 장소의 신고로 돌아가기' : undefined);
    revealSidebar();
  }
  function revealSidebar() {
    if (matchMedia('(max-width:980px)').matches) $('.campus-sidebar').scrollIntoView({ block: 'start' });
  }
  function choosePlace(group) {
    if (composer.busy || (draft && !composer.canDiscard())) return;
    activeGroup = group;
    draft = null; selected = null; detail.reset(); composer.reset();
    rows(); mode('list'); renderPins();
    $('#location-title').focus({ preventScroll: true });
    revealSidebar();
  }
  function renderPins() {
    if (!view?.ready) return;
    view.pins.replaceChildren();
    for (const group of view.groups) {
      const [report] = group.reports;
      const count = group.reports.length;
      const grouped = count > 1;
      const marker = grouped
        ? pin(center(group.place), group.place.name + ' 신고 ' + count + '건', false, count)
        : pin(report, report.title + ', ' + statusName(report.status));
      marker.dataset.placeId = group.place.id;
      if (!grouped) marker.dataset.reportId = report.id;
      marker.classList.toggle('grouped', grouped);
      marker.classList.toggle('selected', group === activeGroup || group.reports.some(item => item.id === selected));
      marker.addEventListener('click', event => {
        event.stopPropagation();
        if (grouped) choosePlace(group);
        else chooseReport(report, true);
      });
      view.pins.append(marker);
    }
    if (editPin) view.pins.append(pin(editPin, '새 위치', true));
    if (draft) {
      const marker = pin(draft, '선택한 위치', true);
      marker.addEventListener('click', event => { event.stopPropagation(); form.elements.title.focus(); }); view.pins.append(marker);
    }
  }
  function center(place) {
    return { x: place.x + place.width / 2, y: place.y + place.height / 2 };
  }
  function selectPosition(x, y, focus = false) {
    if (composer.busy || stage.classList.contains('busy') || !view?.ready) return;
    // Match the precision used when the server decides which place contains the pin.
    x = Math.round(x * 10000) / 10000;
    y = Math.round(y * 10000) / 10000;
    const place = placeAt(view.places, x, y);
    if (!place) return;
    if (picking) { editPin = { x, y }; picking({ floorId: floor.id, x, y, label: locationName() + ' · ' + place.name }); renderPins(); return; }
    const first = !draft; if (first) composer.reset();
    draft = { floorId: floor.id, x, y };
    activeGroup = null;
    selected = null; detail.reset(); mode('write'); composer.open(locationName() + ' · ' + place.name); renderPins();
    $('#action-status').hidden = true; $('#map-status').textContent = locationName() + ' 위치를 선택했습니다.';
    if (first && matchMedia('(max-width:980px)').matches) $('.campus-sidebar').scrollIntoView({ block: 'start' });
    if (focus) form.elements.title.focus();
  }
  stage.addEventListener('click', event => {
    if (event.target.closest('.pin')) return;
    const map = event.target.closest('.building-map'); if (!map) return;
    const rect = map.getBoundingClientRect(); selectPosition((event.clientX - rect.left) / rect.width, (event.clientY - rect.top) / rect.height);
  });
  stage.addEventListener('keydown', event => {
    if (event.target.closest('.pin') || !view?.ready) return;
    const start = placeAt(view.places, .5, .5) ? { x: .5, y: .5 } : view.places[0] && center(view.places[0]);
    const point = draft || start;
    if (!point) return;
    if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); selectPosition(point.x, point.y, true); }
    if (['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].includes(event.key)) {
      event.preventDefault();
      const dx = event.key === 'ArrowRight' ? .02 : event.key === 'ArrowLeft' ? -.02 : 0;
      const dy = event.key === 'ArrowDown' ? .02 : event.key === 'ArrowUp' ? -.02 : 0;
      const next = { x: point.x + dx, y: point.y + dy };
      if (placeAt(view.places, next.x, next.y)) selectPosition(next.x, next.y);
      else {
        const closest = view.places.map(center)
          .filter(p => (p.x - point.x) * dx + (p.y - point.y) * dy > 0)
          .sort((a, b) => Math.hypot(a.x - next.x, a.y - next.y) - Math.hypot(b.x - next.x, b.y - next.y))[0];
        if (closest) selectPosition(closest.x, closest.y);
      }
    }
    if (event.key === 'Escape') close();
  });
  function selectionButton(group, name, active, select) {
    const button = el('button', '', name);
    button.type = 'button';
    button.setAttribute('aria-pressed', String(active));
    button.addEventListener('click', () => {
      if (composer.busy || active || (draft && !composer.canDiscard())) return;
      select();
      loadLevel();
      group.querySelector('[aria-pressed="true"]').focus({ preventScroll: true });
    });
    group.append(button);
    return button;
  }
  function tabs() {
    buildingTabs.replaceChildren();
    for (const item of buildings) {
      selectionButton(buildingTabs, item.name, item === building, () => {
        building = item;
        floor = floorFor(item, floor.level);
      }).dataset.building = item.code;
    }
    floorTabs.replaceChildren();
    for (const item of building.floors) {
      selectionButton(floorTabs, item.name, item === floor, () => { floor = item; }).dataset.level = item.level;
    }
  }
  function buildMap() {
    view = null;
    stage.replaceChildren();
    if (![floor.mapWidth, floor.mapHeight].every(value => Number.isFinite(value) && value > 0)) throw new Error('지도 크기 데이터 형식을 확인해 주세요.');
    const map = el('div', 'building-map'), pins = el('div', 'building-pins');
    map.dataset.buildingId = building.id; map.dataset.floorId = floor.id; map.tabIndex = 0;
    map.setAttribute('role', 'group');
    map.setAttribute('aria-label', locationName() + ' 지도. 방향키로 위치 이동, Enter로 신고 작성');
    map.style.aspectRatio = floor.mapWidth + ' / ' + floor.mapHeight;
    map.append(el('p', 'map-loading muted', '영역을 불러오는 중입니다.'), pins);
    stage.append(map);
    view = { map, pins, places: [], groups: [], ready: false };
  }
  function rows() {
    const shown = activeGroup?.reports || reports;
    $('#place-back').hidden = !activeGroup;
    $('#report-list-title').textContent = activeGroup ? activeGroup.place.name + ' 신고' : '이 층의 신고';
    const list = $('#location-reports'); list.replaceChildren(); $('#pin-count').textContent = shown.length;
    if (!shown.length) list.append(el('p', 'empty muted', '이 층에 등록된 신고가 없습니다.'));
    for (const report of shown) {
      const button = el('button', 'report-card'); button.type = 'button'; button.title = report.title;
      button.append(el('strong', '', report.title), el('span', 'card-meta', report.location + ' · ' + report.category), badge(report.status));
      button.addEventListener('click', () => chooseReport(report)); list.append(button);
    }
    list.scrollTop = 0;
  }
  async function loadLevel() {
    const request = ++version;
    draft = null; selected = null; activeGroup = null; reports = []; zoom = MIN_ZOOM;
    detail.reset(); composer.reset(); mode('list'); tabs(); hideTooltip();
    $('#place-back').hidden = true;
    $('#report-list-title').textContent = '이 층의 신고';
    try {
      buildMap(); applyZoom(); viewport.scrollTo(0, 0); stage.classList.add('busy'); stage.setAttribute('aria-busy', 'true');
      $('#map-name').textContent = locationName(); $('#pin-count').textContent = '…'; $('#location-reports').replaceChildren(el('p', 'empty muted', '지도와 신고를 불러오는 중입니다.'));
      const url = new URL(location.href);
      url.searchParams.delete('floor');
      url.searchParams.delete('report');
      url.searchParams.set('level', floor.level);
      url.searchParams.set('building', building.code);
      history.replaceState(null, '', url);
      const [pins, areas] = await Promise.all([readPins(floor.level), readPlaces(floor.id)]);
      if (request !== version) return;
      reports = pins.filter(report => report.floorId === floor.id)
        .map(report => ({ ...report, x: report.posX, y: report.posY, location: locationName() }));
      const groups = new Map();
      for (const report of reports) {
        if (!Number.isFinite(report.x) || !Number.isFinite(report.y)) continue;
        const place = placeAt(areas, report.x, report.y);
        if (!place) continue;
        if (!groups.has(place.id)) groups.set(place.id, { place, reports: [] });
        groups.get(place.id).reports.push(report);
      }
      drawPlaces(view.map, areas);
      view.map.querySelector('.map-loading').remove();
      view.places = areas;
      view.groups = [...groups.values()];
      view.ready = true;
      fitPlaceLabels(view.map);
      document.fonts.ready.then(() => {
        if (request === version) fitPlaceLabels(view.map);
      });
      rows(); renderPins(); $('#map-status').textContent = locationName() + ' 신고 ' + reports.length + '건';
    } catch (error) {
      if (request !== version) return; $('#pin-count').textContent = '—';
      if (view && !view.ready) view.map.replaceChildren(el('p', 'map-unavailable', '영역을 불러오지 못했습니다.'));
      const retry = el('button', 'text-button', '다시 불러오기'); retry.type = 'button'; retry.addEventListener('click', loadLevel);
      $('#location-reports').replaceChildren(el('p', 'notice error', error.message), retry);
    } finally { if (request === version) { stage.classList.remove('busy'); stage.setAttribute('aria-busy', 'false'); } }
  }
  function applyZoom() {
    if (!view) return;
    hideTooltip();
    const style = getComputedStyle(viewport);
    const width = viewport.offsetWidth - parseFloat(style.paddingLeft) - parseFloat(style.paddingRight);
    const height = viewport.offsetHeight - parseFloat(style.paddingTop) - parseFloat(style.paddingBottom);
    const fit = Math.min(width, height * floor.mapWidth / floor.mapHeight);
    // Keep room labels usable on phones. The map can scroll inside its card.
    stage.style.width = Math.max(fit, 640) * zoom / 100 + 'px';
    $('.campus-card').classList.toggle('map-can-scroll', stage.offsetWidth > width);
    $('#zoom-value').textContent = zoom + '%';
    if (view.ready) scheduleFit();
  }
  let fitFrame = 0;
  function scheduleFit() {
    if (fitFrame) return;
    fitFrame = requestAnimationFrame(() => { fitFrame = 0; if (view?.ready) fitPlaceLabels(view.map); });
  }
  function setZoom(next, clientX, clientY) {
    next = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, Math.round(next)));
    if (next === zoom || !view) return;
    const before = stage.getBoundingClientRect(), oldWidth = stage.offsetWidth;
    zoom = next; applyZoom();
    if (clientX === undefined) return;
    // Keep the point under the cursor where it was.
    const ratio = stage.offsetWidth / oldWidth, after = stage.getBoundingClientRect();
    viewport.scrollLeft += after.left + (clientX - before.left) * ratio - clientX;
    viewport.scrollTop += after.top + (clientY - before.top) * ratio - clientY;
  }
  addEventListener('resize', applyZoom);
  $('#zoom-in').addEventListener('click', () => setZoom(zoom + 25));
  $('#zoom-out').addEventListener('click', () => setZoom(zoom - 25));
  // Drag to pan. A drag must not select the labels or count as a click that places a pin.
  let drag = null, dragged = false;
  viewport.addEventListener('pointerdown', event => {
    dragged = false;
    if (event.button !== 0 || event.pointerType === 'touch' || event.target.closest('.pin') || composer.busy) return;
    drag = { id: event.pointerId, x: event.clientX, y: event.clientY, left: viewport.scrollLeft, top: viewport.scrollTop };
  });
  viewport.addEventListener('pointermove', event => {
    if (!drag || event.pointerId !== drag.id) return;
    const dx = event.clientX - drag.x, dy = event.clientY - drag.y;
    if (!dragged) {
      if (Math.hypot(dx, dy) < 5) return;
      dragged = true; viewport.setPointerCapture(drag.id); viewport.classList.add('panning');
    }
    viewport.scrollLeft = drag.left - dx; viewport.scrollTop = drag.top - dy;
  });
  const endDrag = () => { drag = null; viewport.classList.remove('panning'); };
  viewport.addEventListener('pointerup', endDrag);
  viewport.addEventListener('pointercancel', endDrag);
  viewport.addEventListener('click', event => { if (dragged) { event.stopPropagation(); dragged = false; } }, true);
  viewport.addEventListener('dragstart', event => event.preventDefault());
  viewport.addEventListener('wheel', event => {
    if (composer.busy || stage.classList.contains('busy') || !view) return;
    event.preventDefault();
    const delta = event.deltaMode === 1 ? event.deltaY * 16 : event.deltaY;
    setZoom(zoom * Math.exp(-Math.max(-120, Math.min(120, delta)) * .0015), event.clientX, event.clientY);
  }, { passive: false });
  await loadLevel();
  if (version === 1 && linkedReport) chooseReport(linkedReport);
}

start().catch(error => {
  $('#global-error').textContent = error.message; $('#global-error').hidden = false; $('#pin-count').textContent = '—';
    $('#map-name').textContent = '학교 배치도'; $('#location-reports').replaceChildren(el('p', 'empty muted', '지금은 신고 목록을 불러올 수 없습니다. 페이지를 새로고침해 주세요.'));
});

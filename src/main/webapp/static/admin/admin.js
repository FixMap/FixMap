import { $, el, badge, statusName } from '../user/dom.js';
import { readBuildings, readPlaces, readCategories, updateReport } from '../user/api.js';
import { drawPlaces } from '../user/places.js';

const context = document.body.dataset.context;
const drawer = $('#drawer');
const detail = $('#detail');
const saveForm = $('#save-form');
const seg = $('#status-seg');
const deleteOpen = $('#delete-open');
const confirmDialog = $('#confirm');
const STATUSES = ['RECEIVED', 'PROGRESS', 'HOLD', 'DONE'];
let current = null;
let confirmAction = null;
let selectedStatus = null;
let version = 0;

async function api(path, method = 'GET', body) {
  let response;
  try {
    response = await fetch(context + path, {
      method,
      headers: body ? { Accept: 'application/json', 'Content-Type': 'application/json' } : { Accept: 'application/json' },
      body: body ? JSON.stringify(body) : undefined,
    });
  } catch { throw new Error('서버에 연결하지 못했습니다. 다시 시도해 주세요.'); }
  if (response.status === 204) return null;
  const data = await response.json().catch(() => null);
  if (!response.ok) throw new Error(data?.message || '요청을 처리하지 못했습니다. (' + response.status + ')');
  return data;
}

const reportPath = id => '/api/admin/reports/' + encodeURIComponent(id);

function longTime(value) {
  const m = /^\d{4}-(\d{2})-(\d{2})T(\d{2}):(\d{2})/.exec(value || '');
  return m ? Number(m[1]) + '월 ' + Number(m[2]) + '일 ' + m[3] + ':' + m[4] : '—';
}

function button(text, onClick) {
  const node = el('button', '', text); node.type = 'button'; node.addEventListener('click', onClick); return node;
}

function notify(message) {
  const status = $('#action-status'); status.textContent = message; status.hidden = false;
}

// 목록: 상태 배지, 처리하기, 건물 선택 시 바로 적용
for (const cell of document.querySelectorAll('.row-status')) cell.append(badge(cell.dataset.status));
for (const row of document.querySelectorAll('tr[data-id]')) row.querySelector('.row-open').addEventListener('click', () => open(row.dataset.id));
// 지금 처리할 일: 열기는 상세 패널을 열고, "외 N건 더 보기"는 그 칸만 펼친다.
for (const item of document.querySelectorAll('.todo-item')) item.querySelector('.todo-open').addEventListener('click', () => open(item.dataset.id));
for (const more of document.querySelectorAll('.todo-more')) more.addEventListener('click', () => {
  const column = more.closest('.todo-col');
  column.classList.toggle('open'); syncMore(column);
});
$('#filter select[name="building"]')?.addEventListener('change', event => event.target.form.requestSubmit());

drawer.querySelector('.close').addEventListener('click', () => drawer.close());
drawer.addEventListener('click', event => { if (event.target === drawer) drawer.close(); });
drawer.addEventListener('close', () => {
  ++version; current = null;
  for (const row of document.querySelectorAll('tr.selected')) row.classList.remove('selected');
});

async function open(id) {
  const request = ++version;
  for (const row of document.querySelectorAll('tr[data-id]')) row.classList.toggle('selected', row.dataset.id === String(id));
  detail.replaceChildren(el('p', 'empty muted', '신고를 불러오는 중입니다.'));
  saveForm.hidden = true;
  if (!drawer.open) drawer.showModal();
  detail.setAttribute('aria-busy', 'true');
  try {
    const data = await api(reportPath(id));
    if (request !== version) return;
    // 상세를 열면 서버가 읽음으로 바꾼다. 목록 표시도 같이 맞춘다.
    const row = document.querySelector('tr[data-id="' + CSS.escape(String(id)) + '"]');
    if (row?.classList.contains('unread')) {
      row.classList.replace('unread', 'read'); row.querySelector('.title .sr-only')?.remove();
    }
    removeFromUnread(id);
    render(data);
  } catch (error) {
    if (request !== version) return;
    const retry = button('다시 불러오기', () => open(id)); retry.className = 'text-button';
    detail.replaceChildren(el('p', 'notice error', error.message), retry);
  } finally { if (request === version) detail.setAttribute('aria-busy', 'false'); }
}

// 칸의 "더 보기" 버튼 글자와 상태를 지금 펼침 여부와 남은 건수에 맞춘다.
function syncMore(column) {
  const more = column.querySelector('.todo-more');
  if (!more) return;
  const open = column.classList.contains('open');
  more.setAttribute('aria-expanded', String(open));
  more.textContent = open ? '접기 ▴' : '외 ' + more.dataset.count + '건 더 보기 ▾';
}

// 상세를 열면 서버가 읽음으로 바꾸므로 "새 접수" 칸에서도 빼고 건수와 3건 표시를 다시 맞춘다.
function removeFromUnread(id) {
  const column = document.querySelector('.todo-col[data-col="unread"]');
  const item = column?.querySelector('.todo-item[data-id="' + CSS.escape(String(id)) + '"]');
  if (!item) return;
  item.remove();
  const items = [...column.querySelectorAll('.todo-item')];
  items.forEach((node, index) => node.classList.toggle('extra', index >= 3));
  column.querySelector('.todo-total').textContent = items.length;
  const more = column.querySelector('.todo-more');
  if (items.length <= 3) { column.classList.remove('open'); more?.remove(); }
  else if (more) { more.dataset.count = items.length - 3; syncMore(column); }
  if (!items.length && !column.querySelector('.todo-empty')) {
    const empty = el('p', 'muted todo-empty', '처리할 신고가 없습니다.');
    column.querySelector('.todo-list').before(empty);
  }
}

function render(data) {
  current = data;
  const kv = el('dl', 'kv');
  for (const [label, value] of [['위치', [data.building, data.floor, data.place].filter(Boolean).join(' · ')], ['종류', data.category], ['접수일', longTime(data.createdAt)]]) {
    kv.append(el('dt', '', label), el('dd', '', value || '—'));
  }
  const files = el('div', 'th');
  for (const file of data.files) {
    const link = el('a'); link.href = context + file.url; link.target = '_blank'; link.rel = 'noopener noreferrer'; link.title = file.name;
    if (file.contentType?.startsWith('image/')) { const image = el('img'); image.src = link.href; image.alt = file.name; image.loading = 'lazy'; image.addEventListener('error', () => { link.textContent = file.name; }); link.append(image); }
    else link.textContent = file.name;
    files.append(link);
  }
  const mini = el('div', 'mini');
  const placeName = [data.building, data.floor, data.place].filter(Boolean).join(' · ') || '위치 정보 없음';
  mini.setAttribute('aria-label', placeName + ' 도면에서의 핀 위치'); mini.setAttribute('role', 'img');
  mini.dataset.loading = 'true';
  // 도면은 사용자 화면과 같은 API로 그린다. 불러오지 못하면 장소 이름만 보여 준다.
  const request = version;
  drawMiniMap(mini, data).catch(() => {}).finally(() => { if (request === version) delete mini.dataset.loading; });

  detail.replaceChildren(badge(data.status), el('h2', 'detail-title', data.title), kv, el('h4', '', '내용'), el('div', 'box', data.content));
  if (data.files.length) detail.append(el('h4', '', '첨부 파일'), files);
  detail.append(el('h4', '', '핀 위치'), mini, el('p', 'mini-caption', placeName), el('h4', '', '답글'));
  if (!data.comments.length) detail.append(el('p', 'm', '아직 등록된 답글이 없습니다.'));
  for (const comment of data.comments) detail.append(commentView(comment));
  const reply = el('textarea'); reply.id = 'reply'; reply.maxLength = 2000; reply.placeholder = '처리 안내나 답변을 입력하세요';
  const label = el('label', '', '답글 작성'); label.htmlFor = 'reply';
  const h4 = el('h4'); h4.append(label);
  detail.append(h4, reply);
  const edit = button('신고 내용 수정', () => editView(data)); edit.className = 'small-button'; edit.style.marginTop = '16px';
  detail.append(edit);

  selectedStatus = data.status;
  seg.replaceChildren();
  for (const value of STATUSES.includes(data.status) ? STATUSES : [data.status, ...STATUSES]) {
    const option = button(statusName(value), () => { selectedStatus = value; syncSeg(); });
    option.dataset.value = value; option.setAttribute('role', 'radio'); seg.append(option);
  }
  syncSeg();
  deleteOpen.hidden = data.status !== 'DONE';
  saveForm.hidden = false;
}

// 신고 내용 수정: 고장 종류, 제목, 내용, 핀 위치(도면을 눌러 옮김, 같은 층 안), 첨부 사진. 관리자는 모든 신고를 고칠 수 있다.
function editView(data) {
  const form = el('form', 'edit-form'), error = el('p', 'notice error'), title = el('input'), content = el('textarea');
  let categoryId = String(data.categoryId), position = null;
  const files = [], removed = new Set(), cats = el('div', 'seg edit-cats'), photos = el('div', 'th edit-photos'), note = el('p', 'muted');
  error.hidden = true;
  title.value = data.title; title.maxLength = 100; title.required = true; title.setAttribute('aria-label', '제목');
  content.value = data.content; content.maxLength = 4000; content.required = true; content.setAttribute('aria-label', '내용'); content.rows = 8;
  const drawCats = list => {
    cats.replaceChildren();
    for (const category of list) {
      const option = button(category.name, () => { categoryId = String(category.id); drawCats(list); });
      option.setAttribute('role', 'radio'); option.setAttribute('aria-checked', String(String(category.id) === categoryId)); cats.append(option);
    }
  };
  drawCats([{ id: data.categoryId, name: data.category || '고장 종류' }]);
  readCategories().then(drawCats).catch(() => { error.textContent = '고장 종류를 불러오지 못했습니다.'; error.hidden = false; });

  const mini = el('div', 'mini'); mini.dataset.loading = 'true'; mini.setAttribute('role', 'img'); mini.setAttribute('aria-label', '도면에서 핀 위치. 눌러서 옮깁니다.');
  const caption = el('p', 'mini-caption', '도면을 눌러 핀을 옮길 수 있어요(같은 층 안).');
  drawMiniMap(mini, data).catch(() => {}).finally(() => { delete mini.dataset.loading; });
  mini.addEventListener('click', event => {
    if (!mini.classList.contains('plan')) return;
    const rect = mini.getBoundingClientRect();
    const x = Math.min(1, Math.max(0, (event.clientX - rect.left) / rect.width)), y = Math.min(1, Math.max(0, (event.clientY - rect.top) / rect.height));
    position = { floorId: data.floorId, x: Math.round(x * 10000) / 10000, y: Math.round(y * 10000) / 10000 };
    const pin = mini.querySelector('i'); pin.style.left = position.x * 100 + '%'; pin.style.top = position.y * 100 + '%';
    caption.textContent = '새 위치로 옮겼어요. 저장하면 반영됩니다.';
  });

  const input = el('input'); input.type = 'file'; input.accept = 'image/jpeg,image/png,image/gif,image/webp'; input.multiple = true; input.setAttribute('aria-label', '사진 추가');
  const drawPhotos = () => {
    photos.replaceChildren();
    for (const file of data.files) {
      const item = el('div', 'edit-photo'), gone = removed.has(file.id), image = el('img');
      image.src = context + file.url; image.alt = file.name; if (gone) image.style.opacity = '.35';
      item.append(image, button(gone ? '삭제 취소' : '삭제', () => { gone ? removed.delete(file.id) : removed.add(file.id); drawPhotos(); })); photos.append(item);
    }
    files.forEach((file, index) => {
      const item = el('div', 'edit-photo'), image = el('img'); image.src = URL.createObjectURL(file); image.alt = file.name;
      item.append(image, button('빼기', () => { files.splice(index, 1); drawPhotos(); })); photos.append(item);
    });
    const count = data.files.length - removed.size + files.length;
    note.textContent = '사진 ' + count + ' / 5개'; input.disabled = count >= 5;
  };
  input.addEventListener('change', () => {
    const next = Array.from(input.files); input.value = ''; error.hidden = true;
    const bad = next.find(file => !/\.(jpe?g|png|gif|webp)$/i.test(file.name) || file.size === 0 || file.size > 10 * 1024 * 1024);
    const total = data.files.length - removed.size + files.length + next.length;
    if (total > 5) error.textContent = '사진은 최대 5개까지 붙일 수 있습니다.';
    else if (bad) error.textContent = '사진은 JPG·PNG·GIF·WebP이고 개당 10MB 이하여야 합니다.';
    else { files.push(...next); drawPhotos(); return; }
    error.hidden = false;
  });
  drawPhotos();

  const actions = el('div', 'reply-meta');
  const cancel = button('취소', () => render(data)), save = el('button', 'small-button primary', '수정 저장'); save.type = 'submit';
  actions.append(cancel, save);
  form.addEventListener('submit', async event => {
    event.preventDefault(); save.disabled = true; error.hidden = true;
    const body = new FormData();
    for (const [name, value] of Object.entries({ categoryId, title: title.value, content: content.value })) body.append(name, value);
    if (position) for (const [name, value] of Object.entries({ floorId: position.floorId, posX: position.x, posY: position.y })) body.append(name, value);
    removed.forEach(id => body.append('removeFileIds', id)); files.forEach(file => body.append('files', file, file.name));
    try { await updateReport(data.id, body); notify('신고를 수정했습니다.'); location.reload(); }
    catch (failure) { error.textContent = failure.message; error.hidden = false; save.disabled = false; }
  });
  form.append(el('h2', 'detail-title', '신고 수정'), el('h4', '', '고장 종류'), cats, el('h4', '', '제목'), title, el('h4', '', '내용'), content,
    el('h4', '', '핀 위치'), mini, caption, el('h4', '', '첨부 사진'), photos, note, input, error, actions);
  detail.replaceChildren(form);
  saveForm.hidden = true;
}

let buildingsCache = null;

// 신고의 층 도면 위에 저장된 핀 좌표(0~1 비율)대로 핀을 그린다. 신고가 들어간 영역은 색을 입힌다.
async function drawMiniMap(mini, data) {
  if (data.floorId == null || data.posX == null || data.posY == null) return;
  buildingsCache ??= readBuildings();
  const [buildings, places] = await Promise.all([buildingsCache.catch(error => { buildingsCache = null; throw error; }), readPlaces(data.floorId)]);
  const floor = buildings.flatMap(building => building.floors || []).find(item => item.id === data.floorId);
  if (!floor || !(floor.mapWidth > 0) || !(floor.mapHeight > 0)) return;
  if (!mini.isConnected) return;
  mini.style.aspectRatio = floor.mapWidth + ' / ' + floor.mapHeight;
  const holder = el('div', 'mini-map');
  drawPlaces(holder, places);
  for (const area of holder.querySelectorAll('.place')) area.classList.toggle('here', data.placeId != null && area.dataset.placeId === String(data.placeId));
  const pin = el('i'); pin.style.left = data.posX * 100 + '%'; pin.style.top = data.posY * 100 + '%';
  mini.replaceChildren(...holder.childNodes, pin);
  mini.classList.add('plan');
}

function syncSeg() {
  for (const option of seg.children) option.setAttribute('aria-checked', String(option.dataset.value === selectedStatus));
}

function commentView(comment) {
  const box = el('div', 'box');
  const meta = el('div', 'reply-meta');
  meta.append(
    el('span', '', '관리자 · ' + longTime(comment.createdAt)),
    button('수정', () => {
      const input = el('textarea'); input.value = comment.content; input.maxLength = 2000;
      const actions = el('div', 'reply-meta');
      actions.append(
        button('저장', () => run(() => api(reportPath(current.id) + '/comments/' + comment.id, 'PATCH', { content: input.value }), '답글을 수정했습니다.')),
        button('취소', () => box.replaceWith(commentView(comment))),
      );
      box.replaceChildren(input, actions); input.focus();
    }),
    button('삭제', () => ask('답글을 삭제할까요?', '삭제한 답글은 되돌릴 수 없어요.',
      () => run(() => api(reportPath(current.id) + '/comments/' + comment.id, 'DELETE'), '답글을 삭제했습니다.'))),
  );
  box.append(meta, document.createTextNode(comment.content));
  return box;
}

saveForm.addEventListener('submit', async event => {
  event.preventDefault();
  const comment = $('#reply')?.value.trim() || null;
  const status = selectedStatus === current.status ? null : selectedStatus;
  if (!status && !comment) { alert('상태를 바꾸거나 답글을 입력해 주세요.'); return; }
  const submit = saveForm.querySelector('[type="submit"]');
  submit.disabled = true;
  try {
    await api(reportPath(current.id), 'PATCH', { status, comment });
    // 상태가 바뀌면 요약과 목록도 바뀌므로 화면을 다시 그린다.
    if (status) { location.reload(); return; }
    notify('답글을 저장했습니다.'); open(current.id);
  } catch (error) { alert(error.message); }
  finally { submit.disabled = false; }
});

// 신고 삭제와 답글 삭제가 같은 확인 창을 쓴다.
function ask(title, text, action) {
  $('#confirm-title').textContent = title; $('#confirm-text').textContent = text;
  confirmAction = action; confirmDialog.returnValue = ''; confirmDialog.showModal();
}
confirmDialog.addEventListener('close', () => {
  const action = confirmAction; confirmAction = null;
  if (confirmDialog.returnValue === 'ok' && action && current) action();
});
deleteOpen.addEventListener('click', () => ask('이 신고를 삭제할까요?', '답글과 첨부 사진도 함께 지워지고, 되돌릴 수 없어요. 완료된 신고만 삭제할 수 있어요.', async () => {
  try { await api(reportPath(current.id), 'DELETE'); location.reload(); }
  catch (error) { alert(error.message); }
}));

async function run(action, message) {
  try { await action(); notify(message); open(current.id); }
  catch (error) { alert(error.message); }
}

const linkedReportId = new URLSearchParams(location.search).get('report');
if (/^[1-9]\d{0,18}$/.test(linkedReportId || '')) open(linkedReportId);

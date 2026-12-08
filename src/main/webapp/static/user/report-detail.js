import { readReport, readCategories, updateReport, fileUrl } from './api.js';
import { $, el, badge } from './dom.js';

export function setupReportDetail(onClose, onChanged, pick) {
  const panel = $('#selection-panel');
  let version = 0, stopPick = null;
  async function show(report, backLabel = '이 층의 신고로 돌아가기') {
    const request = ++version;
    const back = el('button', 'text-button panel-back', backLabel); back.type = 'button'; back.addEventListener('click', onClose);
    panel.replaceChildren(back, el('h2', 'detail-title', report.title), el('p', 'empty muted', '신고를 불러오는 중입니다.'));
    panel.setAttribute('aria-busy', 'true');
    try {
      const data = await readReport(report.id);
      if (request !== version) return;
      if (!data || typeof data.title !== 'string' || typeof data.content !== 'string' || !Array.isArray(data.files) || !Array.isArray(data.comments)) throw new Error('신고 데이터 형식을 확인해 주세요.');
      render(data);
    } catch (error) {
      if (request !== version) return;
      const retry = el('button', 'text-button', '다시 불러오기'); retry.type = 'button'; retry.addEventListener('click', () => show(report, backLabel));
      panel.replaceChildren(back, el('p', 'notice error', error.message), retry);
    } finally { if (request === version) panel.setAttribute('aria-busy', 'false'); }
    function render(data) {
      const info = el('dl', 'pin-info');
      for (const [label, value] of [['신고 번호', '#' + data.id], ['위치', [data.building, data.floor, data.place].filter(Boolean).join(' · ')], ['고장 종류', data.category], ['작성일', data.createdAt?.replace('T', ' ')]]) {
        const item = el('div'); item.append(el('dt', '', label), el('dd', '', value || '—')); info.append(item);
      }
      panel.replaceChildren(back, el('h2', 'detail-title', data.title), badge(data.status), info, el('h3', 'detail-section-title', '신고 내용'), el('p', 'report-content', data.content));
      if (data.editable) { const button = el('button', 'text-button', '신고 수정'); button.type = 'button'; button.addEventListener('click', () => edit(data)); panel.append(button); }
      const files = el('div', 'detail-files');
      for (const file of data.files) {
        const link = el('a', 'detail-file'); link.href = fileUrl(file.id); link.target = '_blank'; link.rel = 'noopener noreferrer';
        if (['image/jpeg', 'image/png', 'image/gif', 'image/webp'].includes(file.contentType)) {
          const image = el('img'); image.src = link.href; image.alt = file.name; image.loading = 'lazy';
          image.addEventListener('error', () => image.replaceWith(el('span', 'muted', '사진을 불러오지 못했습니다.'))); link.append(image);
        }
        link.append(el('span', '', file.name)); files.append(link);
      }
      panel.append(el('h3', 'detail-section-title', '첨부사진 ' + data.files.length + '개'), files);
      panel.append(el('h3', 'detail-section-title', '관리자 답글'));
      if (!data.comments.length) panel.append(el('p', 'muted', '아직 등록된 답글이 없습니다.'));
      for (const comment of data.comments) {
        const reply = el('article', 'report-reply'); reply.append(el('p', 'report-content', comment.content), el('time', 'muted', comment.createdAt?.replace('T', ' '))); panel.append(reply);
      }
    }
    function edit(data) {
      const form = el('form', 'report-edit'), error = el('p', 'notice error'), title = el('input'), content = el('textarea');
      let categoryId = String(data.categoryId), position = null, files = [];
      const removed = new Set(), categories = el('div', 'category-options'), locationText = el('p', 'muted', '위치: ' + [data.building, data.floor, data.place].filter(Boolean).join(' · '));
      error.hidden = true; error.setAttribute('role', 'alert');
      title.value = data.title; title.maxLength = 100; title.required = true; title.setAttribute('aria-label', '제목');
      content.value = data.content; content.maxLength = 4000; content.rows = 8; content.required = true; content.setAttribute('aria-label', '내용');
      const drawCategories = list => { categories.replaceChildren(); for (const category of list) {
        const label = el('label', 'category-chip'), input = el('input'); input.type = 'radio'; input.name = 'editCategory'; input.value = category.id; input.checked = String(category.id) === categoryId;
        input.addEventListener('change', () => { categoryId = String(category.id); }); label.append(input, el('span', '', category.name)); categories.append(label);
      } };
      drawCategories([{ id: data.categoryId, name: data.category || '고장 종류' }]);
      readCategories().then(drawCategories).catch(() => { error.textContent = '고장 종류를 불러오지 못했습니다.'; error.hidden = false; });
      const move = el('button', 'text-button', '위치 변경'); move.type = 'button';
      let picking = false;
      move.addEventListener('click', () => {
        if (picking) { stopPick?.(); stopPick = null; picking = false; position = null; move.textContent = '위치 변경'; locationText.textContent = '위치: ' + [data.building, data.floor, data.place].filter(Boolean).join(' · '); return; }
        if (!pick) return; picking = true; move.textContent = '위치 변경 취소'; locationText.textContent = '지도에서 새 위치를 눌러 주세요.';
        stopPick = pick(point => { position = point; locationText.textContent = '새 위치: ' + point.label; });
      });
      const photos = el('div', 'detail-files'), fileInput = el('input'), photoNote = el('p', 'muted');
      fileInput.type = 'file'; fileInput.accept = 'image/jpeg,image/png,image/gif,image/webp'; fileInput.multiple = true; fileInput.setAttribute('aria-label', '사진 추가');
      const drawPhotos = () => {
        photos.replaceChildren();
        for (const file of data.files) {
          const item = el('div', 'detail-file'), gone = removed.has(file.id), toggle = el('button', 'text-button', gone ? '삭제 취소' : '삭제'); toggle.type = 'button';
          const image = el('img'); image.src = fileUrl(file.id); image.alt = file.name; if (gone) image.style.opacity = '.35';
          toggle.addEventListener('click', () => { gone ? removed.delete(file.id) : removed.add(file.id); drawPhotos(); }); item.append(image, el('span', '', file.name), toggle); photos.append(item);
        }
        files.forEach((file, index) => {
          const item = el('div', 'detail-file'), image = el('img'), drop = el('button', 'text-button', '빼기'); drop.type = 'button'; image.src = URL.createObjectURL(file); image.alt = file.name;
          drop.addEventListener('click', () => { files.splice(index, 1); drawPhotos(); }); item.append(image, el('span', '', file.name + ' (새 사진)'), drop); photos.append(item);
        });
        const count = data.files.length - removed.size + files.length;
        photoNote.textContent = '사진 ' + count + ' / 5개'; fileInput.disabled = count >= 5;
      };
      fileInput.addEventListener('change', () => {
        const next = Array.from(fileInput.files); fileInput.value = ''; error.hidden = true;
        if (data.files.length - removed.size + files.length + next.length > 5) { error.textContent = '사진은 최대 5개까지 붙일 수 있습니다.'; error.hidden = false; return; }
        for (const file of next) {
          if (!/\.(jpe?g|png|gif|webp)$/i.test(file.name)) { error.textContent = 'JPG·PNG·GIF·WebP 사진을 선택해 주세요.'; error.hidden = false; return; }
          if (file.size === 0 || file.size > 10 * 1024 * 1024) { error.textContent = '사진은 0바이트보다 크고 개당 10MB 이하여야 합니다.'; error.hidden = false; return; }
        }
        files.push(...next); drawPhotos();
      });
      drawPhotos();
      const cancel = el('button', 'button secondary', '취소'), save = el('button', 'button primary', '수정 저장'), actions = el('div', 'composer-actions');
      cancel.type = 'button'; save.type = 'submit'; actions.append(cancel, save);
      cancel.addEventListener('click', () => { stopPick?.(); stopPick = null; render(data); });
      form.addEventListener('submit', async event => {
        event.preventDefault(); save.disabled = cancel.disabled = true; save.textContent = '저장 중…'; error.hidden = true;
        const body = new FormData();
        for (const [name, value] of Object.entries({ categoryId, title: title.value, content: content.value })) body.append(name, value);
        if (position) for (const [name, value] of Object.entries({ floorId: position.floorId, posX: position.x, posY: position.y })) body.append(name, value);
        removed.forEach(id => body.append('removeFileIds', id)); files.forEach(file => body.append('files', file, file.name));
        try { const next = await updateReport(data.id, body); stopPick?.(); stopPick = null; onChanged?.(next); render(next); }
        catch (failure) { error.textContent = failure.message; error.hidden = false; save.disabled = cancel.disabled = false; save.textContent = '수정 저장'; }
      });
      form.append(el('h2', 'detail-title', '신고 수정'), categories, title, content, locationText, move, el('h3', 'detail-section-title', '첨부사진'), photos, photoNote, fileInput, error, actions);
      panel.replaceChildren(back, form);
    }
  }
  return { show, reset() { ++version; stopPick?.(); stopPick = null; panel.setAttribute('aria-busy', 'false'); } };
}

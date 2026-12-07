import { readReport, readCategories, updateReport, fileUrl } from './api.js';
import { $, el, badge } from './dom.js';

export function setupReportDetail(onClose, onChanged) {
  const panel = $('#selection-panel');
  let version = 0;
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
      const form = el('form', 'report-edit'), error = el('p', 'notice error'), category = el('select'), title = el('input'), content = el('textarea');
      error.hidden = true; error.setAttribute('role', 'alert');
      title.value = data.title; title.maxLength = 100; title.required = true; title.setAttribute('aria-label', '제목');
      content.value = data.content; content.maxLength = 4000; content.rows = 8; content.required = true; content.setAttribute('aria-label', '내용');
      category.setAttribute('aria-label', '고장 종류'); category.disabled = true; category.append(new Option(data.category || '불러오는 중', data.categoryId));
      readCategories().then(list => { category.replaceChildren(...list.map(c => new Option(c.name, c.id))); category.value = data.categoryId; category.disabled = false; }).catch(() => { error.textContent = '고장 종류를 불러오지 못했습니다.'; error.hidden = false; });
      const cancel = el('button', 'button secondary', '취소'), save = el('button', 'button primary', '수정 저장'), actions = el('div', 'composer-actions');
      cancel.type = 'button'; save.type = 'submit'; actions.append(cancel, save);
      cancel.addEventListener('click', () => render(data));
      form.addEventListener('submit', async event => {
        event.preventDefault(); save.disabled = cancel.disabled = true; save.textContent = '저장 중…'; error.hidden = true;
        try { const next = await updateReport(data.id, { categoryId: Number(category.value), title: title.value, content: content.value }); onChanged?.(next); render(next); }
        catch (failure) { error.textContent = failure.message; error.hidden = false; save.disabled = cancel.disabled = false; save.textContent = '수정 저장'; }
      });
      form.append(el('h2', 'detail-title', '신고 수정'), category, title, content, error, actions);
      panel.replaceChildren(back, form);
    }
  }
  return { show, reset() { ++version; panel.setAttribute('aria-busy', 'false'); } };
}

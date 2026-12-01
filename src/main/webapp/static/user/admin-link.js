import { readMe } from './api.js';

// 관리자에게만 버튼을 보인다. 보이는지와 상관없이 /admin의 권한은 서버가 확인한다.
// 확인하지 못하면 숨긴 채로 두고 지도는 그대로 쓰게 한다.
try {
  const me = await readMe();
  document.getElementById('admin-link').hidden = me.role !== 'ADMIN';
} catch { /* 버튼만 보이지 않는다 */ }

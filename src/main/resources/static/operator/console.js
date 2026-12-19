const byId = (id) => document.getElementById(id);
const labels = {
  USER: '회원', GROUP: '그룹', MESSAGE: '메시지', ABUSE: '욕설·괴롭힘', SEXUAL_CONTENT: '성적 콘텐츠',
  SPAM: '스팸·광고', IMPERSONATION: '사칭', OTHER: '기타', RECEIVED: '접수', REVIEWING: '검토 중',
  COMPLETED: '완료', DELAYED: '기한 초과', NO_ACTION: '조치 없음', WARNING: '경고', SUSPEND_7D: '7일 정지',
  SUSPEND_30D: '30일 정지', PERMANENT: '영구 정지', TEMP_RESTRICTION: '임시 이용 제한',
  ACTIVE: '활성', ISSUED: '발급', EXPIRED: '만료', RELEASED: '해제', REDUCED: '감경', UPHELD: '유지',
  WITHDRAWN: '탈퇴', PENDING: '가입 진행 중', ADMIN: '운영자', SUPER_ADMIN: '최고 운영자',
};
const tabTitles = { reports: '신고 관리', sanctions: '회원 제재', appeals: '이의제기' };
const sanctionOptions = ['WARNING', 'SUSPEND_7D', 'SUSPEND_30D', 'PERMANENT'];
const dates = new Intl.DateTimeFormat('ko-KR', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Seoul' });
const view = { tab: 'reports', items: [], next: null, selection: null, userId: null, images: [] };
let session = null;
let busy = false;
let loginPending = false;

function text(value) { return value === null || value === undefined || value === '' ? '—' : String(value); }
function label(value) { return labels[value] ?? text(value); }
function date(value) { return value ? dates.format(new Date(value)) : '—'; }
function element(tag, className, content) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (content !== undefined) node.textContent = content === '' ? '' : text(content);
  return node;
}
function button(title, action, className = 'secondary') {
  const node = element('button', className, title);
  node.type = 'button';
  node.addEventListener('click', action);
  return node;
}
function message(id, value) {
  const node = byId(id);
  node.textContent = value;
  node.hidden = !value;
}
function details(fields) {
  const list = element('dl', 'details');
  for (const [name, value] of fields) list.append(element('dt', '', name), element('dd', '', value));
  return list;
}
function badge(status) {
  const node = element('span', 'badge', label(status));
  node.dataset.status = text(status);
  return node;
}
function clearImages() {
  for (const url of view.images) URL.revokeObjectURL(url);
  view.images.length = 0;
}
function clearSession() {
  session?.controller.abort();
  session = null;
  busy = false;
  clearImages();
  view.items = [];
  view.next = view.selection = view.userId = null;
  byId('content').replaceChildren();
  byId('operator-identity').textContent = '';
  byId('workspace').hidden = true;
  byId('login').hidden = false;
  byId('workspace').removeAttribute('aria-busy');
  byId('content').inert = false;
}

class ApiError extends Error {
  constructor(status, code, description) {
    super(description || `요청 실패 (${status})`);
    this.status = status;
    this.code = code;
  }
}
async function request(path, { method = 'GET', body, token, signal, image = false } = {}) {
  const headers = {};
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const response = await fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body),
    signal, cache: 'no-store', credentials: 'omit', redirect: 'error' });
  if (!response.ok) {
    const failure = await response.json().catch(() => ({}));
    throw new ApiError(response.status, failure?.code, typeof failure?.message === 'string' ? failure.message : undefined);
  }
  if (response.status === 204) return undefined;
  if (image) {
    if (!response.headers.get('content-type')?.startsWith('image/jpeg')) throw new Error('증거 사진 형식이 올바르지 않아요.');
    return response.blob();
  }
  return response.json();
}
async function api(path, options = {}) {
  const current = session;
  if (!current) throw new Error('로그인이 필요해요.');
  try {
    const result = await request(`/api/v1/admin${path}`, { ...options, token: current.token, signal: current.controller.signal });
    if (session !== current) throw new Error('로그인 상태가 변경됐어요.');
    return result;
  } catch (error) {
    if (session === current && error instanceof ApiError && (error.status === 401 || error.code === 'ADMIN_ACCESS_FORBIDDEN')) {
      clearSession();
      message('login-error', '로그인이 만료됐거나 운영자 권한이 없어요. 다시 로그인해 주세요.');
    }
    throw error;
  }
}
async function run(action) {
  if (busy || !session) return;
  const current = session;
  busy = true;
  byId('workspace').setAttribute('aria-busy', 'true');
  byId('content').inert = true;
  message('error', '');
  message('status', '처리 중…');
  try {
    await action();
    if (session === current && byId('status').textContent === '처리 중…') message('status', '');
  } catch (error) {
    if (session === current) {
      message('status', '');
      message('error', error instanceof Error ? error.message : '요청을 처리하지 못했어요.');
    }
  } finally {
    if (session === current) {
      busy = false;
      byId('workspace').removeAttribute('aria-busy');
      byId('content').inert = false;
    }
  }
}

async function login(credential) {
  if (loginPending || session || !credential) return;
  loginPending = true;
  let token;
  message('login-error', '');
  message('login-status', '운영자 권한을 확인하고 있어요.');
  try {
    const result = await request('/api/v1/auth/social-logins', { method: 'POST', body: { provider: 'GOOGLE', idToken: credential } });
    if (result.result !== 'LOGGED_IN' || typeof result.accessToken !== 'string') throw new Error('가입 및 운영자 등록을 완료한 계정이 필요해요.');
    token = result.accessToken;
    const operator = await request('/api/v1/admin/session', { token });
    session = { token, operator, controller: new AbortController() };
    byId('operator-identity').textContent = `${label(operator.role)} #${operator.id}`;
    byId('login').hidden = true;
    byId('workspace').hidden = false;
    message('login-status', '');
    await run(() => navigate('reports'));
  } catch (error) {
    if (token && !session) void request('/api/v1/auth/logouts', { method: 'POST', token }).catch(() => {});
    message('login-status', '');
    message('login-error', error instanceof Error ? error.message : '로그인에 실패했어요.');
  } finally {
    loginPending = false;
  }
}
function logout() {
  const token = session?.token;
  clearSession();
  if (token) void request('/api/v1/auth/logouts', { method: 'POST', token }).catch(() => {});
  window.google?.accounts.id.disableAutoSelect();
  message('login-status', '로그아웃했어요.');
}
async function initializeLogin() {
  try {
    const config = await request('/operator/config');
    if (!config.googleClientId) throw new Error('서버 Google 로그인 설정이 필요해요.');
    const script = document.createElement('script');
    script.src = 'https://accounts.google.com/gsi/client';
    script.async = true;
    script.addEventListener('load', () => {
      window.google.accounts.id.initialize({ client_id: config.googleClientId, callback: (response) => void login(response.credential) });
      window.google.accounts.id.renderButton(byId('google-sign-in'), { type: 'standard', theme: 'outline', size: 'large', text: 'signin_with' });
      message('login-status', '');
    });
    script.addEventListener('error', () => message('login-error', 'Google 로그인 화면을 불러오지 못했어요. 페이지를 새로고침해 주세요.'));
    document.head.append(script);
  } catch (error) {
    message('login-status', '');
    message('login-error', error instanceof Error ? error.message : '로그인 설정을 확인하지 못했어요.');
  }
}

function navigate(tab, selection) {
  clearImages();
  view.tab = tab;
  view.items = [];
  view.next = view.selection = view.userId = null;
  byId('page-title').textContent = tabTitles[tab];
  for (const nav of document.querySelectorAll('[data-tab]')) {
    if (nav.dataset.tab === tab) nav.setAttribute('aria-current', 'page');
    else nav.removeAttribute('aria-current');
  }
  if (tab === 'sanctions') {
    renderUserSearch();
    return selection ? readUser(selection) : Promise.resolve();
  }
  const left = element('section', 'panel');
  left.append(element('h2', '', tab === 'reports' ? '신고 목록' : '이의제기 목록'));
  const rows = element('div', 'rows');
  rows.id = 'rows';
  left.append(rows);
  const right = element('section', 'panel');
  right.id = 'detail';
  right.append(element('p', 'muted', '목록에서 검토할 항목을 선택해 주세요.'));
  const split = element('div', 'split');
  split.append(left, right);
  byId('content').replaceChildren(split);
  return loadList().then(() => selection ? readSelection(selection) : undefined);
}
async function loadList(more = false) {
  const path = view.tab === 'reports' ? '/reports' : '/sanction-appeals';
  const page = await api(path + (more && view.next ? `?beforeId=${encodeURIComponent(view.next)}` : ''));
  view.items = more ? [...view.items, ...page.items] : page.items;
  view.next = page.nextBeforeId;
  renderList();
}
function renderList() {
  const rows = byId('rows');
  rows.replaceChildren();
  if (!view.items.length) rows.append(element('p', 'muted', '조회된 항목이 없어요.'));
  for (const item of view.items) {
    const report = view.tab === 'reports';
    const row = report ? item : item.appeal;
    const title = report ? `${label(row.targetType)} 신고 #${row.id}` : `이의제기 #${row.id}`;
    const listButton = button('', () => void run(() => readSelection(row.id)), 'row');
    listButton.setAttribute('aria-pressed', String(String(row.id) === String(view.selection)));
    const top = element('div', 'row-top');
    top.append(element('span', 'row-title', title), badge(row.status));
    listButton.append(top, element('span', 'muted', report ? `${label(row.reason)} · ${date(row.createdAt)}` : `처리 기한 ${date(row.dueAt)}`));
    rows.append(listButton);
  }
  if (view.next) rows.append(button('이전 내역 더 보기', () => void run(() => loadList(true)), 'secondary pagination'));
}
async function readSelection(id) {
  const report = view.tab === 'reports';
  const data = await api(`${report ? '/reports' : '/sanction-appeals'}/${encodeURIComponent(id)}`);
  clearImages();
  view.selection = id;
  renderList();
  const target = byId('detail');
  target.replaceChildren();
  if (report) renderReport(target, data);
  else renderAppeal(target, data);
}
async function refreshView() {
  if (view.tab === 'sanctions') {
    if (view.userId) await readUser(view.userId);
    return;
  }
  const selected = view.selection;
  await loadList();
  if (selected !== null) await readSelection(selected);
}

function makeField(spec) {
  const wrapper = element('label', 'field', spec.label);
  const input = document.createElement(spec.options ? 'select' : spec.type === 'textarea' ? 'textarea' : 'input');
  if (spec.options) {
    for (const value of spec.options) {
      const option = element('option', '', spec.optionLabels?.[value] ?? label(value));
      option.value = value;
      input.append(option);
    }
  } else if (spec.type !== 'textarea') input.type = spec.type || 'text';
  input.name = spec.name;
  input.setAttribute('aria-label', spec.label);
  input.required = true;
  if (spec.maxLength) input.maxLength = spec.maxLength;
  if (spec.min !== undefined) input.min = spec.min;
  if (spec.max !== undefined) input.max = spec.max;
  if (spec.pattern) input.pattern = spec.pattern;
  if (spec.value !== undefined) input.value = spec.value;
  wrapper.append(input);
  return wrapper;
}
function form(title, specs, submitText, action, confirmText) {
  const node = element('form', 'form');
  node.append(element('h3', '', title));
  for (const spec of specs) node.append(makeField(spec));
  const submit = element('button', confirmText ? 'danger' : '', submitText);
  submit.type = 'submit';
  node.append(submit);
  node.addEventListener('submit', (event) => {
    event.preventDefault();
    if (busy) return;
    const values = Object.fromEntries(new FormData(node));
    if (confirmText && !window.confirm(confirmText)) return;
    void run(() => action(values));
  });
  return node;
}
function reasonField(maxLength = 300, title = '사유') { return { name: 'reason', label: title, type: 'textarea', maxLength }; }
function retentionForm(title, path) {
  return form(title, [
    { name: 'basis', label: '보존 근거', options: ['LEGAL_OBLIGATION', 'ONGOING_DISPUTE'], optionLabels: { LEGAL_OBLIGATION: '법적 의무', ONGOING_DISPUTE: '진행 중인 분쟁' } },
    { name: 'expiresAt', label: '새 만료 시각 (현재 기기 시간대)', type: 'datetime-local' },
    reasonField(1000, '연장 근거'),
  ], '보존 기간 연장', async (values) => {
    await mutate(path, { ...values, expiresAt: new Date(values.expiresAt).toISOString() });
  }, '선택한 근거와 기한으로 증거 보존을 연장할까요?');
}
async function mutate(path, body) {
  await api(path, { method: 'POST', body });
  message('status', '처리가 완료됐어요.');
  await refreshView();
}
function confirmedButton(title, confirmation, path) {
  return button(title, () => {
    if (!busy && window.confirm(confirmation)) void run(() => mutate(path));
  }, 'danger');
}
function photoButton(container, path, position) {
  const photo = button(`증거 사진 ${position} 보기`, () => void run(async () => {
    const blob = await api(path, { image: true });
    const url = URL.createObjectURL(blob);
    view.images.push(url);
    const image = element('img');
    image.src = url;
    image.alt = `확보된 증거 사진 ${position}`;
    photo.replaceWith(image);
  }));
  container.append(photo);
}

function renderReport(target, data) {
  const report = data.report;
  const path = `/reports/${report.id}`;
  target.append(element('h2', '', `신고 #${report.id}`), details([
    ['대상', `${label(report.targetType)} #${report.targetId}`], ['상태', label(report.status)], ['신고 사유', label(report.reason)],
    ['접수 시각', date(report.createdAt)], ['상세 내용', data.description], ['검토 담당', data.assignedAdminId], ['결과', label(data.resolution)], ['처리 시각', date(data.resolvedAt)],
  ]));
  const reportedMessage = data.evidence.find((entry) => entry.target);
  const targetUserId = report.targetType === 'USER' ? report.targetId : reportedMessage?.senderUserId;
  const actions = element('div', 'actions');
  if (targetUserId) actions.append(button('대상 회원 제재 확인', () => void run(() => navigate('sanctions', targetUserId))));
  if (report.status === 'RECEIVED') actions.append(button('검토 시작', () => void run(() => mutate(`${path}/reviews`)), ''));
  if (report.status === 'REVIEWING') actions.append(confirmedButton('조치 없이 처리 완료', '조치 없음으로 신고를 완료할까요?', `${path}/no-action-resolutions`));
  if (actions.childElementCount) target.append(actions);
  if (report.status === 'REVIEWING') {
    if (targetUserId) target.append(form('제재 결정', [{ name: 'type', label: '제재 유형', options: sanctionOptions },
      reasonField(300, '대상자에게 공개할 제재 사유')], '제재 적용', (values) => mutate(`${path}/sanctions`, values), '회원에게 제재를 적용하고 신고를 완료할까요?'));
  }
  target.append(element('h3', '', '보존된 증거'));
  if (!data.evidence.length && !data.profileEvidence.length) target.append(element('p', 'muted', '조회 가능한 보존 증거가 없어요.'));
  for (const entry of data.evidence) {
    const card = element('article', `evidence${entry.target ? ' target' : ''}`);
    card.append(element('strong', '', `${entry.target ? '신고 대상 메시지' : '주변 메시지'} #${entry.messageId}`), details([
      ['전송 시각', date(entry.sentAt)], ['발신 회원', entry.senderUserId], ['내용', entry.deleted ? '삭제된 메시지' : entry.content], ['보존 기한', date(entry.expiresAt)],
    ]));
    for (let position = 1; position <= entry.imageCount; position++) photoButton(card, `${path}/evidence/${entry.id}/images/${position}`, position);
    target.append(card);
  }
  for (const entry of data.profileEvidence) {
    const card = element('article', 'evidence');
    card.append(element('strong', '', `${label(entry.type)} 증거 #${entry.id}`), element('p', 'muted', `보존 기한 ${date(entry.expiresAt)}`), element('pre', '', JSON.stringify(entry.snapshot, null, 2)));
    if (entry.hasPhoto) photoButton(card, `${path}/evidence/${entry.id}/images/1`, 1);
    target.append(card);
  }
  if (data.evidence.length || data.profileEvidence.length) target.append(retentionForm('증거 보존 연장', `${path}/evidence-retention-extensions`));
}

function renderUserSearch() {
  const panel = element('section', 'panel');
  panel.append(element('h2', '', '회원 ID 조회'));
  const lookup = form('회원 검색', [{ name: 'userId', label: '회원 ID', pattern: '[1-9][0-9]*' }], '조회', (values) => readUser(values.userId));
  panel.append(lookup);
  const detail = element('section', 'panel');
  detail.id = 'user-detail';
  detail.append(element('p', 'muted', '회원 ID를 입력해 주세요.'));
  const split = element('div', 'split');
  split.append(panel, detail);
  byId('content').replaceChildren(split);
}
async function readUser(userId) {
  const path = `/users/${encodeURIComponent(userId)}`;
  const data = await api(`${path}/sanctions`);
  view.userId = userId;
  const target = byId('user-detail');
  target.replaceChildren(element('h2', '', `회원 #${data.userId}`), details([['계정 상태', label(data.accountStatus)]]));
  target.append(element('h3', '', '현재 이용 제한'));
  const active = data.activeRestriction;
  if (active) {
    target.append(details([['제재 ID', active.id], ['유형', label(active.type)], ['사유', active.reason], ['시작', date(active.startsAt)], ['종료 예정', date(active.endsAt)]]));
    const releasePath = active.type === 'TEMP_RESTRICTION' ? `${path}/temporary-restrictions/${active.id}/releases` : `${path}/sanctions/${active.id}/releases`;
    if (data.accountStatus === 'ACTIVE' && active.endsAt && ['TEMP_RESTRICTION', 'SUSPEND_7D', 'SUSPEND_30D'].includes(active.type)) {
      target.append(form('이용 제한 해제', [reasonField(active.type === 'TEMP_RESTRICTION' ? 1000 : 300)], '해제',
        (values) => mutate(releasePath, values), '현재 적용된 이용 제한을 해제할까요?'));
    }
  } else target.append(element('p', 'muted', '현재 적용된 이용 제한이 없어요.'));
  if (data.accountStatus === 'ACTIVE') {
    if (!active) target.append(form('임시 이용 제한', [{ name: 'days', label: '제한 일수', type: 'number', min: 1, max: 7, value: 1 }, reasonField(1000)], '제한 시작',
      (values) => mutate(`${path}/temporary-restrictions`, { ...values, days: Number(values.days) }), '조사 중 임시 이용 제한을 적용할까요?'));
    target.append(form('정식 제재', [{ name: 'type', label: '제재 유형', options: sanctionOptions }, reasonField(300, '대상자에게 공개할 제재 사유')],
      '제재 적용', (values) => mutate(`${path}/sanctions`, values), '선택한 제재를 회원에게 적용할까요?'));
  }
  target.append(element('h3', '', '최근 제재 이력'));
  if (!data.history.length) target.append(element('p', 'muted', '제재 이력이 없어요.'));
  for (const entry of data.history) {
    const card = element('article', 'evidence');
    card.append(element('strong', '', `${label(entry.type)} #${entry.id}`), details([['상태', label(entry.status)], ['사유', entry.reason], ['시작', date(entry.startsAt)], ['종료 예정', date(entry.endsAt)], ['관련 신고', entry.reportId]]));
    if (entry.reportId) card.append(button('관련 신고 열기', () => void run(() => navigate('reports', entry.reportId))));
    target.append(card);
  }
}

function renderAppeal(target, data) {
  const review = data.review;
  const appeal = review.appeal;
  const path = `/sanction-appeals/${appeal.id}`;
  target.append(element('h2', '', `이의제기 #${appeal.id}`), details([
    ['상태', label(appeal.status)], ['회원 ID', data.userId], ['접수 시각', date(appeal.createdAt)], ['처리 기한', date(appeal.dueAt)],
    ['이의제기 내용', review.reason], ['원래 담당자', data.originalAdminId], ['재심사 담당자', review.reviewerAdminId],
    ['재심사 결과', label(appeal.result)], ['결정 사유', appeal.decisionReason],
  ]));
  target.append(element('h3', '', '기존 제재'), details([
    ['제재 ID', data.sanction.id], ['유형', label(data.sanction.type)], ['상태', label(data.sanctionStatus)],
    ['사유', data.sanction.reason], ['시작', date(data.sanction.startsAt)], ['종료 예정', date(data.sanction.endsAt)],
  ]), button('회원 제재 확인', () => void run(() => navigate('sanctions', data.userId))));
  if (data.reportId) target.append(button('관련 신고 열기', () => void run(() => navigate('reports', data.reportId))));
  if (review.hasAttachment) {
    const attachment = element('article', 'evidence');
    photoButton(attachment, `${path}/attachment`, 1);
    target.append(element('h3', '', '이의제기 증빙'), attachment, retentionForm('증빙 보존 연장', `${path}/attachment-retention-extensions`));
  }
  if (appeal.status === 'COMPLETED') return;
  const adminId = session.operator.id;
  if (String(data.originalAdminId) === String(adminId) || (review.reviewerAdminId != null && String(review.reviewerAdminId) !== String(adminId))) {
    target.append(element('p', 'muted', '원래 제재 담당자 또는 다른 재심사 담당자가 지정된 건은 결정할 수 없어요.'));
    return;
  }
  if (!data.extended) target.append(form('재심사 기한 연장', [{ name: 'days', label: '연장 일수', type: 'number', min: 1, max: 7, value: 1 }, reasonField()],
    '기한 연장', (values) => mutate(`${path}/extensions`, { ...values, days: Number(values.days) }), '재심사 기한을 연장할까요?'));
  const outcomes = ['UPHELD', 'RELEASED'];
  if (data.sanction.type === 'SUSPEND_30D' && data.sanctionStatus === 'ACTIVE') outcomes.splice(1, 0, 'REDUCED');
  target.append(form('재심사 결과', [{ name: 'outcome', label: '결과', options: outcomes }, reasonField(300, '결정 사유')], '결과 확정',
    (values) => mutate(`${path}/decisions`, values), '이의제기 재심사 결과를 확정할까요?'));
}

for (const nav of document.querySelectorAll('[data-tab]')) nav.addEventListener('click', () => void run(() => navigate(nav.dataset.tab)));
byId('refresh').addEventListener('click', () => void run(refreshView));
byId('logout').addEventListener('click', logout);
void initializeLogin();

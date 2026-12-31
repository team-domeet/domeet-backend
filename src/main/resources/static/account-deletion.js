const start = document.querySelector('#start');
const approval = document.querySelector('#approval');
const consent = document.querySelector('#consent');
const submit = document.querySelector('#confirm');
const cancel = document.querySelector('#cancel');
const message = document.querySelector('#message');
const storageKey = 'domeet.withdrawal';
let confirmation;

class WithdrawalError extends Error {}

async function post(step, token) {
  const response = await fetch('/api/v1/account-deletion/' + step, {
    method: 'POST',
    headers: { 'X-Withdrawal-Step': token },
    cache: 'no-store',
    mode: 'same-origin',
    redirect: 'error',
  });
  if (response.status === 204 && step === 'confirm') return;
  if (response.ok && step !== 'confirm') return response.json();
  const error = await response.json().catch(() => ({}));
  if (error.code === 'IDENTITY_CI_MISSING') {
    throw new WithdrawalError('본인 확인 정보가 부족해요. 다른 인증 수단으로 다시 시도해 주세요.');
  }
  if (error.code === 'WITHDRAWAL_ACCOUNT_UNAVAILABLE') {
    throw new WithdrawalError('인증 정보와 일치하는 활성 계정을 찾지 못했어요. 아래 이메일로 문의해 주세요.');
  }
  if (response.status === 503) {
    throw new WithdrawalError('지금은 인증 또는 계정 처리가 어려워요. 잠시 후 다시 시도하거나 이메일로 문의해 주세요.');
  }
  throw new WithdrawalError('인증이 완료되지 않았거나 시간이 지났어요. 처음부터 다시 시도해 주세요.');
}

function restart(text) {
  confirmation = undefined;
  approval.hidden = true;
  consent.checked = false;
  submit.disabled = true;
  start.hidden = false;
  start.disabled = false;
  message.textContent = text;
}

async function verify(token) {
  message.textContent = '인증 결과를 확인하고 있어요.';
  const result = await post('verify', token);
  confirmation = result.token;
  start.hidden = true;
  approval.hidden = false;
  message.textContent = '본인인증이 끝났어요. 아직 계정은 삭제되지 않았어요.';
  consent.focus();
}

function loadSdk() {
  if (window.PortOne) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const script = document.createElement('script');
    script.src = 'https://cdn.portone.io/v2/browser-sdk.js';
    script.onload = resolve;
    script.onerror = reject;
    document.head.append(script);
  });
}

start.onclick = async () => {
  start.disabled = true;
  message.textContent = '본인인증 창을 열고 있어요.';
  try {
    const { token, ...request } = await post('start', 'start');
    sessionStorage.setItem(storageKey, token);
    await loadSdk();
    const result = await window.PortOne.requestIdentityVerification({
      ...request,
      redirectUrl: location.origin + location.pathname,
      bypass: { inicisUnified: { flgFixedUser: 'N' } },
    });
    if (!result) return; // On mobile the browser navigates away and returns via redirectUrl.
    sessionStorage.removeItem(storageKey);
    if (result.code || result.identityVerificationId !== request.identityVerificationId) {
      restart('본인인증이 취소되었거나 완료되지 않았어요.');
      return;
    }
    await verify(token);
  } catch (error) {
    restart(error instanceof WithdrawalError ? error.message : '본인인증을 진행하지 못했어요. 다시 시도하거나 아래 이메일로 문의해 주세요.');
  }
};

consent.onchange = () => { submit.disabled = !consent.checked; };
cancel.onclick = () => restart('삭제를 취소했어요. 계정은 그대로 유지돼요.');
submit.onclick = async () => {
  if (!confirmation || !consent.checked) return;
  const token = confirmation;
  confirmation = undefined;
  submit.disabled = true;
  approval.hidden = true;
  message.textContent = '삭제를 처리하고 있어요.';
  try {
    await post('confirm', token);
    message.textContent = '두밋 계정을 삭제했어요. Google을 연결했다면 Google 계정의 연결된 앱 설정에서 권한도 해제해 주세요.';
  } catch {
    restart('삭제 완료 여부를 확인할 수 없어요. 다시 로그인해 보거나 아래 이메일로 문의해 주세요.');
  }
};

async function resume() {
  const query = new URLSearchParams(location.search);
  history.replaceState(null, '', location.pathname);
  try {
    const token = sessionStorage.getItem(storageKey);
    sessionStorage.removeItem(storageKey);
    if (query.has('code')) {
      restart('본인인증이 취소되었거나 완료되지 않았어요.');
    } else if (query.has('identityVerificationId') && token) {
      // Never authorize deletion using an ID supplied in the redirect URL.
      await verify(token);
    } else {
      start.disabled = false;
    }
  } catch (error) {
    restart(error instanceof WithdrawalError ? error.message : '같은 브라우저에서 인증을 다시 시작해 주세요.');
  }
}

void resume();

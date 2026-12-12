(() => {
  'use strict';

  // The access token lives in this variable only: not in the URL, not in any browser storage, not in the page text.
  let accessToken = null;
  let session = null;

  const $ = (id) => document.getElementById(id);

  function newCorrelationId() {
    const random = (window.crypto && window.crypto.randomUUID)
      ? window.crypto.randomUUID().slice(0, 8)
      : Math.random().toString(16).slice(2, 10);
    return 'mlops-' + random;
  }

  /* ---------- talking to the server ---------- */

  async function call(method, path, body) {
    const correlationId = newCorrelationId();
    const headers = { 'Accept': 'application/json', 'X-Correlation-Id': correlationId };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (accessToken !== null) headers['Authorization'] = 'Bearer ' + accessToken;

    let response;
    try {
      response = await fetch(path, {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body),
        cache: 'no-store',
        credentials: 'omit'
      });
    } catch (e) {
      return { method, path, status: 0, statusText: 'network error', data: null, correlationId };
    }

    let data = null;
    try { data = await response.json(); } catch (e) { /* an empty body */ }
    return {
      method, path, status: response.status, statusText: response.statusText, data,
      correlationId: response.headers.get('X-Correlation-Id') || correlationId
    };
  }

  /* ---------- showing an answer ---------- */

  function line(label, value, className) {
    const row = document.createElement('div');
    row.className = 'line' + (className ? ' ' + className : '');
    const key = document.createElement('span');
    key.className = 'key';
    key.textContent = label;
    const val = document.createElement('span');
    val.className = 'val';
    val.textContent = value;
    row.append(key, val);
    return row;
  }

  function showResult(r) {
    const box = $('result');
    box.className = 'result';
    box.replaceChildren();

    const failed = r.status === 0 || r.status >= 400;
    const notSent = r.status === 0 && r.method === '-';
    const head = line('HTTP', notSent ? 'not sent (' + r.statusText + ')'
      : r.status === 0 ? 'no answer from the server'
      : r.status + ' ' + r.statusText, failed ? 'bad' : 'good');
    box.append(line('Call', r.method + ' ' + r.path), head);

    if (r.data && r.data.code) {
      box.append(
        line('code', r.data.code, 'bad'),
        line('message', r.data.message || ''),
        line('correlationId', r.data.correlationId || r.correlationId));
    } else if (r.data && r.data.status) {
      box.append(line('status in JSON', r.data.status, 'good'));
    }

    if (r.data && !r.data.accessToken) {
      const pre = document.createElement('pre');
      pre.textContent = JSON.stringify(r.data, null, 2);
      box.append(pre);
    }

    if (r.status === 401 && session === null) {
      box.append(line('note', 'No valid token: this is what the next call looks like after logout.'));
    }
  }

  function showLoginError(r) {
    const box = $('login-alert');
    box.replaceChildren();
    if (r.status === 0) {
      box.append(line('error', 'Could not reach the server.'));
    } else {
      const d = r.data || {};
      box.append(
        line('code', d.code || ('HTTP ' + r.status)),
        line('message', d.message || 'the request failed'),
        line('correlationId', d.correlationId || r.correlationId));
    }
    box.hidden = false;
  }

  /* ---------- session ---------- */

  function renderSession() {
    const signedIn = session !== null;
    $('login-form').hidden = signedIn;
    $('signed-in').hidden = !signedIn;
    $('session-note').hidden = signedIn;
    if (signedIn) {
      $('who-name').textContent = session.username;
      $('who-role').textContent = session.role;
      $('who-expires').textContent = Math.round(session.expiresIn / 60) + ' minutes (' + session.expiresIn + ' seconds)';
    }
  }

  async function login(event) {
    event.preventDefault();
    $('login-alert').hidden = true;
    const username = $('username').value.trim();
    const password = $('password').value;

    const r = await call('POST', '/api/v1/auth/login', { username, password });
    if (r.status !== 200 || !r.data || !r.data.accessToken) {
      accessToken = null;
      session = null;
      $('password').value = '';
      showLoginError(r);
      renderSession();
      return;
    }

    accessToken = r.data.accessToken;
    const me = await call('GET', '/api/me');
    if (me.status !== 200) {
      accessToken = null;
      showLoginError(me);
      return;
    }
    const roles = me.data.authorities.map((a) => a.replace(/^ROLE_/, ''));
    session = { username: me.data.username, role: roles.join(', '), expiresIn: r.data.expiresIn };
    $('password').value = '';
    renderSession();
    showResult(me);
  }

  function logout() {
    accessToken = null;
    session = null;
    $('login-alert').hidden = true;
    renderSession();
    $('session-note').textContent = 'Signed out. The token variable is dropped, so the next call is 401.';
  }

  /* ---------- model calls ---------- */

  async function run(method, path, body) {
    const r = await call(method, path, body);
    if (r.status === 401 && session !== null) {
      accessToken = null;
      session = null;
      renderSession();
      $('session-note').textContent = 'The token is no longer valid. Sign in again.';
    }
    if (r.status === 201 && r.data && r.data.id) $('model-id').value = r.data.id;
    showResult(r);
  }

  function modelId() {
    const id = $('model-id').value.trim();
    if (id === '') {
      showResult({ method: '-', path: '(no model id)', status: 0, statusText: 'create a model first', data: null });
      return null;
    }
    return id;
  }

  function create(event) {
    event.preventDefault();
    run('POST', '/api/v1/models', { businessKey: $('business-key').value, name: $('model-name').value });
  }

  function read() {
    const id = modelId();
    if (id) run('GET', '/api/v1/models/' + encodeURIComponent(id));
  }

  function evaluate() {
    const id = modelId();
    if (!id) return;
    const accuracy = Number($('accuracy').value.replace(',', '.'));
    run('POST', '/api/v1/models/' + encodeURIComponent(id) + '/evaluate', { accuracy });
  }

  function promote() {
    const id = modelId();
    if (id) run('POST', '/api/v1/models/' + encodeURIComponent(id) + '/promote');
  }

  /* ---------- wiring ---------- */

  $('login-form').addEventListener('submit', login);
  $('logout-btn').addEventListener('click', logout);
  $('create-form').addEventListener('submit', create);
  $('read-btn').addEventListener('click', read);
  $('evaluate-btn').addEventListener('click', evaluate);
  $('promote-btn').addEventListener('click', promote);
  document.querySelectorAll('.fill').forEach((button) => {
    button.addEventListener('click', () => {
      $('username').value = button.dataset.user;
      $('password').value = button.dataset.pass;
    });
  });

  renderSession();
})();

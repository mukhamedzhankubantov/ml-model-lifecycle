(() => {
  'use strict';

  let accessToken = null;
  let session = null;
  const models = [];
  const activity = [];
  const MAX_ACTIVITY = 8;

  const DEV_PASSWORDS = { admin: 'admin-dev' };
  const STATUS_TEXT = {
    0: 'No response', 200: 'OK', 201: 'Created', 400: 'Bad Request', 401: 'Unauthorized',
    403: 'Forbidden', 404: 'Not Found', 409: 'Conflict', 415: 'Unsupported Media Type',
    500: 'Server Error'
  };
  const NO_MODEL_ID = '00000000-0000-0000-0000-000000000000';

  const $ = (id) => document.getElementById(id);

  function h(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined) node.textContent = text;
    return node;
  }

  function newCorrelationId() {
    if (window.crypto && typeof window.crypto.randomUUID === 'function') {
      return window.crypto.randomUUID();
    }
    return 'page-' + Date.now().toString(36) + '-' + Math.random().toString(36).slice(2, 10);
  }

  function newBusinessKey() {
    return 'ML-' + Date.now().toString(36).toUpperCase();
  }

  async function call(method, path, body, options) {
    const useToken = !(options && options.auth === false) && accessToken !== null;
    const correlationId = newCorrelationId();
    const headers = { 'Accept': 'application/json', 'X-Correlation-Id': correlationId };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (useToken) headers['Authorization'] = 'Bearer ' + accessToken;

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
      return { call: method + ' ' + path, status: 0, data: null, correlationId, networkError: true };
    }

    let data = null;
    try { data = await response.json(); } catch (e) {}

    const result = { call: method + ' ' + path, status: response.status, data, correlationId, usedToken: useToken };
    if (response.status === 401 && useToken) {
      endSession();
      showAlert(result, 'Your session has ended. Sign in again.');
    }
    return result;
  }

  function showView(name) {
    $('view-home').hidden = name !== 'home';
    $('view-workspace').hidden = name !== 'workspace';
    window.scrollTo(0, 0);
  }

  function badge(status) {
    return h('span', 'badge ' + String(status).toLowerCase(), status);
  }

  function httpChip(r) {
    const ok = r.status >= 200 && r.status < 300;
    const label = r.status ? ('HTTP ' + r.status + ' ' + (STATUS_TEXT[r.status] || '')).trim() : 'No response';
    return h('span', 'http ' + (ok ? 'ok' : 'err'), label);
  }

  function isError(r) {
    return r.networkError || (r.data && r.data.code);
  }

  function showAlert(r, heading) {
    const box = $('login-alert');
    box.replaceChildren();
    box.className = 'alert ' + (isError(r) ? 'err' : 'ok');

    if (heading) box.append(h('strong', '', heading));
    if (r.networkError) {
      box.append(h('span', '', 'Could not reach the server.'));
    } else if (r.data && r.data.code) {
      box.append(h('strong', '', r.status + ' · ' + r.data.code));
      box.append(h('span', '', r.data.message));
      box.append(h('span', 'mono', 'correlationId ' + r.data.correlationId));
    } else if (r.data && r.data.username) {
      box.append(h('span', '', 'Signed in as ' + r.data.username + '.'));
    }
    box.hidden = false;
  }

  function clearAlert() {
    const box = $('login-alert');
    box.replaceChildren();
    box.hidden = true;
  }

  function addActivity(r, note) {
    activity.unshift({ r, note, at: new Date() });
    activity.length = Math.min(activity.length, MAX_ACTIVITY);
    renderActivity();
  }

  function renderActivity() {
    const list = $('activity-list');
    list.replaceChildren();
    $('activity-empty').hidden = activity.length > 0;

    activity.forEach(({ r, note, at }) => {
      const li = h('li', 'act');
      const top = h('div', 'act-top');
      top.append(h('span', 'act-call', r.call), httpChip(r), h('span', 'act-time', at.toLocaleTimeString()));
      li.append(top);

      const body = h('div', 'act-body');
      if (r.networkError) {
        body.append(h('span', '', 'Could not reach the server.'));
      } else if (r.data && r.data.code) {
        body.append(h('strong', '', r.data.code), h('span', '', r.data.message),
          h('span', 'mono', 'correlationId ' + r.data.correlationId));
      } else if (r.data && r.data.status) {
        body.append(badge(r.data.status), h('span', '', r.data.name + ' · ' + r.data.businessKey));
      } else if (r.data && r.data.username && r.data.authorities) {
        body.append(h('span', '', r.data.username + ' · ' + r.data.authorities.join(', ')));
      } else if (r.data && r.data.username && r.data.role) {
        body.append(h('span', '', r.data.username + ' · ' + r.data.role));
      }
      if (body.childNodes.length > 0) li.append(body);
      if (note) li.append(h('p', 'act-note', note));
      list.append(li);
    });
  }

  function roleNames(authorities) {
    return (authorities || []).filter((a) => a.startsWith('ROLE_')).map((a) => a.slice('ROLE_'.length));
  }

  function renderSession() {
    if (!session) return;
    const senior = session.roles.includes('ADMIN');
    $('who-name').textContent = session.name;
    const pill = $('who-role');
    pill.textContent = session.roles.join(', ') || 'no role';
    pill.className = 'pill ' + (senior ? 'senior' : session.roles.includes('USER') ? 'junior' : '');
    $('who-avatar').src = senior ? 'img/lead.svg' : 'img/scientist.svg';
    $('who-exp').textContent = 'Session ' + Math.round(session.expiresIn / 60) + ' min (' + session.expiresIn + ' s)';
    $('ws-hint').textContent = senior
      ? 'You are the admin: you can register, evaluate and promote models.'
      : 'You can register and evaluate models. Promoting needs the admin role.';
  }

  function endSession() {
    accessToken = null;
    session = null;
    showView('home');
  }

  async function onLogin(event) {
    event.preventDefault();
    const username = $('username').value;
    const password = $('password').value;
    $('password').value = '';
    clearAlert();
    await signIn(username, password);
  }

  async function onRegister(event) {
    event.preventDefault();
    const username = $('reg-username').value;
    const password = $('reg-password').value;
    $('reg-password').value = '';
    clearAlert();

    const created = await call('POST', '/api/v1/auth/register', { username, password }, { auth: false });
    if (created.status !== 201) {
      showAlert(created);
      return;
    }
    $('reg-username').value = '';
    await signIn(created.data.username, password, created);
  }

  function showTab(name) {
    const registering = name === 'register';
    $('login-form').hidden = registering;
    $('register-form').hidden = !registering;
    $('tab-login').classList.toggle('active', !registering);
    $('tab-register').classList.toggle('active', registering);
    $('tab-login').setAttribute('aria-selected', String(!registering));
    $('tab-register').setAttribute('aria-selected', String(registering));
    clearAlert();
  }

  async function signIn(username, password, registered) {
    const login = await call('POST', '/api/v1/auth/login', { username, password }, { auth: false });
    if (login.status !== 200 || !login.data || !login.data.accessToken) {
      accessToken = null;
      session = null;
      showAlert(login);
      return;
    }

    accessToken = login.data.accessToken;
    const expiresIn = Number(login.data.expiresIn);

    const me = await call('GET', '/api/me');
    if (me.status !== 200 || !me.data) {
      accessToken = null;
      showAlert(me, 'Could not read your profile.');
      return;
    }

    session = { name: me.data.username, roles: roleNames(me.data.authorities), expiresIn };
    if (registered) addActivity(registered, 'Account created. You are a user.');
    addActivity({ call: login.call, status: login.status, data: null, correlationId: login.correlationId },
      'Signed in. Session lasts ' + Math.round(expiresIn / 60) + ' minutes.');
    addActivity(me);
    renderSession();
    renderModels();
    showView('workspace');
  }

  async function probeWithoutToken() {
    const path = models.length > 0 ? '/api/v1/models/' + encodeURIComponent(models[0].id) : '/api/me';
    const r = await call('GET', path, undefined, { auth: false });
    showAlert(r, 'Request without a token');
  }

  async function onLogout() {
    endSession();
    $('password').value = '';
    await probeWithoutToken();
  }

  function upsert(model) {
    const entry = { id: model.id, key: model.businessKey, name: model.name, status: model.status };
    const i = models.findIndex((m) => m.id === entry.id);
    if (i >= 0) models[i] = Object.assign(models[i], entry);
    else models.unshift(entry);
    renderModels();
  }

  function renderModels() {
    const body = $('models-body');
    body.replaceChildren();
    $('models-empty').hidden = models.length > 0;
    $('models-table').hidden = models.length === 0;

    models.forEach((m) => {
      const tr = h('tr');

      const name = h('td');
      name.append(h('span', 'm-name', m.name), h('span', 'm-key', m.key));

      const status = h('td');
      status.append(badge(m.status));

      const actions = h('td');
      const box = h('div', 'actions');

      const evaluate = h('button', 'btn ghost small', 'Evaluate');
      evaluate.type = 'button';
      evaluate.addEventListener('click', guarded(() => evaluateModel(m.id)));

      const accuracy = h('input');
      accuracy.type = 'number';
      accuracy.min = '0';
      accuracy.max = '1';
      accuracy.step = '0.01';
      accuracy.value = '0.91';
      accuracy.setAttribute('aria-label', 'Accuracy for ' + m.name);

      const promote = h('button', 'btn lock small', 'Promote');
      promote.type = 'button';
      promote.addEventListener('click', guarded(() => promoteModel(m.id, accuracy.valueAsNumber)));

      const refresh = h('button', 'btn ghost small', 'Refresh');
      refresh.type = 'button';
      refresh.addEventListener('click', guarded(() => readModel(m.id)));

      const promoteBox = h('span', 'promote-box');
      promoteBox.append(accuracy, promote);
      box.append(evaluate, promoteBox, refresh);
      actions.append(box);

      tr.append(name, status, actions);
      body.append(tr);
    });
  }

  const modelPath = (id, suffix) => '/api/v1/models/' + encodeURIComponent(id) + (suffix || '');

  async function onCreate(event) {
    event.preventDefault();
    const r = await call('POST', '/api/v1/models', {
      businessKey: $('key').value,
      name: $('name').value
    });
    addActivity(r);
    if (r.status === 201 && r.data) {
      upsert(r.data);
      $('key').value = newBusinessKey();
    }
  }

  async function readModel(id) {
    const r = await call('GET', modelPath(id));
    addActivity(r);
    if (r.status === 200 && r.data) upsert(r.data);
  }

  async function evaluateModel(id) {
    const r = await call('POST', modelPath(id, '/evaluate'));
    addActivity(r);
    if (r.status === 200 && r.data) upsert(r.data);
  }

  async function promoteModel(id, accuracy) {
    const known = models.find((m) => m.id === id);
    const before = known ? known.status : null;

    const r = await call('POST', modelPath(id, '/promote'), { accuracy: Number.isNaN(accuracy) ? null : accuracy });

    if (r.status === 200 && r.data) {
      upsert(r.data);
      addActivity(r, (before ? before + ' → ' : 'Now ') + r.data.status);
      return;
    }

    let note = null;
    const again = await call('GET', modelPath(id));
    if (again.status === 200 && again.data) {
      note = before && before === again.data.status
        ? 'Nothing changed: status is still ' + again.data.status + '.'
        : 'Status is ' + again.data.status + '.';
      upsert(again.data);
    }
    addActivity(r, note);
  }

  function fillDemo(event) {
    const who = event.currentTarget.getAttribute('data-fill');
    $('username').value = who;
    $('password').value = DEV_PASSWORDS[who] || '';
    $('password').focus();
  }

  function guarded(fn) {
    return async (event) => {
      const buttons = document.querySelectorAll('button');
      buttons.forEach((b) => { b.disabled = true; });
      try {
        await fn(event);
      } finally {
        document.querySelectorAll('button').forEach((b) => { b.disabled = false; });
      }
    };
  }

  $('login-form').addEventListener('submit', guarded(onLogin));
  $('register-form').addEventListener('submit', guarded(onRegister));
  document.querySelectorAll('[data-tab]').forEach((b) =>
    b.addEventListener('click', () => showTab(b.getAttribute('data-tab'))));
  $('logout-btn').addEventListener('click', guarded(onLogout));
  $('probe-btn').addEventListener('click', guarded(probeWithoutToken));
  $('create-form').addEventListener('submit', guarded(onCreate));
  document.querySelectorAll('[data-fill]').forEach((b) => b.addEventListener('click', fillDemo));

  $('key').value = newBusinessKey();
  renderModels();
  renderActivity();
  showView('home');
})();

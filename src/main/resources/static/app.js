(() => {
  'use strict';

  const MODELS = '/api/v1/models';
  const CATALOG = '/api/v1/catalog';
  const ACTIVITY = '/api/v1/activity?limit=500';
  const POLICY = '/api/v1/policy';
  const OVERVIEW = '/api/v1/overview';
  const USERS = '/api/v1/users';
  const PAGES = ['models', 'review', 'catalog', 'overview', 'activity', 'users'];
  const DEFAULT_POLICY = { minAccuracy: 0.8, minF1: 0.7, maxLatencyMs: 500 };

  let accessToken = null;
  let session = null;
  let policy = DEFAULT_POLICY; // only a hint on screen; the server enforces the rules
  let models = [];             // the page of the registry that is on screen
  let total = 0;               // how many models match the filters, over all pages
  let stats = null;            // models per status in the whole registry (or of one owner)
  let reviewQueue = [];        // evaluated models waiting for the admin
  let reviewTotal = 0;
  let overview = null;
  const known = new Map();     // every model this page has seen, so a link can open it by id
  let selectedId = null;
  const filter = { query: '', status: 'ALL', mine: false, owner: '', sort: 'NEWEST', page: 0, size: 25 };
  let reviewShown = 20;
  let searchTimer = null;
  let users = null;            // null until the admin opens the accounts tab

  let currentPage = 'models';
  let catalog = null;          // null until the catalog tab is opened
  const cat = { query: '', task: '', library: '', license: '', sort: 'downloads', shown: 24 };
  const compared = [];         // Hugging Face ids chosen for comparison
  let activity = null;
  const actFilter = { type: '' };

  const STATUS_LABEL = {
    DRAFT: 'Draft', EVALUATED: 'Evaluated', PRODUCTION: 'In production', REJECTED: 'Rejected'
  };
  const STEP_ORDER = ['DRAFT', 'EVALUATED', 'PRODUCTION'];

  // Measured values: percent fields are typed as 0-100 and sent as fractions.
  const METRIC_FIELDS = [
    { key: 'precision', label: 'Precision (%)', percent: true },
    { key: 'recall', label: 'Recall (%)', percent: true },
    { key: 'f1', label: 'F1 (%)', percent: true },
    { key: 'latencyMs', label: 'Latency (ms)', percent: false }
  ];

  const $ = (id) => document.getElementById(id);

  function h(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = text;
    return node;
  }

  /* ---------- formatting ---------- */

  const dateTime = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' });

  function formatDate(iso) {
    return iso ? dateTime.format(new Date(iso)) : '—';
  }

  function ago(iso) {
    if (!iso) return '—';
    const seconds = Math.max(0, Math.round((Date.now() - new Date(iso).getTime()) / 1000));
    if (seconds < 60) return 'just now';
    if (seconds < 3600) return Math.round(seconds / 60) + ' min ago';
    if (seconds < 86400) return Math.round(seconds / 3600) + ' h ago';
    if (seconds < 7 * 86400) return Math.round(seconds / 86400) + ' d ago';
    return formatDate(iso);
  }

  function isNone(value) {
    return value === null || value === undefined;
  }

  function percent(fraction) {
    return isNone(fraction) ? '—' : (fraction * 100).toFixed(1) + '%';
  }

  function millis(value) {
    return isNone(value) ? '—' : Number(value.toFixed(1)) + ' ms';
  }

  // 0.8 -> "80%": a threshold reads better without the decimals a measurement has.
  function wholePercent(fraction) {
    return Number((fraction * 100).toFixed(1)) + '%';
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

  function nextVersion(version) {
    const parts = String(version || '1.0.0').split('.');
    const last = parts[parts.length - 1];
    if (/^\d+$/.test(last)) {
      parts[parts.length - 1] = String(Number(last) + 1);
      return parts.join('.');
    }
    return parts.join('.') + '.1';
  }

  /* ---------- talking to the server ---------- */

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
      return { status: 0, data: null, correlationId, networkError: true };
    }

    let data = null;
    try { data = await response.json(); } catch (e) { /* empty body */ }

    const result = { status: response.status, data, correlationId };
    const counted = response.headers.get('X-Total-Count');
    if (counted !== null && counted !== '' && Number.isFinite(Number(counted))) result.total = Number(counted);
    if (response.status === 401 && useToken) {
      endSession();
      showLoginAlert(result, 'Your session has ended. Sign in again.');
    }
    return result;
  }

  function messageOf(r) {
    if (r.networkError) return 'Could not reach the server.';
    if (r.data && r.data.message) return r.data.message;
    return 'The request failed (HTTP ' + r.status + ').';
  }

  /* ---------- messages ---------- */

  function fillAlert(box, kind, message, correlationId) {
    box.replaceChildren(h('span', '', message));
    if (correlationId) box.append(h('span', 'mono', 'ref ' + correlationId));
    box.className = 'dlg-alert alert ' + kind;
    box.hidden = false;
  }

  function clearDialogAlerts() {
    document.querySelectorAll('.dlg-alert').forEach((box) => {
      box.replaceChildren();
      box.hidden = true;
    });
  }

  function toast(message, kind) {
    const box = $('toasts');
    const node = h('div', 'toast ' + kind, message);
    box.append(node);
    while (box.children.length > 3) box.firstChild.remove();
    window.setTimeout(() => node.remove(), 5000);
  }

  // A message goes where the user is looking: inside the open dialog, or as a toast.
  function say(message, kind, correlationId) {
    const open = document.querySelector('dialog[open] .dlg-alert');
    if (open) fillAlert(open, kind, message, correlationId);
    else toast(message, kind);
  }

  function sayError(r) {
    say(messageOf(r), 'err', r.data && r.data.code ? r.correlationId : null);
  }

  function showLoginAlert(r, heading) {
    const box = $('login-alert');
    box.replaceChildren();
    const failed = r.networkError || (r.data && r.data.code);
    box.className = 'alert ' + (failed ? 'err' : 'ok');
    if (heading) box.append(h('strong', '', heading));
    if (failed) {
      box.append(h('span', '', messageOf(r)));
      if (r.data && r.data.correlationId) box.append(h('span', 'mono', 'ref ' + r.data.correlationId));
    }
    box.hidden = false;
  }

  function clearLoginAlert() {
    const box = $('login-alert');
    box.replaceChildren();
    box.hidden = true;
  }

  /* ---------- views and session ---------- */

  function showView(name) {
    $('view-home').hidden = name !== 'home';
    $('view-workspace').hidden = name !== 'workspace';
    window.scrollTo(0, 0);
  }

  function showPage(name) {
    currentPage = name;
    PAGES.forEach((p) => { $('page-' + p).hidden = p !== name; });
    document.querySelectorAll('.nav-tab').forEach((b) => {
      const active = b.getAttribute('data-page') === name;
      b.classList.toggle('active', active);
      b.setAttribute('aria-selected', String(active));
    });
    if (name === 'catalog' && catalog === null) loadCatalog();
    if (name === 'users') loadUsers();
    if (name === 'overview') loadOverview();
    if (name === 'activity') loadActivity();
    renderCompareBar();
  }

  function roleNames(authorities) {
    return (authorities || []).filter((a) => a.startsWith('ROLE_')).map((a) => a.slice('ROLE_'.length));
  }

  function isAdmin() {
    return !!session && session.roles.includes('ADMIN');
  }

  function renderSession() {
    const admin = isAdmin();
    $('who-name').textContent = session.name;
    const pill = $('who-role');
    pill.textContent = session.roles.join(', ') || 'no role';
    pill.className = 'pill ' + (admin ? 'senior' : session.roles.includes('USER') ? 'junior' : '');
    $('who-avatar').src = admin ? 'img/lead.svg' : 'img/scientist.svg';
    $('nav-review').hidden = !admin;
    $('nav-users').hidden = !admin;
    $('ws-hint').textContent = admin
      ? 'You are the admin: you can register, evaluate, promote and reject models.'
      : 'You can register and evaluate models. Promoting and rejecting need the admin role.';
  }

  function endSession() {
    accessToken = null;
    session = null;
    models = [];
    total = 0;
    stats = null;
    reviewQueue = [];
    reviewTotal = 0;
    reviewShown = REVIEW_STEP;
    overview = null;
    known.clear();
    window.clearTimeout(searchTimer);
    selectedId = null;
    catalog = null;
    activity = null;
    users = null;
    policy = DEFAULT_POLICY;
    compared.length = 0;
    document.querySelectorAll('dialog[open]').forEach((d) => d.close());
    showPage('models');
    showView('home');
  }

  async function signIn(username, password) {
    const login = await call('POST', '/api/v1/auth/login', { username, password }, { auth: false });
    if (login.status !== 200 || !login.data || !login.data.accessToken) {
      accessToken = null;
      session = null;
      showLoginAlert(login);
      return;
    }

    accessToken = login.data.accessToken;
    const me = await call('GET', '/api/me');
    if (me.status !== 200 || !me.data) {
      accessToken = null;
      showLoginAlert(me, 'Could not read your profile.');
      return;
    }

    session = { name: me.data.username, roles: roleNames(me.data.authorities) };
    resetFilters();
    await loadPolicy();
    renderSession();
    showPage('models');
    await refreshAll();
    showView('workspace');
  }

  async function onLogin(event) {
    event.preventDefault();
    const username = $('username').value;
    const password = $('password').value;
    $('password').value = '';
    clearLoginAlert();
    await signIn(username, password);
  }

  async function onRegister(event) {
    event.preventDefault();
    const username = $('reg-username').value;
    const password = $('reg-password').value;
    $('reg-password').value = '';
    clearLoginAlert();

    const created = await call('POST', '/api/v1/auth/register', { username, password }, { auth: false });
    if (created.status !== 201) {
      showLoginAlert(created);
      return;
    }
    $('reg-username').value = '';
    await signIn(created.data.username, password);
  }

  function showTab(name) {
    const registering = name === 'register';
    $('login-form').hidden = registering;
    $('register-form').hidden = !registering;
    $('tab-login').classList.toggle('active', !registering);
    $('tab-register').classList.toggle('active', registering);
    $('tab-login').setAttribute('aria-selected', String(!registering));
    $('tab-register').setAttribute('aria-selected', String(registering));
    clearLoginAlert();
  }

  function onLogout() {
    $('password').value = '';
    clearLoginAlert();
    endSession();
  }

  /* ---------- small building blocks ---------- */

  const modelPath = (id, suffix) => MODELS + '/' + encodeURIComponent(id) + (suffix || '');

  function badge(status) {
    return h('span', 'badge ' + String(status).toLowerCase(), STATUS_LABEL[status] || status);
  }

  function meter(accuracy) {
    const box = h('span', 'acc');
    if (isNone(accuracy)) {
      box.append(h('span', 'muted', '—'));
      return box;
    }
    const bar = h('span', 'meter');
    bar.setAttribute('aria-hidden', 'true');
    const fill = h('span', 'meter-fill ' + (accuracy >= policy.minAccuracy ? 'good' : 'low'));
    fill.style.width = Math.max(0, Math.min(100, accuracy * 100)) + '%';
    bar.append(fill);
    box.append(bar, h('span', 'acc-n', percent(accuracy)));
    return box;
  }

  // Four optional number inputs; read() gives only the ones that were filled in.
  function metricInputs(prefix) {
    const node = h('div', 'grid-4');
    const inputs = {};
    METRIC_FIELDS.forEach((f) => {
      const cell = h('div');
      const label = h('label', '', f.label);
      label.setAttribute('for', prefix + f.key);
      const input = h('input');
      input.id = prefix + f.key;
      input.type = 'number';
      input.min = '0';
      if (f.percent) input.max = '100';
      input.step = '0.1';
      inputs[f.key] = input;
      cell.append(label, input);
      node.append(cell);
    });
    return {
      node,
      // Shows the values of a model; one that was never measured leaves its field empty.
      set(source) {
        METRIC_FIELDS.forEach((f) => {
          const value = source ? source[f.key] : null;
          inputs[f.key].value = isNone(value) ? '' : String(f.percent ? Number((value * 100).toFixed(2)) : value);
        });
      },
      read() {
        const values = {};
        METRIC_FIELDS.forEach((f) => {
          const raw = inputs[f.key].valueAsNumber;
          if (Number.isNaN(raw)) return;
          values[f.key] = f.percent ? Number((raw / 100).toFixed(4)) : raw;
        });
        return values;
      }
    };
  }

  // state is 'ok' or 'bad' to colour a value against a rule, or empty for a plain fact.
  function chip(label, value, state) {
    const node = h('span', 'chip' + (state ? ' ' + state : ''));
    node.append(h('span', 'chip-l', label), h('strong', '', value));
    return node;
  }

  /* ---------- production rules ---------- */

  async function loadPolicy() {
    const r = await call('GET', POLICY);
    const ok = r.status === 200 && r.data
      && [r.data.minAccuracy, r.data.minF1, r.data.maxLatencyMs].every((v) => typeof v === 'number');
    policy = ok ? r.data : DEFAULT_POLICY; // a failed call keeps the defaults, the server decides anyway
    $('review-rule').textContent = 'Evaluated models waiting for a decision, longest wait first. ' + ruleText() +
      ' A rejection needs a reason and is final.';
  }

  function ruleText() {
    return 'To go to production a model needs accuracy of at least ' + wholePercent(policy.minAccuracy) +
      '. F1 and latency count too when they were measured: F1 of at least ' + wholePercent(policy.minF1) +
      ' and latency of at most ' + Number(policy.maxLatencyMs.toFixed(1)) + ' ms.';
  }

  // 'ok' or 'bad' for one measured value, '' when it was not measured.
  function ruleState(value, passes) {
    if (isNone(value)) return '';
    return passes(value) ? 'ok' : 'bad';
  }

  const meetsAccuracy = (v) => v >= policy.minAccuracy;
  const meetsF1 = (v) => v >= policy.minF1;
  const meetsLatency = (v) => v <= policy.maxLatencyMs;

  // What the server would refuse on, in words. Accuracy is typed when promoting, so only a stored one counts.
  function ruleProblems(m) {
    const problems = [];
    if (ruleState(m.accuracy, meetsAccuracy) === 'bad') {
      problems.push('accuracy ' + percent(m.accuracy) + ' is below ' + wholePercent(policy.minAccuracy));
    }
    if (ruleState(m.f1, meetsF1) === 'bad') {
      problems.push('F1 ' + percent(m.f1) + ' is below ' + wholePercent(policy.minF1));
    }
    if (ruleState(m.latencyMs, meetsLatency) === 'bad') {
      problems.push('latency ' + millis(m.latencyMs) + ' is above ' + Number(policy.maxLatencyMs.toFixed(1)) + ' ms');
    }
    return problems;
  }

  function ruleLine(m) {
    const problems = ruleProblems(m);
    if (problems.length > 0) {
      const text = problems.join('; ');
      return h('p', 'gate bad', 'The server will refuse this one: ' + text.charAt(0).toUpperCase() + text.slice(1) + '.');
    }
    if (isNone(m.f1) && isNone(m.latencyMs) && isNone(m.accuracy)) {
      return h('p', 'gate muted', 'F1 and latency were not measured, so only accuracy is checked.');
    }
    return h('p', 'gate ok', 'The measured values meet the production rules.');
  }

  function promoteBox(m) {
    const box = h('div', 'acc-input');
    const label = h('label', '', 'Accuracy (%)');
    const inputId = 'promote-accuracy-' + m.id;
    label.setAttribute('for', inputId);
    const input = h('input');
    input.id = inputId;
    input.type = 'number';
    input.min = '0';
    input.max = '100';
    input.step = '0.1';
    input.value = isNone(m.accuracy) ? '90' : String(Number((m.accuracy * 100).toFixed(1)));
    const button = h('button', 'btn lock', 'Promote');
    button.type = 'button';
    button.addEventListener('click', guarded(() => promoteModel(m.id, input.valueAsNumber)));
    box.append(label, input, button);
    return box;
  }

  function rejectBox(m) {
    const box = h('div', 'reject-box');
    const reason = h('input');
    reason.type = 'text';
    reason.maxLength = 500;
    reason.placeholder = 'Reason for rejecting';
    reason.setAttribute('aria-label', 'Reason for rejecting ' + m.name);
    const button = h('button', 'btn danger', 'Reject');
    button.type = 'button';
    button.addEventListener('click', guarded(() => rejectModel(m.id, reason.value)));
    box.append(reason, button);
    return box;
  }

  /* ---------- the model list ---------- */

  // The list is the server's answer, one page at a time. Searching, sorting and counting happen there, so the
  // page stays quick when the registry holds thousands of models.

  const MAX_PAGE = 500;        // the most models the server gives in one answer
  const MAX_EXPORT = 10000;
  const SEARCH_DELAY_MS = 250;
  const REVIEW_STEP = 20;
  const grouped = new Intl.NumberFormat();

  // Whose models the list is about: the account chosen on the accounts page, or the signed-in user.
  function scopeOwner() {
    if (filter.owner) return filter.owner;
    return filter.mine && session ? session.name : '';
  }

  function isFiltered() {
    return filter.query.trim() !== '' || filter.status !== 'ALL' || scopeOwner() !== '';
  }

  // The one place where what the user chose becomes the query string the server understands.
  function listParams(page, size) {
    const p = new URLSearchParams();
    p.set('page', String(page));
    p.set('size', String(size));
    p.set('sort', filter.sort);
    if (filter.status !== 'ALL') p.set('status', filter.status);
    const q = filter.query.trim();
    if (q) p.set('q', q);
    const owner = scopeOwner();
    if (owner) p.set('owner', owner);
    return p.toString();
  }

  function remember(list) {
    list.forEach((m) => known.set(m.id, m));
  }

  function resetFilters() {
    filter.query = '';
    filter.status = 'ALL';
    filter.mine = false;
    filter.owner = '';
    filter.sort = 'NEWEST';
    filter.page = 0;
    $('search').value = '';
  }

  function pageCount() {
    return Math.max(1, Math.ceil(total / filter.size));
  }

  function renderStats() {
    const s = stats || { total: 0, draft: 0, evaluated: 0, production: 0, rejected: 0 };
    $('stat-all').textContent = grouped.format(s.total);
    $('stat-draft').textContent = grouped.format(s.draft);
    $('stat-evaluated').textContent = grouped.format(s.evaluated);
    $('stat-production').textContent = grouped.format(s.production);
    $('stat-rejected').textContent = grouped.format(s.rejected);
  }

  // Shows the filters as they are: the highlighted card, the selects, the toggle and the account chip.
  function renderFilters() {
    document.querySelectorAll('.stat').forEach((b) =>
      b.classList.toggle('active', b.getAttribute('data-filter') === filter.status));
    $('status-filter').value = filter.status;
    $('sort').value = filter.sort;
    const mine = $('mine-btn');
    mine.classList.toggle('ghost', !filter.mine);
    mine.setAttribute('aria-pressed', String(filter.mine));
    const chip = $('owner-chip');
    chip.hidden = !filter.owner;
    chip.textContent = 'Models of ' + filter.owner + ' ✕';
    chip.title = 'Show everyone\'s models again';
  }

  function renderPager() {
    $('page-size').value = String(filter.size);
    $('pager').hidden = total === 0 || models.length === 0;
    if ($('pager').hidden) return;
    const pages = pageCount();
    const first = filter.page * filter.size + 1;
    const last = first + models.length - 1;
    $('pager-info').textContent = 'Showing ' + grouped.format(first) + '–' + grouped.format(last) + ' of ' +
      grouped.format(total) + (isFiltered() ? ' matching' : '') + (total === 1 ? ' model' : ' models');
    $('page-now').textContent = 'Page ' + grouped.format(filter.page + 1) + ' of ' + grouped.format(pages);
    $('pager-pages').hidden = pages === 1;
    $('page-first').disabled = filter.page === 0;
    $('page-prev').disabled = filter.page === 0;
    $('page-next').disabled = filter.page >= pages - 1;
    $('page-last').disabled = filter.page >= pages - 1;
  }

  /* ---------- export ---------- */

  // A cell that starts with = + - or @ would run as a formula when the file is opened in a spreadsheet,
  // and model names are typed by users, so such a cell gets a leading apostrophe.
  function csvCell(value) {
    let text = isNone(value) ? '' : String(value);
    if (/^[=+\-@\t\r]/.test(text)) text = "'" + text;
    return '"' + text.replace(/"/g, '""') + '"';
  }

  function modelsCsv(list) {
    const columns = [
      ['Key', (m) => m.businessKey], ['Name', (m) => m.name], ['Version', (m) => m.version],
      ['Status', (m) => m.status], ['Accuracy %', (m) => (isNone(m.accuracy) ? '' : Number((m.accuracy * 100).toFixed(2)))],
      ['Precision %', (m) => (isNone(m.precision) ? '' : Number((m.precision * 100).toFixed(2)))],
      ['Recall %', (m) => (isNone(m.recall) ? '' : Number((m.recall * 100).toFixed(2)))],
      ['F1 %', (m) => (isNone(m.f1) ? '' : Number((m.f1 * 100).toFixed(2)))],
      ['Latency ms', (m) => m.latencyMs], ['Algorithm', (m) => m.algorithm], ['Framework', (m) => m.framework],
      ['Owner', (m) => m.owner], ['Registered', (m) => m.createdAt], ['Updated', (m) => m.updatedAt],
      ['Decision note', (m) => m.decisionNote], ['Description', (m) => m.description]
    ];
    const lines = [columns.map(([title]) => csvCell(title)).join(',')];
    list.forEach((m) => lines.push(columns.map(([, pick]) => csvCell(pick(m))).join(',')));
    return lines.join('\r\n') + '\r\n';
  }

  // The file holds every model that matches the filters, not just the page on screen. The server gives at
  // most 500 models at a time, so the file is put together from as many answers as it takes.
  async function exportModels() {
    if (total === 0) {
      say('Nothing to export: no model matches the filters.', 'err');
      return;
    }
    const rows = [];
    let cut = false;
    for (let page = 0; rows.length < total; page++) {
      if (rows.length >= MAX_EXPORT) {
        cut = true;
        break;
      }
      const r = await call('GET', MODELS + '?' + listParams(page, MAX_PAGE));
      if (r.status !== 200 || !Array.isArray(r.data)) {
        if (r.status !== 401) sayError(r);
        return;
      }
      if (r.data.length === 0) break;
      rows.push(...r.data);
    }
    // The BOM makes Excel read the file as UTF-8, so names in any language stay readable.
    const file = new Blob(['\ufeff' + modelsCsv(rows)], { type: 'text/csv;charset=utf-8' });
    const link = h('a');
    link.href = URL.createObjectURL(file);
    link.download = 'models-' + new Date().toISOString().slice(0, 10) + '.csv';
    document.body.append(link);
    link.click();
    link.remove();
    window.setTimeout(() => URL.revokeObjectURL(link.href), 1000);
    toast('Exported ' + grouped.format(rows.length) + (rows.length === 1 ? ' model' : ' models') +
      (cut ? ' (the file stops at ' + grouped.format(MAX_EXPORT) + ')' : '') + '.', cut ? 'err' : 'ok');
  }

  /* ---------- accounts (admin) ---------- */

  async function loadUsers() {
    if (users !== null) {
      renderUsers();
      return;
    }
    await reloadUsers();
  }

  async function reloadUsers() {
    const r = await call('GET', USERS);
    if (r.status === 200 && Array.isArray(r.data)) {
      users = r.data;
      renderUsers();
    } else if (r.status !== 401) {
      sayError(r);
    }
  }

  async function showModelsOf(username) {
    resetFilters();
    filter.owner = username;
    showPage('models');
    await refreshList();
  }

  function renderUsers() {
    const list = users || [];
    $('users-count').textContent = list.length + (list.length === 1 ? ' account' : ' accounts');
    const body = $('users-body');
    body.replaceChildren();
    list.forEach((u) => {
      const tr = h('tr');

      const name = h('td');
      name.append(h('strong', '', u.username));
      if (session && u.username.toLowerCase() === session.name.toLowerCase()) name.append(h('span', 'pill m-ver', 'you'));

      const role = h('td');
      role.append(h('span', 'pill ' + (u.role === 'ADMIN' ? 'senior' : 'junior'), u.role));

      const joined = h('td', 'hide-sm time', formatDate(u.createdAt));

      const owned = h('td');
      if (u.models > 0) {
        const open = h('button', 'link-btn', String(u.models));
        open.type = 'button';
        open.title = 'Show the models of ' + u.username;
        open.addEventListener('click', () => showModelsOf(u.username));
        owned.append(open);
      } else {
        owned.append(h('span', 'muted', '0'));
      }

      const steps = h('td', 'hide-sm', String(u.steps));

      const last = h('td', 'time', u.lastActiveAt ? ago(u.lastActiveAt) : 'never');
      if (u.lastActiveAt) last.title = formatDate(u.lastActiveAt);

      tr.append(name, role, joined, owned, steps, last);
      body.append(tr);
    });
  }

  function renderModels() {
    renderFilters();
    renderStats();
    const none = models.length === 0;
    $('models-empty').hidden = !none || isFiltered();
    $('models-nomatch').hidden = !none || !isFiltered();
    $('models-table').hidden = none;

    const body = $('models-body');
    body.replaceChildren();
    models.forEach((m) => body.append(modelRow(m)));
    renderPager();
  }

  function modelRow(m) {
    const tr = h('tr');

    const name = h('td');
    const open = h('button', 'link-btn', m.name);
    open.type = 'button';
    open.addEventListener('click', () => openDetail(m.id));
    const version = h('span', 'pill m-ver', 'v' + m.version);
    const first = h('span');
    first.append(open, version);
    name.append(first, h('span', 'm-key', m.businessKey));

    const status = h('td');
    status.append(badge(m.status));

    const accuracy = h('td');
    accuracy.append(meter(m.accuracy));

    const algorithm = h('td', 'hide-sm');
    algorithm.append(h('span', '', m.algorithm || '—'));
    if (m.framework) algorithm.append(h('span', 'cell-sub', m.framework));

    const owner = h('td', 'hide-sm', m.owner || '—');

    const updated = h('td', 'hide-sm time', ago(m.updatedAt));
    updated.title = formatDate(m.updatedAt);

    const actions = h('td', 'col-actions');
    const box = h('div', 'actions');
    if (m.status === 'DRAFT') {
      const evaluate = h('button', 'btn ghost small', 'Evaluate');
      evaluate.type = 'button';
      evaluate.addEventListener('click', guarded(() => evaluateModel(m.id)));
      box.append(evaluate);
    }
    const details = h('button', 'btn ghost small', 'Details');
    details.type = 'button';
    details.addEventListener('click', () => openDetail(m.id));
    box.append(details);
    actions.append(box);

    tr.append(name, status, accuracy, algorithm, owner, updated, actions);
    return tr;
  }

  // Each load carries a number. When answers come back in another order than they were asked for (a quick
  // typist, a slow network), only the answer to the newest question is shown.
  let listTicket = 0;
  let statsTicket = 0;
  let reviewTicket = 0;

  async function loadModels() {
    const ticket = ++listTicket;
    const r = await call('GET', MODELS + '?' + listParams(filter.page, filter.size));
    if (ticket !== listTicket) return;
    if (r.status === 200 && Array.isArray(r.data)) {
      total = r.total !== undefined ? r.total : r.data.length;
      if (filter.page > pageCount() - 1) { // the page is gone, for example its last model was deleted
        filter.page = pageCount() - 1;
        await loadModels();
        return;
      }
      models = r.data;
      remember(models);
      renderModels();
    } else if (r.status !== 401) {
      sayError(r);
    }
  }

  async function loadStats() {
    const ticket = ++statsTicket;
    const owner = scopeOwner();
    const r = await call('GET', MODELS + '/stats' + (owner ? '?owner=' + encodeURIComponent(owner) : ''));
    if (ticket !== statsTicket) return;
    if (r.status === 200 && r.data) {
      stats = r.data;
      renderStats();
    } else if (r.status !== 401) {
      sayError(r);
    }
  }

  async function loadReview() {
    if (!isAdmin()) return;
    const ticket = ++reviewTicket;
    const r = await call('GET', MODELS + '?status=EVALUATED&sort=WAITING&page=0&size=' + Math.min(reviewShown, MAX_PAGE));
    if (ticket !== reviewTicket) return;
    if (r.status === 200 && Array.isArray(r.data)) {
      reviewQueue = r.data;
      reviewTotal = r.total !== undefined ? r.total : r.data.length;
      remember(reviewQueue);
      renderReview();
    } else if (r.status !== 401) {
      sayError(r);
    }
  }

  function refreshList() {
    return Promise.all([loadModels(), loadStats()]);
  }

  function refreshAll() {
    return Promise.all([loadModels(), loadStats(), loadReview()]);
  }

  async function goToPage(page) {
    filter.page = Math.max(0, Math.min(page, pageCount() - 1));
    await loadModels();
    $('models-card').scrollIntoView({ block: 'start' });
  }

  async function upsert(model) {
    const before = known.get(model.id);
    known.set(model.id, model);
    // Same row as before: keep the screen as it is, so what the user typed is not lost.
    if (before && before.status === model.status && before.updatedAt === model.updatedAt) return;
    activity = null; // the feed and the account counts are out of date now,
    users = null;    // both are loaded again when they are shown
    if (selectedId === model.id) refreshOpenDetail();
    await refreshAll();
  }

  async function resync(id) {
    const r = await call('GET', modelPath(id));
    if (r.status === 200 && r.data) await upsert(r.data);
  }

  /* ---------- review queue ---------- */

  // The server sorts the queue, longest wait first; the page shows the first few and asks for more on request.
  function renderReview() {
    $('review-count').textContent = grouped.format(reviewTotal);
    $('review-count').hidden = reviewTotal === 0;
    $('review-empty').hidden = reviewTotal > 0;

    const list = $('review-list');
    list.replaceChildren();
    reviewQueue.forEach((m) => list.append(reviewCard(m)));

    const more = reviewTotal > reviewQueue.length;
    $('review-foot').hidden = !more;
    $('review-more').hidden = reviewQueue.length >= MAX_PAGE;
    $('review-shown').textContent = 'Showing ' + grouped.format(reviewQueue.length) + ' of ' +
      grouped.format(reviewTotal) + ' waiting';
  }

  function reviewCard(m) {
    const card = h('article', 'card rcard');

    const head = h('div', 'rcard-head');
    const title = h('div');
    const open = h('button', 'link-btn rcard-title', m.name);
    open.type = 'button';
    open.addEventListener('click', () => openDetail(m.id));
    title.append(open, h('span', 'pill m-ver', 'v' + m.version), h('span', 'm-key', m.businessKey));
    const waited = h('span', 'time', 'waiting ' + ago(m.updatedAt).replace(' ago', ''));
    waited.title = 'Evaluated ' + formatDate(m.updatedAt);
    head.append(title, waited);
    card.append(head);

    if (m.description) card.append(h('p', 'rcard-desc', m.description));

    const chips = h('div', 'chips');
    chips.append(
      chip('Accuracy', percent(m.accuracy), ruleState(m.accuracy, meetsAccuracy)),
      chip('Precision', percent(m.precision)),
      chip('Recall', percent(m.recall)),
      chip('F1', percent(m.f1), ruleState(m.f1, meetsF1)),
      chip('Latency', millis(m.latencyMs), ruleState(m.latencyMs, meetsLatency)));
    const who = [m.algorithm, m.framework].filter(Boolean).join(' · ');
    if (who) chips.append(chip('Model', who));
    chips.append(chip('Owner', m.owner || '—'));
    card.append(chips, ruleLine(m));

    const actions = h('div', 'rcard-actions');
    actions.append(promoteBox(m), rejectBox(m));
    card.append(actions);
    return card;
  }

  /* ---------- register ---------- */

  const createMetrics = metricInputs('c-');
  $('create-metrics').append(createMetrics.node);

  let editingId = null; // set while the form changes a draft instead of registering a model

  function openCreate(prefill) {
    $('create-form').reset();
    editingId = null;
    $('create-h').textContent = 'Register a model';
    $('create-btn').textContent = 'Register';
    $('key').disabled = false;
    $('key').value = newBusinessKey();
    $('version').value = '1.0.0';
    if (prefill) {
      $('name').value = prefill.name;
      $('version').value = prefill.version;
      $('algorithm').value = prefill.algorithm || '';
      $('framework').value = prefill.framework || '';
      $('description').value = prefill.description || '';
    }
    clearDialogAlerts();
    $('create-dialog').showModal();
    $('name').focus();
  }

  // The same form, filled with a draft. The key stays as it is: it is the model's number for good.
  function openEdit(m) {
    $('detail-dialog').close();
    $('create-form').reset();
    editingId = m.id;
    $('create-h').textContent = 'Edit draft';
    $('create-btn').textContent = 'Save changes';
    $('key').value = m.businessKey;
    $('key').disabled = true;
    $('name').value = m.name;
    $('version').value = m.version;
    $('algorithm').value = m.algorithm || '';
    $('framework').value = m.framework || '';
    $('description').value = m.description || '';
    createMetrics.set(m);
    clearDialogAlerts();
    $('create-dialog').showModal();
    $('name').focus();
  }

  async function saveDraft(id) {
    // A field left empty is cleared on the server, so the form is the whole truth about the draft.
    const r = await call('PUT', modelPath(id), Object.assign({
      name: $('name').value,
      version: $('version').value,
      algorithm: $('algorithm').value,
      framework: $('framework').value,
      description: $('description').value
    }, createMetrics.read()));
    if (r.status === 200 && r.data) {
      await upsert(r.data);
      toast('Draft "' + r.data.name + '" saved.', 'ok');
      $('create-dialog').close(); // closing it opens the details again
      return;
    }
    sayError(r);
    if (r.status === 404) await removeModel(id);
    else await resync(id);
  }

  async function onCreate(event) {
    event.preventDefault();
    clearDialogAlerts();
    if (editingId) {
      await saveDraft(editingId);
      return;
    }
    const r = await call('POST', MODELS, Object.assign({
      businessKey: $('key').value,
      name: $('name').value,
      version: $('version').value,
      algorithm: $('algorithm').value,
      framework: $('framework').value,
      description: $('description').value
    }, createMetrics.read()));
    if (r.status === 201 && r.data) {
      $('create-dialog').close();
      filter.page = 0; // the new model is on the first page when the list is newest first
      await upsert(r.data);
      toast('Model "' + r.data.name + '" registered as a draft.', 'ok');
      return;
    }
    sayError(r);
  }

  function startNewVersion(m) {
    $('detail-dialog').close();
    openCreate({
      name: m.name,
      version: nextVersion(m.version),
      algorithm: m.algorithm,
      framework: m.framework,
      description: m.description
    });
  }

  /* ---------- details ---------- */

  function fact(label, value) {
    const box = h('div');
    box.append(h('dt', '', label), h('dd', '', value || '—'));
    return box;
  }

  async function openDetail(id) {
    let m = known.get(id);
    const remembered = m !== undefined;
    if (!remembered) {
      // A link in the activity feed or on the accounts page can point at a model that is not on this page.
      const r = await call('GET', modelPath(id));
      if (r.status === 404) {
        toast('That model no longer exists.', 'err');
        return;
      }
      if (r.status !== 200 || !r.data) {
        if (r.status !== 401) sayError(r);
        return;
      }
      m = r.data;
      known.set(id, m);
    }
    selectedId = id;
    clearDialogAlerts();
    renderDetail(m);
    const dialog = $('detail-dialog');
    if (!dialog.open) dialog.showModal();
    loadHistory(id);
    if (remembered) checkIsCurrent(id);
  }

  // What the page remembers can be old, so the model is read again and a newer version replaces it.
  async function checkIsCurrent(id) {
    const r = await call('GET', modelPath(id));
    if (r.status === 200 && r.data) {
      await upsert(r.data);
    } else if (r.status === 404) {
      await removeModel(id);
      toast('That model no longer exists.', 'err');
    }
  }

  function refreshOpenDetail() {
    const m = known.get(selectedId);
    if (!m || !$('detail-dialog').open) return;
    renderDetail(m);
    loadHistory(m.id);
  }

  function renderStepper(status) {
    const rejected = status === 'REJECTED';
    const at = STEP_ORDER.indexOf(status);
    document.querySelectorAll('#d-stepper li').forEach((li) => {
      const step = li.getAttribute('data-step');
      const i = STEP_ORDER.indexOf(step);
      if (rejected) {
        const last = step === 'PRODUCTION';
        li.textContent = last ? 'Rejected' : STATUS_LABEL[step];
        li.className = last ? 'rejected' : 'done';
        return;
      }
      li.textContent = STATUS_LABEL[step];
      li.className = i < at ? 'done' : i === at ? 'current' : '';
    });
  }

  function renderDetail(m) {
    $('d-title').textContent = m.name;
    $('d-key').textContent = m.businessKey;
    renderStepper(m.status);

    const desc = $('d-desc');
    desc.textContent = m.description || 'No description yet.';
    desc.className = 'desc' + (m.description ? '' : ' empty-desc');

    $('d-facts').replaceChildren(
      fact('Status', STATUS_LABEL[m.status] || m.status),
      fact('Accuracy', percent(m.accuracy)),
      fact('Precision', percent(m.precision)),
      fact('Recall', percent(m.recall)),
      fact('F1', percent(m.f1)),
      fact('Latency', millis(m.latencyMs)),
      fact('Algorithm', m.algorithm),
      fact('Framework', m.framework),
      fact('Version', m.version),
      fact('Owner', m.owner),
      fact('Registered', formatDate(m.createdAt)),
      fact('Last change', formatDate(m.updatedAt)));

    renderActions(m);
  }

  function renderActions(m) {
    const box = $('d-actions');
    box.replaceChildren();
    box.hidden = false;

    if (m.status === 'DRAFT') {
      box.append(h('p', 'muted', 'Not evaluated yet. Add the measured values if you have them.'));
      const metrics = metricInputs('e-');
      const evaluate = h('button', 'btn', 'Evaluate');
      evaluate.type = 'button';
      evaluate.addEventListener('click', guarded(() => evaluateModel(m.id, metrics.read())));
      box.append(metrics.node, evaluate);
      box.append(canChange(m)
        ? draftTools(m)
        : h('p', 'muted draft-note', 'Only the owner or the admin can edit or delete this draft.'));
    } else if (m.status === 'EVALUATED' && isAdmin()) {
      box.append(h('p', 'muted', ruleText() + ' Reject needs a reason and cannot be undone.'));
      box.append(ruleLine(m), promoteBox(m), rejectBox(m));
    } else if (m.status === 'EVALUATED') {
      box.append(h('p', 'muted', 'Evaluated. Only the admin can promote or reject this model.'));
    } else if (m.status === 'PRODUCTION') {
      box.append(h('p', 'muted', 'This model is in production.'));
    } else if (m.status === 'REJECTED') {
      box.append(h('p', '', 'Rejected: ' + (m.decisionNote || 'no reason was given') + '.'));
      box.append(h('p', 'muted', 'A rejected model is final. Improve it and register a new version.'));
      const again = h('button', 'btn', 'Register a new version');
      again.type = 'button';
      again.addEventListener('click', () => startNewVersion(m));
      box.append(again);
    } else {
      box.hidden = true;
    }
  }

  // Same rule as the server: the owner and the admin may change a draft, nobody else.
  function canChange(m) {
    return isAdmin() || (!!session && !!m.owner && m.owner.toLowerCase() === session.name.toLowerCase());
  }

  function draftTools(m) {
    const box = h('div', 'draft-tools');
    const edit = h('button', 'btn ghost small', 'Edit details');
    edit.type = 'button';
    edit.addEventListener('click', () => openEdit(m));
    const remove = h('button', 'btn ghost small warn', 'Delete draft');
    remove.type = 'button';
    remove.addEventListener('click', () => askToDelete(box, m));
    box.append(edit, remove);
    return box;
  }

  // Two steps in the page itself, so one stray click cannot remove a model.
  function askToDelete(box, m) {
    const before = [...box.childNodes];
    const yes = h('button', 'btn danger small', 'Yes, delete');
    yes.type = 'button';
    yes.addEventListener('click', guarded(() => deleteDraft(m.id)));
    const keep = h('button', 'btn ghost small', 'Keep it');
    keep.type = 'button';
    keep.addEventListener('click', () => box.replaceChildren(...before));
    box.replaceChildren(
      h('span', 'draft-ask', 'Delete "' + m.name + '"? Its history goes with it and this cannot be undone.'),
      yes, keep);
    keep.focus();
  }

  async function removeModel(id) {
    known.delete(id);
    activity = null; // the feed and the account counts lose this model's steps
    users = null;
    if (selectedId === id) $('detail-dialog').close();
    await refreshAll();
  }

  async function deleteDraft(id) {
    const r = await call('DELETE', modelPath(id));
    if (r.status === 204 || r.status === 404) {
      await removeModel(id);
      toast(r.status === 204 ? 'Draft deleted.' : 'That model was already gone.', r.status === 204 ? 'ok' : 'err');
      return;
    }
    sayError(r);
    await resync(id);
  }

  const EVENT_TITLE = {
    REGISTERED: 'Registered',
    EVALUATED: 'Evaluated',
    PROMOTED: 'Promoted to production',
    REJECTED: 'Rejected'
  };

  async function loadHistory(id) {
    const list = $('d-timeline');
    const r = await call('GET', modelPath(id, '/events'));
    if (selectedId !== id) return;
    list.replaceChildren();
    if (r.status !== 200 || !Array.isArray(r.data)) {
      list.append(h('li', 'muted', 'History could not be loaded.'));
      return;
    }
    r.data.forEach((e) => {
      const li = h('li', e.type === 'REJECTED' ? 'bad' : '');
      li.append(h('span', 'tl-title', EVENT_TITLE[e.type] || e.type));
      let who = 'by ' + e.actor;
      if (!isNone(e.accuracy)) who += ' · accuracy ' + percent(e.accuracy);
      li.append(h('span', 'tl-sub', who));
      if (e.note) li.append(h('span', 'tl-note', e.note));
      li.append(h('span', 'tl-sub', formatDate(e.at)));
      list.append(li);
    });
  }

  /* ---------- lifecycle actions ---------- */

  async function evaluateModel(id, metrics) {
    const hasMetrics = metrics && Object.keys(metrics).length > 0;
    const r = await call('POST', modelPath(id, '/evaluate'), hasMetrics ? metrics : undefined);
    if (r.status === 200 && r.data) {
      await upsert(r.data);
      say('Model evaluated.', 'ok');
      return;
    }
    sayError(r);
    await resync(id);
  }

  async function promoteModel(id, accuracyPercent) {
    if (Number.isNaN(accuracyPercent)) {
      say('Enter the measured accuracy first.', 'err');
      return;
    }
    const r = await call('POST', modelPath(id, '/promote'), {
      accuracy: Number((accuracyPercent / 100).toFixed(4))
    });
    if (r.status === 200 && r.data) {
      await upsert(r.data);
      say('Model is in production.', 'ok');
      return;
    }
    sayError(r);
    await resync(id);
  }

  async function rejectModel(id, reason) {
    if (!reason.trim()) {
      say('Write the reason for rejecting first.', 'err');
      return;
    }
    const r = await call('POST', modelPath(id, '/reject'), { reason });
    if (r.status === 200 && r.data) {
      await upsert(r.data);
      say('Model rejected.', 'ok');
      return;
    }
    sayError(r);
    await resync(id);
  }

  /* ---------- catalog ---------- */

  const compact = new Intl.NumberFormat(undefined, { notation: 'compact', maximumFractionDigits: 1 });
  const MAX_COMPARE = 3;
  const CATALOG_PAGE = 24;

  const CATALOG_SORTS = {
    downloads: (a, b) => b.downloads - a.downloads,
    likes: (a, b) => b.likes - a.likes,
    recent: (a, b) => new Date(b.lastModified) - new Date(a.lastModified),
    largest: (a, b) => (b.parameters ?? -1) - (a.parameters ?? -1),
    smallest: (a, b) => (a.parameters ?? Infinity) - (b.parameters ?? Infinity)
  };

  function taskLabel(task) {
    if (!task) return 'Other';
    const text = task.replace(/-/g, ' ');
    return text.charAt(0).toUpperCase() + text.slice(1);
  }

  function countBy(items, pick) {
    const counts = new Map();
    items.forEach((item) => {
      const key = pick(item);
      if (key) counts.set(key, (counts.get(key) || 0) + 1);
    });
    return counts;
  }

  function fillSelect(select, firstLabel, counts, labelOf) {
    const keep = select.value;
    select.replaceChildren();
    const first = h('option', '', firstLabel);
    first.value = '';
    select.append(first);
    [...counts.entries()]
      .sort((a, b) => b[1] - a[1] || String(a[0]).localeCompare(String(b[0])))
      .forEach(([key, n]) => {
        const option = h('option', '', labelOf(key) + ' (' + n + ')');
        option.value = key;
        select.append(option);
      });
    select.value = keep;
  }

  async function loadCatalog() {
    const r = await call('GET', CATALOG);
    if (r.status === 200 && Array.isArray(r.data)) {
      catalog = r.data;
      fillSelect($('cat-task'), 'All tasks', countBy(catalog, (m) => m.task), taskLabel);
      fillSelect($('cat-library'), 'All libraries', countBy(catalog, (m) => m.library), (k) => k);
      fillSelect($('cat-license'), 'All licenses', countBy(catalog, (m) => m.license), (k) => k);
      renderCatalog();
    } else if (r.status !== 401) {
      sayError(r);
    }
  }

  function visibleCatalog() {
    const q = cat.query.trim().toLowerCase();
    return (catalog || [])
      .filter((m) => {
        if (cat.task && m.task !== cat.task) return false;
        if (cat.library && m.library !== cat.library) return false;
        if (cat.license && m.license !== cat.license) return false;
        if (!q) return true;
        return [m.id, m.name, m.author, m.task, ...m.tags].some((t) => t && t.toLowerCase().includes(q));
      })
      .sort(CATALOG_SORTS[cat.sort]);
  }

  function renderCatalog() {
    const all = visibleCatalog();
    const shown = all.slice(0, cat.shown);
    $('cat-count').textContent = catalog === null ? '' :
      'Showing ' + shown.length + ' of ' + all.length + ' models';
    $('cat-empty').hidden = catalog === null || all.length > 0;
    $('cat-more').hidden = shown.length >= all.length;
    const grid = $('cat-grid');
    grid.replaceChildren();
    shown.forEach((m) => grid.append(catalogCard(m)));
  }

  function catalogCard(m) {
    const card = h('article', 'card ccard');

    const open = h('button', 'link-btn ccard-name', m.name);
    open.type = 'button';
    open.addEventListener('click', () => openCatalogDetail(m.id));
    const top = h('div', 'ccard-top');
    top.append(open, h('span', 'ccard-author', m.author));
    card.append(top, h('span', 'task-pill', taskLabel(m.task)));

    const stats = h('div', 'chips');
    stats.append(chip('Downloads', compact.format(m.downloads)), chip('Likes', compact.format(m.likes)));
    if (m.parameters) stats.append(chip('Params', compact.format(m.parameters)));
    stats.append(chip('License', m.license || 'unknown'));
    card.append(stats);

    const actions = h('div', 'ccard-actions');
    const details = h('button', 'btn ghost small', 'Details');
    details.type = 'button';
    details.addEventListener('click', () => openCatalogDetail(m.id));
    const picked = compared.includes(m.id);
    const compare = h('button', 'btn small ' + (picked ? '' : 'ghost'), picked ? 'Remove from compare' : 'Compare');
    compare.type = 'button';
    compare.setAttribute('aria-pressed', String(picked));
    compare.addEventListener('click', () => toggleCompare(m.id));
    actions.append(details, compare);
    card.append(actions);
    return card;
  }

  function huggingFaceUrl(id) {
    return 'https://huggingface.co/' + id.split('/').map(encodeURIComponent).join('/');
  }

  function openCatalogDetail(id) {
    const m = (catalog || []).find((x) => x.id === id);
    if (!m) return;
    $('cd-title').textContent = m.name;
    $('cd-author').textContent = m.id;
    $('cd-task').textContent = taskLabel(m.task);
    $('cd-facts').replaceChildren(
      fact('Downloads', m.downloads.toLocaleString()),
      fact('Likes', m.likes.toLocaleString()),
      fact('Parameters', m.parameters ? m.parameters.toLocaleString() : null),
      fact('Library', m.library),
      fact('License', m.license),
      fact('Gated (access request)', m.gated ? 'Yes' : 'No'),
      fact('Created', formatDate(m.createdAt)),
      fact('Last updated', formatDate(m.lastModified)));

    const tags = $('cd-tags');
    tags.replaceChildren();
    if (m.tags.length === 0) tags.append(h('span', 'muted', 'No tags.'));
    m.tags.forEach((t) => tags.append(h('span', 'chip', t)));

    const actions = $('cd-actions');
    actions.replaceChildren();
    actions.append(h('p', 'muted',
      'Check the license before you use this model. Registering it only adds a draft to your registry.'));
    const register = h('button', 'btn', 'Register in my registry');
    register.type = 'button';
    register.addEventListener('click', () => registerFromCatalog(m));
    const link = h('a', 'btn ghost', 'Open on Hugging Face');
    link.href = huggingFaceUrl(m.id);
    link.target = '_blank';
    link.rel = 'noopener noreferrer';
    actions.append(register, link);
    $('catalog-dialog').showModal();
  }

  function registerFromCatalog(m) {
    $('catalog-dialog').close();
    showPage('models');
    openCreate({
      name: m.name.slice(0, 120),
      version: '1.0.0',
      algorithm: taskLabel(m.task),
      framework: m.library || '',
      description: 'Based on ' + m.id + ' from the Hugging Face Hub (license: ' + (m.license || 'unknown') +
        '). Task: ' + taskLabel(m.task) + '.'
    });
  }

  function toggleCompare(id) {
    const i = compared.indexOf(id);
    if (i >= 0) {
      compared.splice(i, 1);
    } else if (compared.length >= MAX_COMPARE) {
      toast('You can compare up to ' + MAX_COMPARE + ' models at a time.', 'err');
      return;
    } else {
      compared.push(id);
    }
    renderCatalog();
    renderCompareBar();
  }

  function renderCompareBar() {
    const n = compared.length;
    $('compare-bar').hidden = n === 0 || currentPage !== 'catalog';
    $('compare-text').textContent = n + ' selected' + (n < 2 ? ' · pick at least two' : '');
    $('compare-open').disabled = n < 2;
  }

  function openCompare() {
    const picked = compared.map((id) => (catalog || []).find((m) => m.id === id)).filter(Boolean);
    if (picked.length < 2) return;
    const table = $('cmp-table');
    table.replaceChildren();

    const head = h('tr');
    head.append(h('th', '', ''));
    picked.forEach((m) => {
      const th = h('th');
      th.append(h('span', 'cmp-name', m.name), h('span', 'm-key', m.author));
      head.append(th);
    });
    const thead = h('thead');
    thead.append(head);

    const rows = [
      ['Task', (m) => taskLabel(m.task), null],
      ['Library', (m) => m.library || '—', null],
      ['License', (m) => m.license || 'unknown', null],
      ['Parameters', (m) => m.parameters ? compact.format(m.parameters) : '—', null],
      ['Downloads', (m) => compact.format(m.downloads), (m) => m.downloads],
      ['Likes', (m) => compact.format(m.likes), (m) => m.likes],
      ['Last updated', (m) => formatDate(m.lastModified), null],
      ['Gated', (m) => m.gated ? 'Yes' : 'No', null]
    ];
    const body = h('tbody');
    rows.forEach(([label, show, rank]) => {
      const tr = h('tr');
      tr.append(h('th', 'cmp-label', label));
      const best = rank ? Math.max(...picked.map(rank)) : null;
      picked.forEach((m) => tr.append(h('td', rank && rank(m) === best ? 'best' : '', show(m))));
      body.append(tr);
    });
    table.append(thead, body);
    $('compare-dialog').showModal();
  }

  /* ---------- activity ---------- */

  async function loadActivity() {
    if (activity !== null) {
      renderActivity();
      return;
    }
    const r = await call('GET', ACTIVITY);
    if (r.status === 200 && Array.isArray(r.data)) {
      activity = r.data;
      renderActivity();
    } else if (r.status !== 401) {
      sayError(r);
    }
  }

  const ACTIVITY_VERB = {
    REGISTERED: 'registered',
    EVALUATED: 'evaluated',
    PROMOTED: 'promoted to production',
    REJECTED: 'rejected'
  };

  function renderActivity() {
    const items = (activity || []).filter((e) => !actFilter.type || e.type === actFilter.type);
    $('act-empty').hidden = activity === null || items.length > 0;
    $('act-note').hidden = activity === null || activity.length < 500;
    const feed = $('act-feed');
    feed.replaceChildren();
    items.forEach((e) => {
      const li = h('li', 'feed-item ' + e.type.toLowerCase());
      const line = h('div', 'feed-line');
      line.append(h('strong', '', e.actor), document.createTextNode(' ' + (ACTIVITY_VERB[e.type] || e.type) + ' '));
      const open = h('button', 'link-btn', e.modelName);
      open.type = 'button';
      open.addEventListener('click', () => openDetail(e.modelId));
      line.append(open, h('span', 'pill m-ver', 'v' + e.version));
      li.append(line);
      if (e.note) li.append(h('span', 'tl-note', e.note));
      const meta = [e.businessKey];
      if (!isNone(e.accuracy)) meta.push('accuracy ' + percent(e.accuracy));
      const when = h('span', 'tl-sub', meta.join(' · ') + ' · ' + ago(e.at));
      when.title = formatDate(e.at);
      li.append(when);
      feed.append(li);
    });
  }

  /* ---------- overview ---------- */

  function kpi(value, label, hint) {
    const box = h('div', 'kpi');
    box.append(h('span', 'kpi-n', value), h('span', 'kpi-l', label));
    if (hint) box.append(h('span', 'kpi-h', hint));
    return box;
  }

  function barList(container, entries, empty) {
    container.replaceChildren();
    if (entries.length === 0) {
      container.append(h('p', 'muted', empty));
      return;
    }
    const max = Math.max(...entries.map((e) => e.value), 0) || 1;
    entries.forEach((e) => {
      const row = h('div', 'hbar');
      const track = h('span', 'hbar-track');
      const fill = h('span', 'hbar-fill ' + (e.kind || ''));
      fill.style.width = Math.max(2, (e.value / max) * 100) + '%';
      track.append(fill);
      row.append(h('span', 'hbar-label', e.label), track, h('span', 'hbar-n', e.text));
      container.append(row);
    });
  }

  async function loadOverview() {
    if (overview !== null) renderOverview(); // the numbers already on screen stay until the new ones arrive
    // The server counts the days, so it has to know where the viewer's day begins.
    const offset = -new Date().getTimezoneOffset();
    const r = await call('GET', OVERVIEW + '?offsetMinutes=' + offset);
    if (r.status === 200 && r.data) {
      overview = r.data;
      renderOverview();
    } else if (r.status !== 401) {
      sayError(r);
    }
  }

  function renderOverview() {
    if (overview === null) return;
    const c = overview.counts;
    const decided = c.production + c.rejected;

    $('kpis').replaceChildren(
      kpi(grouped.format(c.total), 'Models'),
      kpi(grouped.format(c.production), 'In production'),
      kpi(grouped.format(c.evaluated), 'Waiting for a decision'),
      kpi(decided ? Math.round((c.rejected / decided) * 100) + '%' : '—', 'Rejection rate',
        decided ? grouped.format(c.rejected) + ' of ' + grouped.format(decided) + ' decided' : 'nothing decided yet'),
      kpi(percent(overview.averageProductionAccuracy), 'Average accuracy', 'models in production'));

    // status bar
    const box = $('ov-status');
    box.replaceChildren();
    if (c.total === 0) {
      box.append(h('p', 'muted', 'No models yet.'));
    } else {
      const stack = h('div', 'stack');
      const legend = h('ul', 'legend');
      [['DRAFT', c.draft], ['EVALUATED', c.evaluated], ['PRODUCTION', c.production], ['REJECTED', c.rejected]]
        .forEach(([status, n]) => {
          if (n === 0) return;
          const seg = h('span', 'seg ' + status.toLowerCase());
          seg.style.width = (n / c.total) * 100 + '%';
          seg.title = STATUS_LABEL[status] + ': ' + grouped.format(n);
          stack.append(seg);
          const li = h('li');
          li.append(badge(status), h('strong', '', grouped.format(n)));
          legend.append(li);
        });
      box.append(stack, legend);
    }

    const counted = (list) => list.map((e) => ({ label: e.label, value: e.count, text: grouped.format(e.count) }));
    const ranked = (list, kind) => list.map((e) => ({
      label: e.name + ' v' + e.version, value: e.value, text: percent(e.value), kind
    }));
    barList($('ov-framework'), counted(overview.frameworks), 'No models yet.');
    barList($('ov-algorithm'), counted(overview.algorithms), 'No models yet.');
    barList($('ov-f1'), ranked(overview.bestByF1), 'No model has an F1 value yet.');
    barList($('ov-prod'), ranked(overview.productionByAccuracy, 'good'), 'Nothing is in production yet.');

    renderDays();
  }

  // 2026-12-06, in the viewer's own calendar: the same key the server uses for a day.
  function dayKey(date) {
    return date.getFullYear() + '-' + String(date.getMonth() + 1).padStart(2, '0') + '-' +
      String(date.getDate()).padStart(2, '0');
  }

  function renderDays() {
    const box = $('ov-days');
    box.replaceChildren();
    const steps = new Map(((overview && overview.stepsPerDay) || []).map((e) => [e.day, e.steps]));
    const days = [];
    for (let i = 13; i >= 0; i--) {
      const d = new Date();
      d.setHours(0, 0, 0, 0);
      d.setDate(d.getDate() - i);
      days.push({ day: d, n: steps.get(dayKey(d)) || 0 });
    }
    const max = Math.max(...days.map((d) => d.n), 1);
    days.forEach((d) => {
      const col = h('div', 'col');
      const bar = h('span', 'col-bar');
      bar.style.height = Math.max(d.n ? 6 : 2, (d.n / max) * 100) + '%';
      col.title = d.day.toLocaleDateString() + ': ' + d.n;
      col.append(h('span', 'col-n', d.n ? String(d.n) : ''), bar, h('span', 'col-d', String(d.day.getDate())));
      box.append(col);
    });
  }

  /* ---------- wiring ---------- */

  function guarded(fn) {
    return async (event) => {
      const buttons = document.querySelectorAll('button');
      buttons.forEach((b) => { b.disabled = true; });
      try {
        await fn(event);
      } finally {
        document.querySelectorAll('button').forEach((b) => { b.disabled = false; });
        renderPager();      // the buttons that have to stay off (the first page has no "Previous")
        renderCompareBar(); // are switched off again
      }
    };
  }

  function setStatusFilter(status) {
    filter.status = status;
    filter.page = 0;
    renderFilters();
    return loadModels();
  }

  // Looking at another person's models, or back at everyone's, changes the counts as well.
  function setOwnerScope(mine, owner) {
    filter.mine = mine;
    filter.owner = owner;
    filter.page = 0;
    renderFilters();
    return refreshList();
  }

  $('login-form').addEventListener('submit', guarded(onLogin));
  $('register-form').addEventListener('submit', guarded(onRegister));
  document.querySelectorAll('[data-tab]').forEach((b) =>
    b.addEventListener('click', () => showTab(b.getAttribute('data-tab'))));
  $('logout-btn').addEventListener('click', onLogout);
  document.querySelectorAll('.nav-tab').forEach((b) =>
    b.addEventListener('click', () => showPage(b.getAttribute('data-page'))));

  $('new-btn').addEventListener('click', () => openCreate());
  $('create-form').addEventListener('submit', guarded(onCreate));
  $('refresh-btn').addEventListener('click', guarded(() => refreshAll()));
  $('export-btn').addEventListener('click', guarded(exportModels));
  $('mine-btn').addEventListener('click', () => setOwnerScope(!filter.mine, ''));
  $('owner-chip').addEventListener('click', () => setOwnerScope(false, ''));
  $('users-refresh-btn').addEventListener('click', guarded(() => reloadUsers()));
  $('review-refresh-btn').addEventListener('click', guarded(() => loadReview()));
  $('review-more').addEventListener('click', guarded(() => {
    reviewShown += REVIEW_STEP;
    return loadReview();
  }));

  $('cat-search').addEventListener('input', (event) => { cat.query = event.target.value; cat.shown = CATALOG_PAGE; renderCatalog(); });
  [['cat-task', 'task'], ['cat-library', 'library'], ['cat-license', 'license'], ['cat-sort', 'sort']].forEach(([id, key]) =>
    $(id).addEventListener('change', (event) => { cat[key] = event.target.value; cat.shown = CATALOG_PAGE; renderCatalog(); }));
  $('cat-more').addEventListener('click', () => { cat.shown += CATALOG_PAGE; renderCatalog(); });
  $('compare-open').addEventListener('click', openCompare);
  $('compare-clear').addEventListener('click', () => { compared.length = 0; renderCatalog(); renderCompareBar(); });

  $('act-type').addEventListener('change', (event) => { actFilter.type = event.target.value; renderActivity(); });
  $('act-refresh-btn').addEventListener('click', guarded(async () => { activity = null; await loadActivity(); }));

  // The server does the searching, so it is asked once the typing pauses, not after every key.
  $('search').addEventListener('input', (event) => {
    filter.query = event.target.value;
    window.clearTimeout(searchTimer);
    searchTimer = window.setTimeout(() => {
      filter.page = 0;
      loadModels();
    }, SEARCH_DELAY_MS);
  });
  $('status-filter').addEventListener('change', (event) => setStatusFilter(event.target.value));
  $('sort').addEventListener('change', (event) => {
    filter.sort = event.target.value;
    filter.page = 0;
    loadModels();
  });
  $('page-size').addEventListener('change', (event) => {
    filter.size = Number(event.target.value);
    filter.page = 0;
    loadModels();
  });
  $('page-first').addEventListener('click', () => goToPage(0));
  $('page-prev').addEventListener('click', () => goToPage(filter.page - 1));
  $('page-next').addEventListener('click', () => goToPage(filter.page + 1));
  $('page-last').addEventListener('click', () => goToPage(pageCount() - 1));
  document.querySelectorAll('.stat').forEach((b) =>
    b.addEventListener('click', () => {
      const wanted = b.getAttribute('data-filter');
      setStatusFilter(filter.status === wanted ? 'ALL' : wanted);
    }));

  document.querySelectorAll('dialog').forEach((dialog) => {
    dialog.addEventListener('click', (event) => { if (event.target === dialog) dialog.close(); });
    dialog.querySelectorAll('[data-close]').forEach((b) => b.addEventListener('click', () => dialog.close()));
  });
  $('detail-dialog').addEventListener('close', () => { selectedId = null; });
  // Leaving the edit form, saved or not, goes back to the model it was about.
  $('create-dialog').addEventListener('close', () => {
    const id = editingId;
    editingId = null;
    $('key').disabled = false;
    if (id && known.has(id)) openDetail(id);
  });

  showView('home');
})();

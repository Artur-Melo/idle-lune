// Idle Lune - shim da bridge do Hub (codigo proprio do Idle Lune, MIT).
// Reproduz o subconjunto de chrome.storage/runtime/tabs usado pela extensao PokeIdle Hub
// v1.0.5 (autora: joaovitorbogo; porte autorizado em 26/12/2026) por cima do protocolo
// JSON da bridge nativa (WebMessageListener "IdleLuneHub" ou fallback "IdleLuneHubFallback").
// Roda no frame principal: no bundle das telas PokeIdle e no cockpit.html.
// Nao expoe resolvedor de URL de recursos da extensao (injecao de scripts e feita pelo bundle nativo).
(function () {
  'use strict';
  if (window.__ilHubShim && window.__ilHubShim.ready) return;

  var role = window.__ilHubRole === 'cockpit' ? 'cockpit' : 'pane';
  var token = null;
  try {
    if (typeof window.__ilHubToken === 'string' && window.__ilHubToken) token = window.__ilHubToken;
  } catch (e) {}
  try { delete window.__ilHubToken; } catch (e) {
    try { window.__ilHubToken = undefined; } catch (e2) {}
  }

  var transport = 'none';
  if (window.IdleLuneHub && typeof window.IdleLuneHub.postMessage === 'function') {
    transport = 'webmessage';
  } else if (window.IdleLuneHubFallback && typeof window.IdleLuneHubFallback.post === 'function' && token) {
    transport = 'jsinterface';
  } else {
    try { console.error('[IdleLune Hub] bridge ausente'); } catch (e) {}
  }

  function warn(msg, err) {
    try {
      if (err !== undefined) console.warn('[IdleLune Hub] ' + msg, err);
      else console.warn('[IdleLune Hub] ' + msg);
    } catch (e) {}
  }

  // ---------------- protocolo ----------------
  var nextId = 1;
  var pending = Object.create(null);
  var selectedPane = 0;
  var paneListeners = [];

  function settle(entry, reply) {
    if (!entry) return;
    if (reply && reply.ok) {
      entry.resolve(reply.result === undefined ? null : reply.result);
    } else {
      warn((entry.op || '?') + ': ' + ((reply && reply.error) || 'erro desconhecido'));
      entry.resolve(null);
    }
  }

  function req(op, payload) {
    return new Promise(function (resolve) {
      try {
        var id = nextId++;
        var request = {};
        if (payload && typeof payload === 'object') {
          for (var k in payload) {
            if (Object.prototype.hasOwnProperty.call(payload, k)) request[k] = payload[k];
          }
        }
        request.id = id;
        request.op = op;
        if (role === 'cockpit') request.pane = selectedPane;

        if (transport === 'none') {
          resolve(null);
          return;
        }
        var json;
        try {
          json = JSON.stringify(request);
        } catch (e) {
          warn(op + ': requisicao nao serializavel', e);
          resolve(null);
          return;
        }
        if (transport === 'webmessage') {
          pending[id] = { resolve: resolve, op: op };
          try {
            window.IdleLuneHub.postMessage(json);
          } catch (e) {
            delete pending[id];
            warn(op + ': falha ao enviar', e);
            resolve(null);
          }
          return;
        }
        // Fallback addJavascriptInterface: chamada sincrona que devolve o JSON de reply.
        var raw = null;
        try {
          raw = window.IdleLuneHubFallback.post(token, json);
        } catch (e) {
          warn(op + ': falha no fallback', e);
          resolve(null);
          return;
        }
        var reply = null;
        try {
          reply = typeof raw === 'string' ? JSON.parse(raw) : raw;
        } catch (e) {
          warn(op + ': resposta invalida', e);
          resolve(null);
          return;
        }
        settle({ resolve: resolve, op: op }, reply);
      } catch (e) {
        warn('req', e);
        resolve(null);
      }
    });
  }

  function receiveReply(jsonString) {
    var reply;
    try {
      reply = typeof jsonString === 'string' ? JSON.parse(jsonString) : jsonString;
    } catch (e) {
      return;
    }
    if (!reply || typeof reply !== 'object') return;
    var id = reply.id;
    if (id === null || id === undefined || !pending[id]) return;
    var entry = pending[id];
    delete pending[id];
    settle(entry, reply);
  }

  // ---------------- eventos (onChanged / onMessage) ----------------
  var storageListeners = [];
  var runtimeListeners = [];

  function dispatchStorage(changes) {
    var list = storageListeners.slice();
    for (var i = 0; i < list.length; i++) {
      try {
        list[i](changes, 'local');
      } catch (e) {
        try { console.error('[IdleLune Hub] onChanged:', e); } catch (e2) {}
      }
    }
  }

  function dispatchRaw(jsonString) {
    var env;
    try {
      env = typeof jsonString === 'string' ? JSON.parse(jsonString) : jsonString;
    } catch (e) {
      return;
    }
    if (!env || typeof env !== 'object' || env.type !== 'storage') return;
    var pane = env.pane;
    if (role === 'cockpit' && pane !== null && pane !== undefined && Number(pane) !== selectedPane) {
      return;
    }
    dispatchStorage(env.changes || {});
  }

  function dispatchRuntimeMessage(message) {
    var list = runtimeListeners.slice();
    var sender = { id: 'idle-lune-hub', tab: selectedPane, url: '' };
    var response = null;
    for (var i = 0; i < list.length; i++) {
      try {
        var ret = list[i](message, sender, function (resp) { response = resp; });
        if (response !== null && response !== undefined) break;
        if (ret !== undefined && ret !== true) {
          response = ret;
          break;
        }
      } catch (e) {
        try { console.error('[IdleLune Hub] onMessage:', e); } catch (e2) {}
      }
    }
    return response === undefined ? null : response;
  }

  function dispatchRawRuntimeMessage(jsonString) {
    var message;
    try {
      message = typeof jsonString === 'string' ? JSON.parse(jsonString) : jsonString;
    } catch (e) {
      return null;
    }
    if (!message || typeof message !== 'object') return null;
    return dispatchRuntimeMessage(message);
  }

  // ---------------- agendador (requestAnimationFrame do standby) ----------------
  var tasks = new Map();
  var nextTaskId = 1;
  var rafScheduled = false;

  function now() {
    try {
      if (typeof performance !== 'undefined' && performance && typeof performance.now === 'function') {
        return performance.now();
      }
    } catch (e) {}
    return Date.now();
  }

  function normalizeDelay(ms) {
    ms = Number(ms);
    if (!isFinite(ms) || ms < 1) ms = 1;
    return ms;
  }

  function scheduleTick() {
    if (rafScheduled || tasks.size === 0) return;
    rafScheduled = true;
    try {
      if (typeof requestAnimationFrame === 'function') {
        requestAnimationFrame(tick);
      } else {
        setTimeout(function () { rafScheduled = false; tick(); }, 16);
      }
    } catch (e) {
      rafScheduled = false;
    }
  }

  function tick() {
    rafScheduled = false;
    if (tasks.size === 0) return;
    var t = now();
    var due = [];
    tasks.forEach(function (task) {
      if (t >= task.next) due.push(task);
    });
    for (var i = 0; i < due.length; i++) {
      var task = due[i];
      if (task.cancelled || !tasks.has(task.id)) continue;
      if (task.interval > 0) {
        task.next = t + task.interval;
      } else {
        task.cancelled = true;
        tasks.delete(task.id);
      }
      try {
        task.fn();
      } catch (e) {
        try { console.error('[IdleLune Hub] tarefa agendada:', e); } catch (e2) {}
      }
    }
    if (tasks.size > 0) scheduleTick();
  }

  function addTask(ms, fn, repeat) {
    if (typeof fn !== 'function') return 0;
    var delay = normalizeDelay(ms);
    var id = nextTaskId++;
    tasks.set(id, {
      id: id,
      next: now() + delay,
      interval: repeat ? delay : 0,
      fn: fn,
      cancelled: false
    });
    scheduleTick();
    return id;
  }

  function every(ms, fn) { return addTask(ms, fn, true); }
  function after(ms, fn) { return addTask(ms, fn, false); }
  function cancel(id) {
    var task = tasks.get(id);
    if (task) {
      task.cancelled = true;
      tasks.delete(id);
    }
  }

  function onPaneChanged(fn) {
    if (typeof fn !== 'function') return function () {};
    paneListeners.push(fn);
    return function () {
      var idx = paneListeners.indexOf(fn);
      if (idx >= 0) paneListeners.splice(idx, 1);
    };
  }

  function setPane(i) {
    var n = Number(i);
    if (!isFinite(n)) return selectedPane;
    n = Math.floor(n);
    if (n < 0 || n > 255) return selectedPane;
    if (n === selectedPane) return selectedPane;
    selectedPane = n;
    var list = paneListeners.slice();
    for (var j = 0; j < list.length; j++) {
      try { list[j](selectedPane); } catch (e) {
        try { console.error('[IdleLune Hub] onPaneChanged:', e); } catch (e2) {}
      }
    }
    return selectedPane;
  }

  // ---------------- chrome.storage / runtime / tabs ----------------
  function safeCb(cb, arg) {
    if (typeof cb !== 'function') return;
    try { cb(arg); } catch (e) {
      try { console.error('[IdleLune Hub] callback:', e); } catch (e2) {}
    }
  }

  function hasListener(list, fn) {
    return typeof fn === 'function' && list.indexOf(fn) >= 0;
  }

  function addListenerTo(list, fn) {
    if (typeof fn === 'function' && list.indexOf(fn) < 0) list.push(fn);
  }

  function removeListenerFrom(list, fn) {
    var idx = list.indexOf(fn);
    if (idx >= 0) list.splice(idx, 1);
  }

  var local = {
    get: function (keys, cb) {
      if (typeof keys === 'function') {
        cb = keys;
        keys = null;
      }
      var payload = {};
      if (keys !== null && keys !== undefined) {
        if (typeof keys === 'object' && !Array.isArray(keys)) payload.defaults = keys;
        else payload.keys = keys;
      }
      return req('storage.get', payload).then(function (res) {
        var out = res && typeof res === 'object' ? res : {};
        safeCb(cb, out);
        return out;
      });
    },
    set: function (items, cb) {
      return req('storage.set', { items: items && typeof items === 'object' ? items : {} }).then(function () {
        safeCb(cb);
        return undefined;
      });
    },
    remove: function (keys, cb) {
      return req('storage.remove', { keys: keys === undefined ? null : keys }).then(function () {
        safeCb(cb);
        return undefined;
      });
    },
    clear: function (cb) {
      return req('storage.clear', {}).then(function () {
        safeCb(cb);
        return undefined;
      });
    }
  };

  var chromeObj = window.chrome = window.chrome || {};
  var storage = chromeObj.storage = chromeObj.storage || {};
  storage.local = local;
  var onChanged = storage.onChanged = storage.onChanged || {};
  onChanged.addListener = function (fn) { addListenerTo(storageListeners, fn); };
  onChanged.removeListener = function (fn) { removeListenerFrom(storageListeners, fn); };
  onChanged.hasListener = function (fn) { return hasListener(storageListeners, fn); };

  var runtime = chromeObj.runtime = chromeObj.runtime || {};
  runtime.id = 'idle-lune-hub';
  runtime.sendMessage = function (message, cb) {
    return req('runtime.sendMessage', { message: message && typeof message === 'object' ? message : {} })
      .then(function (res) {
        safeCb(cb, res);
        return res;
      });
  };
  var onMessage = runtime.onMessage = runtime.onMessage || {};
  onMessage.addListener = function (fn) { addListenerTo(runtimeListeners, fn); };
  onMessage.removeListener = function (fn) { removeListenerFrom(runtimeListeners, fn); };
  onMessage.hasListener = function (fn) { return hasListener(runtimeListeners, fn); };

  var tabs = chromeObj.tabs = chromeObj.tabs || {};
  tabs.query = function (query, cb) {
    if (typeof query === 'function') {
      cb = query;
      query = {};
    }
    return req('tabs.query', { query: query && typeof query === 'object' ? query : {} })
      .then(function (res) {
        safeCb(cb, res);
        return res;
      });
  };
  tabs.sendMessage = function (tabId, message, cb) {
    return req('tabs.sendMessage', {
      tabId: tabId,
      message: message && typeof message === 'object' ? message : {}
    }).then(function (res) {
      safeCb(cb, res);
      return res;
    });
  };

  // ---------------- API publica ----------------
  var hub = window.__ilHub = window.__ilHub || {};
  hub.req = req;
  hub.op = req;
  hub.receiveReply = receiveReply;
  hub.dispatchRaw = dispatchRaw;
  hub.dispatchStorage = dispatchStorage;
  hub.dispatchRuntimeMessage = dispatchRuntimeMessage;
  hub.dispatchRawRuntimeMessage = dispatchRawRuntimeMessage;
  hub.setPane = setPane;
  hub.onPaneChanged = onPaneChanged;
  hub.every = every;
  hub.after = after;
  hub.cancel = cancel;
  hub.saveTextFile = function (filename, content) {
    return req('cockpit.saveTextFile', {
      filename: String(filename == null ? '' : filename),
      content: String(content == null ? '' : content)
    }).then(function (res) {
      return res && res.path ? res.path : null;
    });
  };
  // Aviso compacto do Sniper/Extensao no app (pilula nativa no rodape, sem bloquear toques).
  hub.notify = function (title, message, kind) {
    try {
      return req('ui.notify', {
        title: String(title == null ? '' : title),
        message: String(message == null ? '' : message),
        kind: String(kind == null ? '' : kind)
      }).then(function (res) {
        return Boolean(res && res.shown);
      }).catch(function () {
        return false;
      });
    } catch (e) {
      return null;
    }
  };
  try {
    Object.defineProperty(hub, 'selectedPane', {
      enumerable: true,
      get: function () { return selectedPane; }
    });
  } catch (e) {
    hub.selectedPane = 0;
  }

  // Respostas da bridge WebMessageListener: o objeto injetado pelo WebView entrega cada
  // replyProxy.postMessage como evento "message" (event.data = JSON de resposta).
  if (transport === 'webmessage') {
    function onBridgeMessage(ev) {
      try {
        receiveReply(ev ? ev.data : null);
      } catch (e) {
        warn('resposta da bridge', e);
      }
    }
    try {
      if (window.IdleLuneHub && typeof window.IdleLuneHub.addEventListener === 'function') {
        window.IdleLuneHub.addEventListener('message', onBridgeMessage);
      } else if (window.IdleLuneHub) {
        window.IdleLuneHub.onmessage = onBridgeMessage;
      }
    } catch (e) {
      warn('falha ao registrar respostas da bridge', e);
    }
  }

  window.__ilHubEvery = every;
  window.__ilHubAfter = after;
  window.__ilHubCancel = cancel;
  window.__ilHubShim = { ready: true, transport: transport, role: role };
})();

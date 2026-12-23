// Idle Lune - controle de quadros e espera das telas (injetado antes de cada pagina de jogo).
//
// (1) Tela ativa: requestAnimationFrame limitado a 30 quadros por segundo (bateria/CPU).
// (2) Telas em espera (as que nao estao na frente): o vsync nao entrega quadros, entao o
//     loop do jogo e tocado por um timer a 2 quadros por segundo; durante a espera a pagina
//     continua se achando visivel e com foco (para nao pausar/desconectar), eventos de
//     pausa/foco sao bloqueados, AudioContexts ficam suspensos e midias ficam mudas.
//
// Controle sem recarregar a pagina: window.__ilStandby(true|false).
(function () {
  'use strict';
  if (window.__idleLuneStandby) return;
  window.__idleLuneStandby = true;

  var FRAME_MS = 1000 / 30;      // teto de 30 fps na tela ativa
  var STANDBY_STEP_MS = 500;     // passo do loop durante a espera (2 Hz)
  var TICK_MS = 100;
  var QUIET_MS = 300;            // sem vsync nativo por este tempo => timer assume

  var standby = false;
  try {
    standby = document.visibilityState === 'hidden';
  } catch (e) {}

  // ---------- visibilidade e foco ----------
  function fakeVisibility(prop, standbyValue) {
    var nativeGetter = null;
    for (var target = document; target && !nativeGetter; target = Object.getPrototypeOf(target)) {
      var desc = Object.getOwnPropertyDescriptor(target, prop);
      if (desc && typeof desc.get === 'function') nativeGetter = desc.get;
    }
    try {
      Object.defineProperty(document, prop, {
        configurable: true,
        get: function () {
          return standby ? standbyValue : (nativeGetter ? nativeGetter.call(document) : undefined);
        }
      });
    } catch (e) {}
  }
  fakeVisibility('hidden', false);
  fakeVisibility('webkitHidden', false);
  fakeVisibility('visibilityState', 'visible');

  var WAKE_MARK = '__idleLuneWake';
  ['visibilitychange', 'webkitvisibilitychange', 'pagehide', 'freeze', 'blur'].forEach(function (type) {
    var blocker = function (ev) {
      if (standby && !ev[WAKE_MARK]) {
        try { ev.stopImmediatePropagation(); } catch (e) {}
      }
    };
    try { window.addEventListener(type, blocker, true); } catch (e) {}
    try { document.addEventListener(type, blocker, true); } catch (e) {}
  });

  var nativeHasFocus = document.hasFocus ? document.hasFocus.bind(document) : null;
  if (nativeHasFocus) {
    try {
      document.hasFocus = function () {
        return standby ? true : nativeHasFocus();
      };
    } catch (e) {}
  }

  function fireWakeEvent(target, type) {
    try {
      var ev = new Event(type);
      ev[WAKE_MARK] = true;
      target.dispatchEvent(ev);
    } catch (e) {}
  }

  function announceWake() {
    if (standby) return;
    try {
      if (document.visibilityState !== 'visible') return;
    } catch (e) {}
    fireWakeEvent(document, 'visibilitychange');
    ['focus', 'resize', 'pageshow'].forEach(function (type) {
      fireWakeEvent(window, type);
    });
  }

  // ---------- audio: contextos suspensos e midias mudas na espera ----------
  var audioContexts = [];
  ['AudioContext', 'webkitAudioContext'].forEach(function (name) {
    var NativeCtor = window[name];
    if (typeof NativeCtor !== 'function') return;
    function ManagedAudioContext() {
      var ctx = Reflect.construct(NativeCtor, Array.prototype.slice.call(arguments), NativeCtor);
      audioContexts.push(ctx);
      if (standby) {
        try { ctx.suspend(); } catch (e) {}
      }
      return ctx;
    }
    ManagedAudioContext.prototype = NativeCtor.prototype;
    try { window[name] = ManagedAudioContext; } catch (e) {}
  });

  var MUTED_MARK = '__idleLunePrevMuted';
  function applyAudio() {
    audioContexts.forEach(function (ctx) {
      try {
        if (standby) ctx.suspend();
        else ctx.resume();
      } catch (e) {}
    });
    try {
      var media = document.querySelectorAll('audio,video');
      for (var i = 0; i < media.length; i++) {
        var m = media[i];
        if (standby) {
          if (m[MUTED_MARK] === undefined) m[MUTED_MARK] = m.muted;
          m.muted = true;
        } else if (m[MUTED_MARK] !== undefined) {
          m.muted = m[MUTED_MARK];
          delete m[MUTED_MARK];
        }
      }
    } catch (e) {}
  }

  // ---------- estado / API de controle ----------
  var nativeRaf = window.requestAnimationFrame ? window.requestAnimationFrame.bind(window) : null;
  var nativeCancel = window.cancelAnimationFrame ? window.cancelAnimationFrame.bind(window) : null;
  var lastNativeFrameAt = performance.now();

  function setStandby(on) {
    var was = standby;
    standby = !!on;
    applyAudio();
    if (!standby) lastNativeFrameAt = performance.now();
    if (was && !standby) {
      // Avisa o jogo (visivel, foco, tamanho) depois que a tela volta para a frente.
      setTimeout(announceWake, 50);
      setTimeout(announceWake, 600);
    }
  }
  window.__ilStandby = setStandby;

  if (!nativeRaf || !nativeCancel) return;

  // ---------- requestAnimationFrame: teto de 30 fps + bomba na espera ----------
  var nextFrameId = 1000000000;
  var pendingFrames = new Map();
  var lastDeliveredTs = -1e9;
  var lastStandbyStepAt = 0;
  var statFrames = 0;
  var statSince = performance.now();
  var lastStatTs = -1;

  window.requestAnimationFrame = function (callback) {
    var id = nextFrameId++;
    var done = false;
    var entry = { nativeId: 0, run: null };

    entry.run = function (ts) {
      if (done) return;
      done = true;
      pendingFrames.delete(id);
      if (ts !== lastStatTs) {
        lastStatTs = ts;
        statFrames++;
      }
      try { callback(ts); } catch (e) {}
    };

    function onNativeFrame(ts) {
      lastNativeFrameAt = performance.now();
      if (done) return;
      if (ts === lastDeliveredTs || ts - lastDeliveredTs >= FRAME_MS - 1) {
        lastDeliveredTs = ts;
        entry.run(ts);
      } else {
        entry.nativeId = nativeRaf(onNativeFrame);
      }
    }

    entry.nativeId = nativeRaf(onNativeFrame);
    pendingFrames.set(id, entry);
    return id;
  };

  window.cancelAnimationFrame = function (id) {
    var entry = pendingFrames.get(id);
    if (entry) {
      pendingFrames.delete(id);
      nativeCancel(entry.nativeId);
    } else {
      nativeCancel(id);
    }
  };

  // Em espera o Android nao entrega quadros: o timer toca os pendentes 2x por segundo.
  // Quando a Activity vai para segundo plano, o Chromium tambem congela timers JS apos ~60s;
  // expomos __ilPump para o Handler nativo do Android continuar tocando o loop.
  function pumpStandby() {
    if (!standby || pendingFrames.size === 0) return;
    var now = performance.now();
    if (now - lastNativeFrameAt < QUIET_MS) return;
    if (now - lastStandbyStepAt < STANDBY_STEP_MS) return;
    lastStandbyStepAt = now;
    var snapshot = Array.from(pendingFrames.values());
    snapshot.forEach(function (entry) {
      nativeCancel(entry.nativeId);
      entry.run(now);
    });
  }
  window.__ilPump = pumpStandby;
  setInterval(pumpStandby, TICK_MS);

  // Medidor de FPS entregue a pagina (usado pela aba Saude do Idle Lune).
  window.__ilTakeFps = function () {
    var now = performance.now();
    var elapsed = now - statSince;
    var frames = statFrames;
    statFrames = 0;
    statSince = now;
    if (elapsed <= 0) return 0;
    return Math.round((frames * 1000 / elapsed) * 10) / 10;
  };
})();

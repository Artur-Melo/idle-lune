// Idle Lune - controle de quadros, espera, pausa, audio e saude das telas.
// Injetado antes de cada pagina de jogo (document-start).
//
// (1) Tela ativa: requestAnimationFrame limitado pelo modo de desempenho (15/30/60 fps).
// (2) Telas em espera: o vsync nao entrega quadros; um timer/pump nativo toca o loop no
//     passo configurado (1/2/3 Hz). A pagina continua se achando visivel e com foco,
//     AudioContexts ficam suspensos e midias ficam mudas.
// (3) Pausada: nenhum quadro e entregue ate retomar; audio suspenso.
// (4) Mute geral: audio suspenso/mudo mesmo na tela ativa.
// API: __ilStandby(bool), __ilPause(bool), __ilMute(bool), __ilConfig({fps,stepMs}),
//      __ilPump(), __ilHealth(), __ilTakeFps().
(function () {
  'use strict';
  if (window.__idleLuneStandby) return;
  window.__idleLuneStandby = true;

  var config = { fps: 30, stepMs: 500 };
  var TICK_MS = 100;
  var QUIET_MS = 300;

  function applyConfig(c) {
    if (!c) return;
    if (typeof c.fps === 'number' && isFinite(c.fps)) {
      config.fps = Math.max(5, Math.min(120, Math.round(c.fps)));
    }
    if (typeof c.stepMs === 'number' && isFinite(c.stepMs)) {
      config.stepMs = Math.max(200, Math.min(5000, Math.round(c.stepMs)));
    }
  }
  applyConfig(window.__ilCfg);

  var standby = false;
  try {
    standby = document.visibilityState === 'hidden';
  } catch (e) {}
  var paused = false;
  var forcedMute = false;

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
    if (standby || paused) return;
    try {
      if (document.visibilityState !== 'visible') return;
    } catch (e) {}
    fireWakeEvent(document, 'visibilitychange');
    ['focus', 'resize', 'pageshow'].forEach(function (type) {
      fireWakeEvent(window, type);
    });
  }

  // ---------- audio: suspenso na espera/pausa/mute ----------
  var audioContexts = [];
  var suspendedByUs = new Set();

  function safeSuspend(ctx) {
    try {
      var p = ctx.suspend();
      if (p && typeof p.catch === 'function') p.catch(function () {});
    } catch (e) {}
  }
  function safeResume(ctx) {
    try {
      var p = ctx.resume();
      if (p && typeof p.catch === 'function') p.catch(function () {});
    } catch (e) {}
  }

  ['AudioContext', 'webkitAudioContext'].forEach(function (name) {
    var NativeCtor = window[name];
    if (typeof NativeCtor !== 'function') return;
    function ManagedAudioContext() {
      var ctx = Reflect.construct(NativeCtor, Array.prototype.slice.call(arguments), NativeCtor);
      audioContexts.push(ctx);
      if (standby || paused || forcedMute) {
        suspendedByUs.add(ctx);
        safeSuspend(ctx);
      }
      return ctx;
    }
    ManagedAudioContext.prototype = NativeCtor.prototype;
    try { window[name] = ManagedAudioContext; } catch (e) {}
  });

  var MUTED_MARK = '__idleLunePrevMuted';
  function audioShouldBeQuiet() {
    return standby || paused || forcedMute;
  }

  function applyAudio() {
    var quiet = audioShouldBeQuiet();
    for (var i = audioContexts.length - 1; i >= 0; i--) {
      var ctx = audioContexts[i];
      try {
        if (ctx.state === 'closed') {
          audioContexts.splice(i, 1);
          suspendedByUs.delete(ctx);
          continue;
        }
        if (quiet) {
          if (ctx.state === 'running') {
            suspendedByUs.add(ctx);
            safeSuspend(ctx);
          }
        } else if (suspendedByUs.has(ctx)) {
          suspendedByUs.delete(ctx);
          safeResume(ctx);
        }
      } catch (e) {}
    }
    try {
      var media = document.querySelectorAll('audio,video');
      for (var j = 0; j < media.length; j++) {
        var m = media[j];
        if (quiet) {
          if (m[MUTED_MARK] === undefined) m[MUTED_MARK] = m.muted;
          m.muted = true;
        } else if (m[MUTED_MARK] !== undefined) {
          m.muted = m[MUTED_MARK];
          delete m[MUTED_MARK];
        }
      }
    } catch (e) {}
  }

  // Midias criadas/executadas durante espera/pausa/mute ja nascem mudas.
  try {
    var nativePlay = HTMLMediaElement.prototype.play;
    if (typeof nativePlay === 'function') {
      HTMLMediaElement.prototype.play = function () {
        if (audioShouldBeQuiet()) {
          try {
            if (this[MUTED_MARK] === undefined) this[MUTED_MARK] = this.muted;
            this.muted = true;
          } catch (e) {}
        }
        return nativePlay.apply(this, arguments);
      };
    }
  } catch (e) {}

  // ---------- requestAnimationFrame: teto de fps + bomba na espera ----------
  var nativeRaf = window.requestAnimationFrame ? window.requestAnimationFrame.bind(window) : null;
  var nativeCancel = window.cancelAnimationFrame ? window.cancelAnimationFrame.bind(window) : null;
  var lastNativeFrameAt = performance.now();
  var lastStandbyStepAt = 0;
  var nextFrameId = 1000000000;
  var pendingFrames = new Map();
  var lastDeliveredTs = -1e9;
  var totalFrames = 0;
  var statFrames = 0;
  var statSince = performance.now();
  var lastStatTs = -1;

  if (nativeRaf && nativeCancel) {
    window.requestAnimationFrame = function (callback) {
      var id = nextFrameId++;
      var done = false;
      var entry = { nativeId: 0, run: null, nativeHandler: null };

      entry.run = function (ts) {
        if (done) return;
        done = true;
        pendingFrames.delete(id);
        totalFrames++;
        if (ts !== lastStatTs) {
          lastStatTs = ts;
          statFrames++;
        }
        try { callback(ts); } catch (e) {}
      };

      function onNativeFrame(ts) {
        if (done || paused) return;
        lastNativeFrameAt = performance.now();
        var frameMs = 1000 / config.fps;
        if (ts === lastDeliveredTs || ts - lastDeliveredTs >= frameMs - 1) {
          lastDeliveredTs = ts;
          entry.run(ts);
        } else {
          entry.nativeId = nativeRaf(onNativeFrame);
        }
      }

      entry.nativeHandler = onNativeFrame;
      if (!paused) entry.nativeId = nativeRaf(onNativeFrame);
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
  }

  function pumpStandby() {
    if (paused || !standby || pendingFrames.size === 0) return;
    var now = performance.now();
    if (now - lastNativeFrameAt < QUIET_MS) return;
    if (now - lastStandbyStepAt < config.stepMs) return;
    lastStandbyStepAt = now;
    var snapshot = Array.from(pendingFrames.values());
    snapshot.forEach(function (entry) {
      if (entry.done) return;
      if (nativeCancel) nativeCancel(entry.nativeId);
      entry.run(now);
    });
  }
  window.__ilPump = pumpStandby;
  if (nativeRaf) {
    try { setInterval(pumpStandby, TICK_MS); } catch (e) {}
  }

  // ---------- estado / API de controle ----------
  function setStandby(on) {
    var was = standby;
    standby = !!on;
    applyAudio();
    if (!standby) lastNativeFrameAt = performance.now();
    if (was && !standby) {
      setTimeout(announceWake, 50);
      setTimeout(announceWake, 600);
    }
  }

  function setPaused(on) {
    var was = paused;
    paused = !!on;
    applyAudio();
    if (!paused && was) {
      lastNativeFrameAt = performance.now();
      lastStandbyStepAt = 0;
      if (nativeRaf) {
        pendingFrames.forEach(function (entry) {
          if (!entry.done && entry.nativeHandler) {
            entry.nativeId = nativeRaf(entry.nativeHandler);
          }
        });
      }
      if (!standby) {
        setTimeout(announceWake, 50);
        setTimeout(announceWake, 600);
      }
    }
  }

  function setMute(on) {
    forcedMute = !!on;
    applyAudio();
  }

  window.__ilStandby = setStandby;
  window.__ilPause = setPaused;
  window.__ilMute = setMute;
  window.__ilConfig = applyConfig;

  // Saude compacta para o vigia nativo: quadros entregues, quadros pendentes,
  // em espera (0/1), pausada (0/1), mudo (0/1).
  window.__ilHealth = function () {
    return totalFrames + ',' + pendingFrames.size + ',' + (standby ? 1 : 0)
        + ',' + (paused ? 1 : 0) + ',' + (forcedMute ? 1 : 0);
  };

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

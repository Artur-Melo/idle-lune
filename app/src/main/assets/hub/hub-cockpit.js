// Idle Lune - seletor de tela do Cockpit (codigo proprio do Idle Lune, MIT).
// Insere um <select> no topo do Cockpit para escolher qual tela do jogo (bucket do HubStore)
// o Cockpit exibe. Roda depois do cockpit.js e usa a bridge do hub-shim.js.
(function () {
  'use strict';
  if (window.__ilHubRole !== 'cockpit' || !window.__ilHub) return;

  var PANE_KEYS = [
    'rotom_player_gold',
    'rotom_player_orbs',
    'rotom_player_diamonds',
    'rotom_player_vip',
    'rotom_my_listings',
    'rotom_sniper_logs',
    'passe_ultimo',
    'passe_proxima',
    'passe_status'
  ];

  function atualizarDados() {
    try {
      chrome.storage.local.get(null, function (res) {
        var r = res && typeof res === 'object' ? res : {};
        var changes = {};
        PANE_KEYS.forEach(function (k) {
          changes[k] = { oldValue: undefined, newValue: r[k] };
        });
        window.__ilHub.dispatchStorage(changes);
      });
    } catch (e) {
      try { console.error('[IdleLune Hub] cockpit dados:', e); } catch (e2) {}
    }
  }

  function init() {
    var grupo = document.querySelector('.brand-group');
    if (!grupo) return;

    var sel = document.createElement('select');
    sel.id = 'il-pane-select';
    sel.className = 'btn';
    sel.title = 'Tela do jogo exibida no Cockpit';
    sel.setAttribute('aria-label', 'Tela do jogo exibida no Cockpit');
    sel.style.cssText = 'height:24px;padding:0 8px;font-size:10px;margin-left:8px;'
      + 'border-radius:0px;background:#0f1a2e;color:#dbe7ff;'
      + 'border:1px solid rgba(143,178,255,.45);max-width:180px;cursor:pointer;';

    var titulo = grupo.querySelector('.brand-title');
    if (titulo && titulo.nextSibling) grupo.insertBefore(sel, titulo.nextSibling);
    else grupo.appendChild(sel);

    function aplicar(indice) {
      var idx = Number(indice);
      if (!isFinite(idx) || idx < 0) idx = 0;
      idx = Math.floor(idx);
      if (sel.value !== String(idx)) sel.value = String(idx);
      window.__ilHub.setPane(idx);
      atualizarDados();
    }

    function preencher(tabs, indicePreferido) {
      sel.innerHTML = '';
      var lista = Array.isArray(tabs) ? tabs.slice() : [];
      if (!lista.length) {
        var vazia = document.createElement('option');
        vazia.value = '0';
        vazia.textContent = 'Tela 1';
        sel.appendChild(vazia);
        aplicar(0);
        return;
      }
      lista.sort(function (a, b) { return Number(a.id) - Number(b.id); });
      var existe = false;
      lista.forEach(function (t) {
        var id = Number(t.id);
        if (!isFinite(id) || id < 0) return;
        var opt = document.createElement('option');
        opt.value = String(id);
        var nome = t.title ? String(t.title) : ('Tela ' + (id + 1));
        opt.textContent = 'Tela ' + (id + 1) + ' \u00b7 ' + nome;
        sel.appendChild(opt);
        if (id === Number(indicePreferido)) existe = true;
      });
      var idx = existe ? Number(indicePreferido) : Number(lista[0].id);
      if (!isFinite(idx)) idx = 0;
      sel.value = String(idx);
      aplicar(idx);
    }

    sel.addEventListener('change', function () {
      var idx = Number(sel.value);
      if (!isFinite(idx) || idx < 0) idx = 0;
      window.__ilHub.setPane(Math.floor(idx));
    });

    window.__ilHub.onPaneChanged(function (idx) {
      if (sel.value !== String(idx)) sel.value = String(idx);
      atualizarDados();
    });

    try {
      chrome.tabs.query({}, function (tabs) {
        var lista = Array.isArray(tabs) ? tabs : [];
        var ativo = null;
        for (var i = 0; i < lista.length; i++) {
          if (lista[i] && lista[i].active) {
            ativo = lista[i];
            break;
          }
        }
        var preferido = ativo ? Number(ativo.id) : (lista.length ? Number(lista[0].id) : 0);
        if (!isFinite(preferido) || preferido < 0) preferido = 0;
        preencher(lista, preferido);
      });
    } catch (e) {
      preencher([], 0);
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init, { once: true });
  } else {
    init();
  }
})();

// Porte Idle Lune (PokeIdle Hub v1.0.5, autor joaovitorbogo, porte autorizado em 26/12/2026).
// Adaptacao: inicio/parada dinamicos pelo toggle global hub_potencial (sem recarregar a tela).
(() => {
  'use strict';

  const CHAVE_CACHE = 'pip_cache_v1';
  const CHAVE_X = 'pip_x';
  const ESPERA_ENTRE_MS = 350;
  const ESPERA_MOVER_MS = 450;
  const LIMITE_ESPERA_MS = 4000;

  // chave do pokémon (p123…) -> { evo: [{nome, nota, ok}] }  ([] = já é evolução final)
  let cache = {};
  let ativo = false;
  let geracao = 0;
  let observer = null;
  let salvarTimer = null;
  let pausadoAte = 0;
  let rodando = false;
  let movendo = false;
  let X = 3.5;
  const falhou = new Map(); // chave -> quando tentar de novo (só nesta sessão)

  const esperar = (ms) => new Promise((r) => setTimeout(r, ms));
  const $ = (s, r = document) => r.querySelector(s);
  const aberto = (el) => el && !el.classList.contains('hidden');
  const algumModalAberto = () => aberto($('#ficha')) || aberto($('#calc'));
  const notaNum = (txt) => parseFloat(String(txt).replace(/\./g, '').replace(',', '.')) || 0;

  async function esperarPor(fn, limite = LIMITE_ESPERA_MS) {
    const fim = Date.now() + limite;
    while (Date.now() < fim) {
      const v = fn();
      if (v) return v;
      await esperar(40);
    }
    return null;
  }

  function salvarCache() {
    if (!ativo) return;
    clearTimeout(salvarTimer);
    salvarTimer = setTimeout(() => {
      if (!ativo) return;
      try { chrome.storage.local.set({ [CHAVE_CACHE]: cache }); } catch { /* extensão recarregada */ }
    }, 800);
  }

  const abaAtual = () => $('#eco-cofre .eco-abas')?.dataset.aba ?? null;
  const cards = () => [...document.querySelectorAll('#eco-cofre .eco-grade-pk .eco-pk[data-chave]')];
  const cardPorChave = (k) => cards().find((c) => c.dataset.chave === k) ?? null;

  // nota "de verdade" do pokémon: melhor evolução final, ou a atual se já é final
  function notaFinal(card) {
    const d = cache[card.dataset.chave];
    if (!d) return null;
    if (d.evo.length) return Math.max(...d.evo.map((e) => notaNum(e.nota)));
    const atual = card.querySelector('.eco-pk-nv .pk-selo-n')?.textContent;
    return atual ? notaNum(atual.replace(/^N\s*/, '')) : null;
  }

  // ---------- selo no card ----------
  function seloDe(card) {
    let selo = card.querySelector(':scope > .pip-pot');
    if (!selo) { selo = document.createElement('span'); card.appendChild(selo); }
    return selo;
  }

  function pintar(card) {
    const dados = cache[card.dataset.chave];
    if (!dados) {
      const selo = card.querySelector(':scope > .pip-pot');
      if (falhou.has(card.dataset.chave)) { selo?.remove(); return; }
      const s = selo ?? seloDe(card);
      s.className = 'pip-pot pend';
      s.textContent = '…';
      s.removeAttribute('title');
      return;
    }
    const selo = seloDe(card);
    if (!dados.evo.length) {
      selo.className = 'pip-pot fim';
      selo.textContent = 'final';
      selo.title = 'Já está na evolução final.';
      return;
    }
    const melhor = dados.evo.reduce((a, b) => (notaNum(b.nota) > notaNum(a.nota) ? b : a));
    selo.className = `pip-pot ${melhor.ok ? 'ok' : 'no'}`;
    selo.textContent = `→ ${melhor.nota}`;
    selo.title = dados.evo.map((e) => `${e.nome}: N= ${e.nota}${e.ok ? ' ✔ Mercado' : ''}`).join('\n');
  }

  // ---------- leitura via calculadora ----------
  async function fecharTudo() {
    for (let i = 0; i < 8 && algumModalAberto(); i++) {
      if (aberto($('#calc'))) $('#calc-fechar')?.click();
      else $('#ficha-fechar')?.click();
      await esperar(80);
    }
  }

  // 'ok' | 'sem-card' (sumiu/trocou de aba: tentar logo de novo) | 'sem-botao' (ficha abriu sem calculadora)
  async function calcular(chave) {
    const card = cardPorChave(chave);
    const abrir = card?.querySelector('.eco-pk-abrir');
    if (!abrir) return 'sem-card';
    document.documentElement.classList.add('pip-busy');
    try {
      abrir.click();
      const btn = await esperarPor(() => $('#fi-calc'), 2500);
      if (!btn) return aberto($('#ficha')) ? 'sem-botao' : 'sem-card';
      btn.click();
      const sec = await esperarPor(() => $('#calc-potencial'));
      if (!sec) return 'sem-botao';

      // sem cards depois do cálculo = já é evolução final
      const lido = await esperarPor(() => {
        const cs = sec.querySelectorAll('.calc-pot-card');
        if (!cs.length) return null;
        return [...cs].every((c) => c.querySelector('.calc-pot-card-nota b')) ? cs : null;
      }, 2000);

      cache[chave] = {
        evo: lido
          ? [...lido].map((c) => ({
              nome: c.querySelector('.calc-pot-card-nome')?.textContent.trim() ?? '?',
              nota: c.querySelector('.calc-pot-card-nota b')?.textContent.trim() ?? '?',
              ok: !!c.querySelector('.calc-potencial-mercado.ok'),
            }))
          : [],
      };
      salvarCache();
      return 'ok';
    } finally {
      await fecharTudo();
      await esperar(100);
      document.documentElement.classList.remove('pip-busy');
    }
  }

  function proximoPendente() {
    const agora = Date.now();
    return cards().find((c) => !cache[c.dataset.chave] && (falhou.get(c.dataset.chave) ?? 0) <= agora);
  }

  async function processarFila() {
    if (!ativo || rodando) return;
    const g = geracao;
    rodando = true;
    try {
      for (;;) {
        if (!ativo || g !== geracao) break;
        if (Date.now() < pausadoAte || algumModalAberto()) { await esperar(700); continue; }
        const alvo = proximoPendente();
        if (!alvo) break;
        const chave = alvo.dataset.chave;
        const r = await calcular(chave);
        if (!ativo || g !== geracao) break;
        if (r !== 'ok') falhou.set(chave, Date.now() + (r === 'sem-card' ? 3000 : 60000));
        else falhou.delete(chave);
        const atual = cardPorChave(chave);
        if (atual) pintar(atual);
        await esperar(ESPERA_ENTRE_MS);
      }
    } finally {
      if (g === geracao) rodando = false;
      atualizarBarra();
    }
  }

  // ---------- barra de mover em massa ----------
  let barra = null;
  let confirmando = null; // { tipo, timer }

  function criarBarra() {
    barra = document.createElement('div');
    barra.className = 'pip-barra';
    barra.innerHTML = `
      <span>Nota final</span>
      <input type="number" step="0.1" min="0" max="10" class="pip-x" aria-label="Nota X">
      <button type="button" class="pip-b-depot" title="Na Coleção: manda para o Depot quem tem nota final abaixo de X">Abaixo de X → Depot</button>
      <button type="button" class="pip-b-colecao" title="No Depot: manda para a Coleção quem tem nota final igual ou acima de X">X ou mais → Coleção</button>
      <span class="pip-msg"></span>`;
    const inp = $('.pip-x', barra);
    inp.value = X;
    inp.addEventListener('change', () => {
      const v = parseFloat(String(inp.value).replace(',', '.'));
      if (Number.isFinite(v)) {
        X = v;
        try { chrome.storage.local.set({ [CHAVE_X]: X }); } catch { /* extensão recarregada */ }
      }
      inp.value = X;
      cancelarConfirmacao();
      atualizarBarra();
    });
    $('.pip-b-depot', barra).addEventListener('click', () => acionar('depot'));
    $('.pip-b-colecao', barra).addEventListener('click', () => acionar('colecao'));
  }

  function garantirBarra() {
    if (!ativo) return;
    const abas = $('#eco-cofre .eco-abas');
    if (!abas) return;
    if (!barra) criarBarra();
    if (barra.previousElementSibling !== abas) abas.after(barra);
  }

  const msg = (t) => { if (barra) $('.pip-msg', barra).textContent = t; };

  // para 'depot': estamos na coleção, nota < X; para 'colecao': estamos no depot, nota >= X
  function candidatos(para) {
    const out = [];
    let semNota = 0;
    for (const c of cards()) {
      const n = notaFinal(c);
      if (n == null) { semNota++; continue; }
      if (para === 'depot' ? n < X : n >= X) out.push(c);
    }
    return { out, semNota };
  }

  function atualizarBarra() {
    if (!barra) return;
    const aba = abaAtual();
    barra.hidden = aba !== 'depot' && aba !== 'colecao';
    const bd = $('.pip-b-depot', barra);
    const bc = $('.pip-b-colecao', barra);
    bd.hidden = aba !== 'colecao';
    bc.hidden = aba !== 'depot';
    bd.disabled = bc.disabled = movendo;
    if (movendo || confirmando || barra.hidden) return;
    const { out, semNota } = candidatos(aba === 'colecao' ? 'depot' : 'colecao');
    msg(`${out.length} nesta página${semNota ? ` · ${semNota} ainda sem cálculo` : ''}`);
  }

  function cancelarConfirmacao() {
    if (!confirmando) return;
    clearTimeout(confirmando.timer);
    $(`.pip-b-${confirmando.tipo}`, barra)?.classList.remove('pip-conf');
    confirmando = null;
  }

  function acionar(para) {
    if (movendo) return;
    const botao = $(`.pip-b-${para}`, barra);
    if (!confirmando || confirmando.tipo !== para) {
      cancelarConfirmacao();
      const { out } = candidatos(para);
      if (!out.length) { msg('Nada para mover nesta página (ou ainda calculando).'); return; }
      botao.classList.add('pip-conf');
      msg(`Mover ${out.length}? Clique de novo para confirmar.`);
      confirmando = {
        tipo: para,
        timer: setTimeout(() => { cancelarConfirmacao(); atualizarBarra(); }, 5000),
      };
      return;
    }
    cancelarConfirmacao();
    moverEmMassa(para);
  }

  async function moverEmMassa(para) {
    movendo = true;
    const abaInicial = abaAtual();
    const tentados = new Set();
    let movidos = 0;
    let fim = null;
    atualizarBarra();
    try {
      for (let volta = 0; volta < 30 && !fim; volta++) {
        if (!ativo) break;
        // espera os cálculos pendentes terminarem para decidir com a nota certa
        await esperarPor(() => !ativo || (!rodando && !proximoPendente()), 120000);
        if (!ativo) break;
        const lista = candidatos(para).out.filter((c) => !tentados.has(c.dataset.chave));
        if (!lista.length) break;
        for (const c of lista) {
          if (!ativo) break;
          if (abaAtual() !== abaInicial) { fim = `Interrompido: aba trocada. ${movidos} movidos.`; break; }
          const chave = c.dataset.chave;
          tentados.add(chave);
          const bt = cardPorChave(chave)?.querySelector('.eco-pk-mover');
          if (!bt) continue;
          bt.click();
          movidos++;
          msg(`Movendo… ${movidos}`);
          await esperar(ESPERA_MOVER_MS);
        }
        await esperar(700); // o jogo repinta e puxa a próxima leva para a página
      }
      fim ??= `Pronto: ${movidos} movidos.`;
    } finally {
      movendo = false;
      atualizarBarra();
      if (fim) msg(fim);
    }
  }

  // ---------- observação ----------
  let varrerTimer = null;
  function varrer() {
    if (!ativo) return;
    clearTimeout(varrerTimer);
    varrerTimer = setTimeout(() => {
      if (!ativo) return;
      garantirBarra();
      for (const c of cards()) pintar(c);
      atualizarBarra();
      processarFila();
    }, 250);
  }

  function iniciarPotencial() {
    if (ativo) return;
    ativo = true;
    geracao++;
    const g = geracao;
    falhou.clear();
    chrome.storage.local.get([CHAVE_CACHE, CHAVE_X, 'hub_potencial'], (r) => {
      if (!ativo || g !== geracao) return;
      if (r?.hub_potencial === false) { ativo = false; return; } // desligado no hub
      cache = r?.[CHAVE_CACHE] ?? {};
      if (Number.isFinite(r?.[CHAVE_X])) X = r[CHAVE_X];
      try { observer?.disconnect(); } catch (e) {}
      observer = new MutationObserver((muts) => {
        if (!ativo) return;
        // ignora as mudanças que nós mesmos fazemos (selos e barra)
        const nosso = (n) => n.classList?.contains('pip-pot') || n.classList?.contains('pip-barra');
        const dentroDeNos = (el) => !!(el.closest?.('.pip-pot, .pip-barra') ?? el.parentElement?.closest('.pip-pot, .pip-barra'));
        const soNos = muts.every((m) => dentroDeNos(m.target)
          || [...m.addedNodes, ...m.removedNodes].every(nosso));
        if (!soNos) varrer();
      });
      observer.observe(document.body, { childList: true, subtree: true });
      varrer();
    });
  }

  function pararPotencial() {
    ativo = false;
    geracao++;
    try { observer?.disconnect(); } catch (e) {}
    observer = null;
    clearTimeout(varrerTimer);
    varrerTimer = null;
    clearTimeout(salvarTimer);
    salvarTimer = null;
    if (confirmando) clearTimeout(confirmando.timer);
    confirmando = null;
    barra?.remove();
    barra = null;
    document.querySelectorAll('.pip-pot').forEach((el) => el.remove());
    document.documentElement.classList.remove('pip-busy');
    rodando = false;
    movendo = false;
    pausadoAte = 0;
  }

  // se a pessoa mexe de verdade na página, dá espaço a ela
  document.addEventListener('pointerdown', (e) => {
    if (e.isTrusted) pausadoAte = Date.now() + 2000;
  }, true);

  chrome.storage.local.get({ hub_potencial: true }, (r) => {
    if (r?.hub_potencial !== false) iniciarPotencial();
  });
  chrome.storage.onChanged.addListener((ch) => {
    if (!ch.hub_potencial) return;
    if (ch.hub_potencial.newValue === false) pararPotencial();
    else iniciarPotencial();
  });
})();

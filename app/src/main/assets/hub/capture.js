// Porte Idle Lune (PokeIdle Hub v1.0.5, autor joaovitorbogo, porte autorizado em 26/12/2026).
// Adaptacao: agendamento e limpezas via __ilHubAfter/__ilHubCancel/__ilHubEvery.
const DEFAULTS = { enabled: false, intervalMs: 800 };
const COOLDOWN_SLOT_MS = 2200;   // tempo sem reclicar o mesmo slot (a bola ainda está no ar)
const BLOQUEIO_AVISO_MS = 6000;  // slot que o jogo disse que saiu do chão
const TEMPO_MINIMO_PCT = 4;      // abaixo disso o pokémon está sumindo
const AVISO_RE = /não está mais no chão|nao esta mais no chao|no longer on the ground|not on the ground/i;

let cfg = { ...DEFAULTS };
let timer = null;
let ultimoSlot = null;
let desaceleraAte = 0;
const ate = new Map(); // slot -> timestamp até quando fica de fora

function restante(btn) {
  const w = parseFloat(btn.querySelector('.caido-tempo i')?.style.width);
  return Number.isNaN(w) ? 100 : w;
}

function visivel(btn) {
  const r = btn.getBoundingClientRect();
  return btn.isConnected && r.width > 0 && r.height > 0;
}

function candidatos() {
  const agora = Date.now();
  return [...document.querySelectorAll('#caidos-lista button.caido:not([disabled])')].filter((b) => {
    const slot = b.dataset.slot;
    return visivel(b) && restante(b) > TEMPO_MINIMO_PCT && (ate.get(slot) || 0) <= agora;
  });
}

function clicarEmPontoAleatorio(btn) {
  const r = btn.getBoundingClientRect();
  const opts = {
    bubbles: true,
    cancelable: true,
    view: window,
    clientX: r.left + r.width * (0.2 + Math.random() * 0.6),
    clientY: r.top + r.height * (0.25 + Math.random() * 0.5),
  };
  for (const tipo of ['pointerdown', 'mousedown', 'pointerup', 'mouseup', 'click']) {
    const Ctor = tipo.startsWith('pointer') ? PointerEvent : MouseEvent;
    btn.dispatchEvent(new Ctor(tipo, opts));
  }
}

function clicarProximo() {
  const lista = candidatos();
  if (!lista.length) return;
  // quase sempre o que está mais perto de sumir; às vezes outro, para não ficar mecânico
  lista.sort((a, b) => restante(a) - restante(b));
  const idx = Math.random() < 0.8 ? 0 : Math.floor(Math.random() * lista.length);
  const alvo = lista[idx];
  if (!visivel(alvo)) return; // revalida logo antes de clicar
  ultimoSlot = alvo.dataset.slot;
  ate.set(ultimoSlot, Date.now() + COOLDOWN_SLOT_MS);
  clicarEmPontoAleatorio(alvo);
}

function proximoAtraso() {
  const base = cfg.intervalMs;
  // cauda longa: na maioria das vezes perto da base, de vez em quando bem mais lento
  let atraso = base * (0.6 + Math.random() * 0.9);
  if (Math.random() < 0.08) atraso += 300 + Math.random() * 700; // "distração"
  if (Date.now() < desaceleraAte) atraso += 1200;
  return Math.max(150, atraso);
}

function agendar() {
  __ilHubCancel(timer);
  timer = null;
  if (!cfg.enabled) return;
  timer = __ilHubAfter(proximoAtraso(), () => {
    clicarProximo();
    agendar();
  });
}

// o jogo avisa quando o pokémon já saiu: bloqueia o slot e dá uma respirada
new MutationObserver((muts) => {
  for (const m of muts) {
    for (const n of m.addedNodes) {
      if (n.nodeType !== 1 || !AVISO_RE.test(n.textContent || '')) continue;
      if (ultimoSlot) ate.set(ultimoSlot, Date.now() + BLOQUEIO_AVISO_MS);
      desaceleraAte = Date.now() + 1000;
      return;
    }
  }
}).observe(document.body, { childList: true, subtree: true });

// limpa slots antigos para o mapa não crescer
__ilHubEvery(30000, () => {
  const agora = Date.now();
  for (const [slot, t] of ate) if (t <= agora) ate.delete(slot);
});

// ---- o controle dentro do jogo ---------------------------------------------------------
// Fica logo abaixo do botão "Auto Hunt" (que o ui.js põe no painel "Em campo"); sem o botão na
// tela, flutua no canto. Grava no mesmo storage do popup, que continua funcionando.
const caixa = document.createElement('label');
caixa.className = 'pih-capt pih-capt-solto';
caixa.title = 'Clica sozinho nos pokémon de "Proximidade para Capturar"';
const chk = document.createElement('input');
chk.type = 'checkbox';
caixa.append(chk, ' Auto capturar');
chk.addEventListener('change', () => chrome.storage.local.set({ enabled: chk.checked }));

function acoplar() {
  const botao = document.querySelector('.pih-btn.pih-barra:not([hidden])');
  if (botao?.parentElement) {
    if (botao.nextElementSibling !== caixa) botao.after(caixa);
    caixa.classList.remove('pih-capt-solto');
  } else {
    if (caixa.parentElement !== document.body) document.body.append(caixa);
    caixa.classList.add('pih-capt-solto');
  }
}
let quadro = 0;
const pedirAcoplar = () => { cancelAnimationFrame(quadro); quadro = requestAnimationFrame(acoplar); };
new MutationObserver(pedirAcoplar).observe(document.body, { childList: true, subtree: true });
__ilHubEvery(1500, acoplar);
acoplar();

function sincronizar() {
  document.documentElement.dataset.pihCaptura = cfg.enabled ? '1' : '0';
  document.documentElement.dataset.pihIntervalo = String(cfg.intervalMs);
  chk.checked = !!cfg.enabled;
  caixa.classList.toggle('on', !!cfg.enabled);
}

chrome.storage.local.get(DEFAULTS, (v) => {
  cfg = v;
  sincronizar();
  agendar();
});

chrome.storage.onChanged.addListener((mudancas) => {
  for (const [k, { newValue }] of Object.entries(mudancas)) cfg[k] = newValue;
  sincronizar();
  agendar();
});

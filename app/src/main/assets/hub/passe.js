// Porte Idle Lune (PokeIdle Hub v1.0.5, autor joaovitorbogo, porte autorizado em 26/12/2026).
// Adaptacao: tick periodico via __ilHubEvery/__ilHubAfter (rAF alimentado pelo standby).
// Resgate automático do Passe de Batalha (opt-in). Roda em pokeidle.io.
// Quando o botão do Passe no menu ganha a classe "tem-premio", abre o modal
// e clica em "Resgatar o Dia N" (#ps-resgatar).
const TICK_MS = 60 * 1000;
const RETRY_MS = 30 * 60 * 1000;   // botão não achado / passe bloqueado (nível 10)
const dorme = (ms) => new Promise((r) => setTimeout(r, ms));

async function esperar(fn, limite) {
  const fim = Date.now() + limite;
  while (Date.now() < fim) {
    const v = fn();
    if (v) return v;
    await dorme(300);
  }
  return null;
}

const menuPasse = () => document.querySelector('button[data-modal="passe"]');
const botaoResgate = () => document.getElementById('ps-resgatar');
const outroModal = () => {
  const m = document.querySelector('.modal-caixa');
  return m && m.dataset.modal && m.dataset.modal !== 'passe';
};

function guardar(dados) {
  try { chrome.storage.local.set(dados); } catch (e) { /* extensão recarregada */ }
}

// O jogo marca o botão do menu com a classe "tem-premio" quando há dia a resgatar.
async function resgatar() {
  const menu = menuPasse();
  if (!menu) return { proxima: Date.now() + RETRY_MS, texto: 'Botão do Passe não encontrado' };

  menu.click();
  if (!(await esperar(botaoResgate, 8000))) {
    return { proxima: Date.now() + RETRY_MS, texto: 'Modal do Passe não carregou (nível 10?)' };
  }
  // o botão pode aparecer antes de habilitar
  const ativo = await esperar(() => { const b = botaoResgate(); return b && !b.disabled ? b : null; }, 4000);

  let texto = 'Nada a resgatar ainda';
  if (ativo) {
    const rotulo = ativo.textContent.trim();
    ativo.click();
    const ok = await esperar(() => document.getElementById('ps-abrir-ok'), 6000);
    if (ok) {
      await dorme(1500);              // deixa a animação dos prêmios aparecer
      document.getElementById('ps-abrir-ok')?.click();
      await dorme(800);
      texto = 'Resgatado: ' + rotulo;
    } else {
      texto = 'Cliquei em resgatar, mas o jogo não confirmou';
    }
  }

  document.getElementById('modal-fechar')?.click();
  return { proxima: texto.startsWith('Resgatado') ? 0 : Date.now() + RETRY_MS, texto };
}

let ocupado = false;
async function tick() {
  if (ocupado) return;
  let cfg;
  try {
    cfg = await chrome.storage.local.get({ hub_passe_auto: false, passe_proxima: 0 });
  } catch (e) { return; }
  if (!cfg.hub_passe_auto || Date.now() < cfg.passe_proxima) return;
  if (!menuPasse()?.classList.contains('tem-premio')) return;
  if (outroModal()) return;           // não atropela o que você está fazendo
  ocupado = true;
  try {
    const r = await resgatar();
    guardar({ passe_proxima: r.proxima, passe_ultimo: { quando: Date.now(), texto: r.texto } });
  } finally {
    ocupado = false;
  }
}

__ilHubAfter(6000, tick);
__ilHubEvery(TICK_MS, tick);

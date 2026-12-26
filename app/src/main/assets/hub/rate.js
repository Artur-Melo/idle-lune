// Porte Idle Lune (PokeIdle Hub v1.0.5, autor joaovitorbogo, porte autorizado em 26/12/2026).
// Adaptacao: removido o bloco de auto-injecao da extensao (o bundle nativo ja injeta o script).
(function (root) {
  'use strict';

  window.__rateInjetadoNativamente = true;

  // CSS ajustado para o botão do /rate e animação RGB estilo Shiny do /hunt
  const styleInjetado = document.createElement('style');
  styleInjetado.innerHTML = `
    .fi-acoes {
      display: flex !important;
      flex-wrap: wrap !important;
      align-items: center !important;
      gap: 6px !important;
    }
    #btn-rate-poke {
      width: auto !important;
      flex: 0 0 auto !important;
      padding: 6px 12px !important;
      font-size: 11.5px !important;
      box-sizing: border-box !important;
      white-space: nowrap !important;
    }
  `;
  document.head.appendChild(styleInjetado);

  const TABELA_TIPOS = {
    NORMAL:   { ROCK: 0.5, GHOST: 0, STEEL: 0.5 },
    FIRE:     { FIRE: 0.5, WATER: 0.5, GRASS: 2, ICE: 2, BUG: 2, ROCK: 0.5, DRAGON: 0.5, STEEL: 2 },
    WATER:    { FIRE: 2, WATER: 0.5, GRASS: 0.5, GROUND: 2, ROCK: 2, DRAGON: 0.5 },
    GRASS:    { FIRE: 0.5, WATER: 2, GRASS: 0.5, POISON: 0.5, GROUND: 2, FLYING: 0.5, BUG: 0.5, ROCK: 2, DRAGON: 0.5, STEEL: 0.5 },
    ELECTRIC: { WATER: 2, GRASS: 0.5, ELECTRIC: 0.5, GROUND: 0, FLYING: 2, DRAGON: 0.5 },
    ICE:      { FIRE: 0.5, WATER: 0.5, GRASS: 2, ICE: 0.5, GROUND: 2, FLYING: 2, DRAGON: 2, STEEL: 0.5 },
    FIGHTING: { NORMAL: 2, ICE: 2, POISON: 0.5, FLYING: 0.5, PSYCHIC: 0.5, BUG: 0.5, ROCK: 2, GHOST: 0, DARK: 2, STEEL: 2, FAIRY: 0.5 },
    POISON:   { GRASS: 2, POISON: 0.5, GROUND: 0.5, ROCK: 0.5, GHOST: 0.5, STEEL: 0, FAIRY: 2 },
    GROUND:   { FIRE: 2, ELECTRIC: 2, GRASS: 0.5, POISON: 2, FLYING: 0, BUG: 0.5, ROCK: 2, STEEL: 2 },
    FLYING:   { GRASS: 2, ELECTRIC: 0.5, FIGHTING: 2, BUG: 2, ROCK: 0.5, STEEL: 0.5 },
    PSYCHIC:  { FIGHTING: 2, POISON: 2, PSYCHIC: 0.5, DARK: 0, STEEL: 0.5 },
    BUG:      { FIRE: 0.5, GRASS: 2, FIGHTING: 0.5, POISON: 0.5, FLYING: 0.5, PSYCHIC: 2, GHOST: 0.5, STEEL: 0.5, FAIRY: 0.5, DARK: 2 },
    ROCK:     { FIRE: 2, ICE: 2, FIGHTING: 0.5, GROUND: 0.5, FLYING: 2, BUG: 2, STEEL: 0.5 },
    GHOST:    { NORMAL: 0, PSYCHIC: 2, GHOST: 2, DARK: 0.5 },
    DRAGON:   { DRAGON: 2, STEEL: 0.5, FAIRY: 0 },
    STEEL:    { FIRE: 0.5, WATER: 0.5, ELECTRIC: 0.5, ICE: 2, ROCK: 2, STEEL: 0.5, FAIRY: 2 },
    FAIRY:    { FIRE: 0.5, FIGHTING: 2, POISON: 0.5, DRAGON: 2, DARK: 2, STEEL: 0.5 },
    DARK:     { FIGHTING: 0.5, PSYCHIC: 2, GHOST: 2, DARK: 0.5, FAIRY: 0.5 }
  };

  const TODOS_TIPOS = Object.keys(TABELA_TIPOS);

  function calcularStatusSelvagem(baseStat, nivel) {
    const IV_SELVAGEM_MEDIO = 16; 
    return Math.floor(((2 * baseStat + IV_SELVAGEM_MEDIO) * nivel) / 100) + 5;
  }

  function getCorStatus(val) {
    if (val >= 75) return '#4ade80';
    if (val >= 50) return '#facc15';
    if (val >= 26) return '#fb923c';
    return '#f87171';
  }

  function getRotuloStatus(val) {
    if (val >= 75) return 'Ótimo';
    if (val >= 50) return 'Mediano';
    if (val >= 26) return 'Ruim';
    return 'Crítico';
  }

  function calcularEfetividadeAtacante(tipoAtaque, tipoDef1, tipoDef2) {
    if (!tipoAtaque) return 1;
    const t = tipoAtaque.toUpperCase();
    const d1 = tipoDef1 ? tipoDef1.toUpperCase() : '';
    const d2 = tipoDef2 ? tipoDef2.toUpperCase() : '';

    let m1 = 1, m2 = 1;
    if (TABELA_TIPOS[t]) {
      if (d1 && TABELA_TIPOS[t][d1] !== undefined) m1 = TABELA_TIPOS[t][d1];
      if (d2 && TABELA_TIPOS[t][d2] !== undefined) m2 = TABELA_TIPOS[t][d2];
    }
    return m1 * m2;
  }

  function analisarTipoOfensivo(tipoAtq) {
    const eficientes = [];
    const desfavoraveis = [];
    const neutros = [];

    TODOS_TIPOS.forEach(tipoAlvo => {
      let mult = 1;
      if (TABELA_TIPOS[tipoAtq] && TABELA_TIPOS[tipoAtq][tipoAlvo] !== undefined) {
        mult = TABELA_TIPOS[tipoAtq][tipoAlvo];
      }

      if (mult > 1) eficientes.push({ tipo: tipoAlvo, mult });
      else if (mult === 1) neutros.push({ tipo: tipoAlvo, mult: 1 });
      else desfavoraveis.push({ tipo: tipoAlvo, mult });
    });

    return { eficientes, desfavoraveis, neutros };
  }

  function analisarTipoDefensivo(tipoDef) {
    const menosSofre = [];
    const maisSofre = [];
    const neutros = [];

    TODOS_TIPOS.forEach(tipoAtc => {
      let mult = 1;
      if (TABELA_TIPOS[tipoAtc] && TABELA_TIPOS[tipoAtc][tipoDef] !== undefined) {
        mult = TABELA_TIPOS[tipoAtc][tipoDef];
      }

      if (mult > 1) maisSofre.push({ tipo: tipoAtc, mult });
      else if (mult < 1) menosSofre.push({ tipo: tipoAtc, mult });
      else neutros.push({ tipo: tipoAtc, mult: 1 });
    });

    return { menosSofre, maisSofre, neutros };
  }

  function injetarBotao() {
    const acoes = document.querySelector('.fi-acoes');
    if (!acoes) return;
    if (document.querySelector('#btn-rate-poke')) return;

    const btn = document.createElement('button');
    btn.id = 'btn-rate-poke';
    btn.type = 'button';
    btn.className = 'pir-btn-rate';
    btn.innerHTML = '<span class="pir-tag">/rate</span> Analisar Status';

    btn.onclick = (e) => {
      e.preventDefault();
      e.stopPropagation();
      executarRate();
    };

    acoes.appendChild(btn);
  }

  setInterval(injetarBotao, 400);

  function fecharPainel() {
    const painelExistente = document.querySelector('#pir-painel-resumo');
    if (painelExistente) painelExistente.remove();
  }

  function mostrarModalResumo(dados) {
    fecharPainel();

    const painel = document.createElement('div');
    painel.id = 'pir-painel-resumo';
    painel.className = 'pir-painel';

    const statsHTML = Object.entries(dados.eficienciaStats).map(([stat, info]) => `
      <div class="pir-stat-item" style="display: flex; flex-direction: column; gap: 3px;">
        <div class="pir-stat-info" style="font-size: 11px; display: flex; justify-content: space-between; align-items: center;">
          <span style="color: #ffffff; font-weight: 600;">${stat.toUpperCase()} (IV ${info.iv}/32)</span>
          <span style="color: ${getCorStatus(info.pct)}; font-weight: 700;">${info.pct}%</span>
        </div>
        <div class="pir-stat-bar" style="height: 6px; background: rgba(0,0,0,0.4); border-radius: 3px; overflow: hidden;">
          <div class="pir-stat-fill" style="width: ${info.pct}%; height: 100%; background: ${getCorStatus(info.pct)};"></div>
        </div>
      </div>
    `).join('');

    const renderPilulas = (lista) => {
      if (!lista.length) return '<span style="color: #94a3b8; font-size: 11px;">Nenhum</span>';
      return lista.map(item => `
        <span class="tipo ${item.tipo}" style="font-size: 10px; padding: 2px 6px; margin: 2px; display: inline-block; font-weight: 600; border-radius: 4px;">
          ${item.tipo} (${item.mult}x)
        </span>
      `).join('');
    };

    let corNota = '#94a3b8';
    let corTextoNota = '#15131a';
    
    if (dados.veredito.classe === 'excelente') { 
      corNota = '#fbbf24'; 
    } else if (dados.veredito.classe === 'otima') { 
      corNota = '#c084fc'; 
    } else if (dados.veredito.classe === 'mediano') { 
      corNota = '#38bdf8'; 
    } else if (dados.veredito.classe === 'ruim') { 
      corNota = '#4ade80'; 
    } else if (dados.veredito.classe === 'horrivel') { 
      corNota = '#94a3b8'; 
    }

    const corAtkPct = getCorStatus(dados.veredito.eficienciaAtaque);
    const corDefPct = getCorStatus(dados.veredito.eficienciaDefesa);
    const tiposPokemon = dados.tipos;

    painel.innerHTML = `
      <div class="pir-cab">
        <div class="pir-titulo" style="display: flex; flex-direction: column; gap: 4px; padding-right: 12px;">
          <h3 style="color: #ffffff; font-weight: 800; font-size: 14px; display: flex; align-items: center; gap: 8px;">
            <span>/rate — Visão Geral & Eficiência</span>
          </h3>
          <div style="display: flex; flex-wrap: wrap; align-items: center; gap: 6px;">
            <small style="color: #ffffff; font-size: 11.5px; font-weight: 600;">
              ${dados.nome} (Nv ${dados.nivel}) | Tipos: <b style="color: #ffffff;">${tiposPokemon.join(' / ')}</b> | Potência: <b style="color: #ffffff;">${dados.potencia}</b> | Qualidade: <b style="color: #ffffff;">${dados.qualidade}</b>
            </small>
            <span style="background: ${corNota}; color: ${corTextoNota}; padding: 2px 8px; border-radius: 4px; font-weight: 900; font-size: 11px; box-shadow: 0 1px 4px rgba(0,0,0,0.5); white-space: nowrap;">
              NOTA GERAL: ${dados.veredito.tituloNota} (${dados.veredito.notaReal}%)
            </span>
          </div>
        </div>
        <button class="pir-fechar" id="pir-btn-fechar">×</button>
      </div>

      <div class="pir-corpo">

        <div class="pir-secao-tit" style="color: #ffffff; font-weight: 700;">Veredito Resumido da Build</div>
        <div class="pir-caixa">
          <div class="pir-veredito-box ${dados.veredito.classe}">
            <div style="font-size: 12px; font-weight: 700; margin-bottom: 8px; color: #ffffff;">
              ${dados.veredito.resumoCabecalho}
            </div>
            <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 12px; background: rgba(0,0,0,0.3); padding: 10px; border-radius: 6px;">
              <div>
                <div style="font-size: 11px; font-weight: 800; color: #ffffff; text-transform: uppercase; margin-bottom: 6px; border-bottom: 1px solid rgba(255,255,255,0.1); padding-bottom: 3px; display: flex; justify-content: space-between;">
                  <span style="color: #ffffff;">EFICIÊNCIA DE ATAQUE</span>
                  <span style="color: ${corAtkPct}; font-size: 12.5px; font-weight: 900;">${dados.veredito.eficienciaAtaque}%</span>
                </div>
                <div style="font-size: 11px; color: #ffffff; line-height: 1.5; display: flex; flex-direction: column; gap: 4px;">
                  ${dados.veredito.linhasAtaque}
                </div>
              </div>

              <div>
                <div style="font-size: 11px; font-weight: 800; color: #ffffff; text-transform: uppercase; margin-bottom: 6px; border-bottom: 1px solid rgba(255,255,255,0.1); padding-bottom: 3px; display: flex; justify-content: space-between;">
                  <span style="color: #ffffff;">EFICIÊNCIA DE DEFESA</span>
                  <span style="color: ${corDefPct}; font-size: 12.5px; font-weight: 900;">${dados.veredito.eficienciaDefesa}%</span>
                </div>
                <div style="font-size: 11px; color: #ffffff; line-height: 1.5; display: flex; flex-direction: column; gap: 4px;">
                  ${dados.veredito.linhasDefesa}
                </div>
              </div>
            </div>
          </div>
        </div>

        <div class="pir-secao-tit" style="color: #ffffff; font-weight: 700;">Eficiência dos Status & Vantagens Elementais por Tipo</div>
        
        <div class="pir-caixa" style="display: grid; grid-template-columns: 240px 1fr; gap: 12px; align-items: stretch;">
          <div style="background: rgba(0,0,0,0.2); padding: 12px 10px; border-radius: 6px; display: flex; flex-direction: column; justify-content: space-between;">
            <div style="font-size: 12px; font-weight: 700; margin-bottom: 6px; color: #ffffff;">Status & IVs</div>
            <div style="display: flex; flex-direction: column; justify-content: space-around; height: 100%; gap: 6px;">
              ${statsHTML}
            </div>
          </div>

          <div style="background: rgba(0,0,0,0.25); padding: 10px; border-radius: 6px; font-size: 11px; display: flex; flex-direction: column; gap: 10px;">
            
            <div style="display: flex; justify-content: flex-end; align-items: center; border-bottom: 1px solid rgba(255,255,255,0.1); padding-bottom: 8px;">
              <div style="display: flex; gap: 4px;">
                <button type="button" id="pir-modo-atacar" class="pir-btn-modo ativo" style="background: #15803d; color: #fff; border: 1px solid #22c55e; padding: 3px 10px; border-radius: 4px; font-size: 11px; cursor: pointer; font-weight: 700;">
                  ⚔️ Atacando
                </button>
                <button type="button" id="pir-modo-defender" class="pir-btn-modo" style="background: #2a1922; color: #ccc; border: 1px solid #78350f; padding: 3px 10px; border-radius: 4px; font-size: 11px; cursor: pointer; font-weight: 700;">
                  🛡️ Defendendo
                </button>
              </div>
            </div>

            <div id="pir-container-blocos-tipos" style="display: flex; flex-direction: column; gap: 10px; max-height: 280px; overflow-y: auto; padding-right: 4px;">
            </div>

          </div>
        </div>

        <div class="pir-secao-tit" style="display: flex; justify-content: space-between; align-items: center; color: #ffffff; font-weight: 700;">
          <span>Simulador de Dano Elemental por Alvo</span>
          <div style="font-size: 12px; font-weight: normal; display: flex; align-items: center; gap: 6px;">
            <label for="pir-dropdown-alvo" style="color: #ffffff;">Alvo Defensor:</label>
            <div id="pir-dropdown-container" style="position: relative; display: inline-block;">
              <button id="pir-dropdown-btn" type="button" style="background: #33202b; color: #ffffff; border: 1px solid #78350f; padding: 4px 10px; border-radius: 4px; font-size: 11.5px; cursor: pointer; display: flex; align-items: center; gap: 6px; font-weight: 600;">
                <span id="pir-dropdown-selecionado">-- SEM ALVO --</span>
                <span style="font-size: 9px; color: #facc15;">▼</span>
              </button>
              <div id="pir-dropdown-menu" style="display: none; position: absolute; right: 0; top: 100%; margin-top: 4px; background: #2a1922; border: 1px solid #78350f; border-radius: 6px; box-shadow: 0 8px 24px rgba(0,0,0,0.8); z-index: 999999; padding: 6px; width: 220px; max-height: 220px; overflow-y: auto;">
                <div class="pir-opcao-tipo" data-valor="" style="padding: 5px 8px; cursor: pointer; border-radius: 4px; font-size: 11px; color: #ccc; margin-bottom: 4px; font-weight: 600; border: 1px solid #78350f; background: #33202b; text-align: center;">-- SEM ALVO --</div>
                <div id="pir-lista-tipos-custom" style="display: flex; flex-wrap: wrap; gap: 4px;"></div>
              </div>
            </div>
          </div>
        </div>
        <div class="pir-caixa pir-tabela-wrap">
          <table class="pir-tabela">
            <thead>
              <tr>
                <th style="color: #ffffff;">Golpe</th>
                <th style="color: #ffffff;">Tipo</th>
                <th style="color: #ffffff;">Cat.</th>
                <th style="color: #ffffff;">Dano Base</th>
                <th style="color: #ffffff;">CD (Mín / Atual / Máx)</th>
                <th style="color: #ffffff;">Dano p/ Nível</th>
                <th style="color: #ffffff;">Dano p/ Tipo</th>
              </tr>
            </thead>
            <tbody id="pir-tbody-golpes">
            </tbody>
          </table>
        </div>

      </div>
    `;

    document.body.appendChild(painel);
    document.querySelector('#pir-btn-fechar').onclick = fecharPainel;

    let modoAtual = 'atacar';

    function renderizarBlocosTipos() {
      const container = document.getElementById('pir-container-blocos-tipos');
      if (!container) return;

      container.innerHTML = tiposPokemon.map(tp => {
        if (modoAtual === 'atacar') {
          const res = analisarTipoOfensivo(tp);
          return `
            <div style="background: rgba(0,0,0,0.3); border: 1px solid rgba(255,255,255,0.15); border-radius: 6px; padding: 8px;">
              <div style="display: flex; align-items: center; gap: 6px; margin-bottom: 6px; border-bottom: 1px solid rgba(255,255,255,0.1); padding-bottom: 4px;">
                <span class="tipo ${tp}" style="font-size: 10px; padding: 2px 8px; border-radius: 3px; font-weight: bold;">${tp}</span>
                <span style="font-size: 11px; color: #ffe9a8; font-weight: 700;">Atacando</span>
              </div>
              <div style="font-size: 11px; display: flex; flex-direction: column; gap: 4px;">
                <div><b style="color: #4ade80;">Vantagens:</b> ${renderPilulas(res.eficientes)}</div>
                <div><b style="color: #f87171;">Desvantagens:</b> ${renderPilulas(res.desfavoraveis)}</div>
                <div><b style="color: #facc15;">Neutros:</b> ${renderPilulas(res.neutros)}</div>
              </div>
            </div>
          `;
        } else {
          const res = analisarTipoDefensivo(tp);
          return `
            <div style="background: rgba(0,0,0,0.3); border: 1px solid rgba(255,255,255,0.15); border-radius: 6px; padding: 8px;">
              <div style="display: flex; align-items: center; gap: 6px; margin-bottom: 6px; border-bottom: 1px solid rgba(255,255,255,0.1); padding-bottom: 4px;">
                <span class="tipo ${tp}" style="font-size: 10px; padding: 2px 8px; border-radius: 3px; font-weight: bold;">${tp}</span>
                <span style="font-size: 11px; color: #ffe9a8; font-weight: 700;">Defendendo</span>
              </div>
              <div style="font-size: 11px; display: flex; flex-direction: column; gap: 4px;">
                <div><b style="color: #4ade80;">Resistências:</b> ${renderPilulas(res.menosSofre)}</div>
                <div><b style="color: #f87171;">Fraquezas:</b> ${renderPilulas(res.maisSofre)}</div>
                <div><b style="color: #facc15;">Neutros:</b> ${renderPilulas(res.neutros)}</div>
              </div>
            </div>
          `;
        }
      }).join('');
    }

    const btnAtacar = document.getElementById('pir-modo-atacar');
    const btnDefender = document.getElementById('pir-modo-defender');

    btnAtacar.onclick = () => {
      modoAtual = 'atacar';
      btnAtacar.style.background = '#15803d';
      btnAtacar.style.borderColor = '#22c55e';
      btnAtacar.style.color = '#fff';
      btnDefender.style.background = '#2a1922';
      btnDefender.style.borderColor = '#78350f';
      btnDefender.style.color = '#ccc';
      renderizarBlocosTipos();
    };

    btnDefender.onclick = () => {
      modoAtual = 'defender';
      btnDefender.style.background = '#b91c1c';
      btnDefender.style.borderColor = '#ef4444';
      btnDefender.style.color = '#fff';
      btnAtacar.style.background = '#2a1922';
      btnAtacar.style.borderColor = '#78350f';
      btnAtacar.style.color = '#ccc';
      renderizarBlocosTipos();
    };

    renderizarBlocosTipos();


    let tipoAlvoAtual = '';
    const btnDropdown = document.getElementById('pir-dropdown-btn');
    const menuDropdown = document.getElementById('pir-dropdown-menu');
    const spanSelecionado = document.getElementById('pir-dropdown-selecionado');
    const listaTiposCustom = document.getElementById('pir-lista-tipos-custom');

    listaTiposCustom.innerHTML = TODOS_TIPOS.map(tp => `
      <div class="pir-opcao-tipo" data-valor="${tp}" style="cursor: pointer; display: inline-block;">
        <span class="tipo ${tp}" style="font-size: 10px; padding: 3px 8px; display: inline-block; font-weight: 600; border-radius: 4px;">${tp}</span>
      </div>
    `).join('');

    btnDropdown.onclick = (e) => {
      e.stopPropagation();
      menuDropdown.style.display = menuDropdown.style.display === 'block' ? 'none' : 'block';
    };

    document.addEventListener('click', (e) => {
      if (!document.getElementById('pir-dropdown-container')?.contains(e.target)) {
        if (menuDropdown) menuDropdown.style.display = 'none';
      }
    });

    menuDropdown.querySelectorAll('.pir-opcao-tipo').forEach(opcao => {
      opcao.onclick = (e) => {
        e.stopPropagation();
        tipoAlvoAtual = opcao.getAttribute('data-valor');
        
        if (!tipoAlvoAtual) {
          spanSelecionado.innerHTML = '-- SEM ALVO --';
        } else {
          spanSelecionado.innerHTML = `<span class="tipo ${tipoAlvoAtual}" style="font-size: 10px; padding: 2px 6px; font-weight: 600; border-radius: 3px;">${tipoAlvoAtual}</span>`;
        }

        menuDropdown.style.display = 'none';
        atualizarTabelaGolpes(tipoAlvoAtual);
      };
    });

    function atualizarTabelaGolpes(tipoAlvo) {
      const tbody = document.getElementById('pir-tbody-golpes');
      tbody.innerHTML = dados.golpesAnalise.map(g => {
        let mult = 1;
        let danoVsAlvo = g.danoRealNivel;

        if (tipoAlvo) {
          mult = calcularEfetividadeAtacante(g.tipo, tipoAlvo, '');
          const baseDefMedioTipo = 65; 
          const defAlvoReal = calcularStatusSelvagem(baseDefMedioTipo, dados.nivel);
          const ativAtk = g.categoria === 'Especial' ? dados.stats.spAtk : dados.stats.atk;
          
          const baseDanoAlvo = ((2 * dados.nivel / 5 + 2) * g.power * (ativAtk / defAlvoReal)) / 50 + 2;
          const temStab = dados.tipos.includes(g.type);
          const stabMult = temStab ? 1.5 : 1.0;
          const shinyMult = dados.isShiny ? 1.15 : 1.0;

          danoVsAlvo = Math.round(baseDanoAlvo * stabMult * shinyMult * mult * 0.925);
        }

        let corMult = '#94a3b8';
        let textoMult = tipoAlvo ? ` (${mult}x)` : '';
        if (tipoAlvo) {
          if (mult > 1) corMult = '#4ade80';
          else if (mult < 1 && mult > 0) corMult = '#f87171';
          else if (mult === 0) corMult = '#64748b';
        }

        return `
          <tr>
            <td style="color: #ffffff;"><b>${g.nome}</b></td>
            <td><span class="tipo ${g.tipo}">${g.tipo}</span></td>
            <td style="color: #cbd5e1;">${g.categoria}</td>
            <td style="color: #ffffff;"><b>${g.power}</b></td>
            <td style="font-size: 11px; white-space: nowrap;">
              <span style="color: #f87171;">${g.minCd}s</span> / 
              <b style="color: #4ade80;">${g.cooldown}s</b> / 
              <span style="color: #facc15;">${g.maxCd}s</span>
            </td>
            <td style="font-size: 11px; color: #cbd5e1; font-weight: 600;">~${g.danoRealNivel}</td>
            <td class="pir-destaque-dano" style="font-weight: 700; color: #4ade80;">
              ~${danoVsAlvo} <span style="font-size: 10px; color: ${corMult};">${textoMult}</span>
            </td>
          </tr>
        `;
      }).join('');
    }

    atualizarTabelaGolpes('');
  }

  async function executarRate() {
    try {
      const nomeElemento = document.querySelector('.fi-nome');
      const nivelElemento = document.querySelector('.fi-nivel-chip');
      if (!nomeElemento) {
        alert('Abra a ficha do Pokémon antes de usar o /rate.');
        return;
      }

      const nomePokemonBruto = nomeElemento.innerText.trim();
      const nivel = parseInt(nivelElemento?.innerText.replace(/\D/g, '') || '100', 10);

      const tiposEncontrados = [];
      const seletoresTipos = document.querySelectorAll('.fi-topo .tipo, .fi-topo span, .fi-cab .tipo, .fi-card .tipo, .fi-corpo .tipo');
      
      seletoresTipos.forEach(el => {
        const txt = el.innerText.trim().toUpperCase();
        if (TODOS_TIPOS.includes(txt) && !tiposEncontrados.includes(txt)) {
          tiposEncontrados.push(txt);
        }
      });

      if (tiposEncontrados.length === 0) {
        const nomeUpper = nomePokemonBruto.toUpperCase();
        if (nomeUpper.includes('SCIZOR')) {
          tiposEncontrados.push('BUG', 'STEEL');
        } else {
          document.querySelectorAll('span').forEach(el => {
            const txt = el.innerText.trim().toUpperCase();
            if (TODOS_TIPOS.includes(txt) && !tiposEncontrados.includes(txt) && tiposEncontrados.length < 2) {
              tiposEncontrados.push(txt);
            }
          });
        }
      }

      const tipo1 = tiposEncontrados[0] || 'NORMAL';
      const tipo2 = tiposEncontrados[1] || null;
      const tipos = [tipo1, tipo2].filter(Boolean);

      const botaoVerEspecie = document.getElementById('fi-verdex');
      if (!botaoVerEspecie) {
        alert('Botão da espécie não encontrado na UI.');
        return;
      }

      botaoVerEspecie.click();
      await new Promise(resolve => setTimeout(resolve, 150));

      const golpesLidos = [];
      const linhasTabela = document.querySelectorAll('#ficha table.fi-tabela tbody tr');
      const itensIgnorados = ['POKE BALL', 'GREAT BALL', 'SUPER BALL', 'ULTRA BALL', 'BEAST BALL'];

      linhasTabela.forEach(row => {
        const cols = row.querySelectorAll('td');
        if (cols.length >= 4) {
          const nomeGolpe = cols[0].textContent.trim();
          const nomeMaiusculo = nomeGolpe.toUpperCase();

          if (itensIgnorados.includes(nomeMaiusculo)) {
            return;
          }

          const powerGolpe = parseInt(cols[3].textContent.trim().replace(/\D/g, ''), 10) || 30;

          const spanTipo = cols[1].querySelector('span');
          const tipoGolpe = spanTipo ? spanTipo.textContent.trim().toUpperCase() : (cols[1].textContent.trim().toUpperCase() || 'NORMAL');
          const categoriaGolpe = cols[2].textContent.trim().toLowerCase();
          
          const cdTexto = cols[4] ? cols[4].textContent.trim() : '10s';
          const segundosCd = parseFloat(cdTexto.replace('s', '').replace(',', '.')) || 10;

          const ehEsp = categoriaGolpe.includes('esp') || categoriaGolpe.includes('special');

          golpesLidos.push({
            name: nomeGolpe,
            type: TODOS_TIPOS.includes(tipoGolpe) ? tipoGolpe : 'NORMAL',
            category: ehEsp ? 'SPECIAL' : 'PHYSICAL',
            power: powerGolpe,
            cooldownMs: segundosCd * 1000
          });
        }
      });

      const botaoVoltarEspecie = document.getElementById('ficha-voltar');
      if (botaoVoltarEspecie) {
        botaoVoltarEspecie.click();
      } else {
        const fecharEspecie = document.querySelector('#ficha .modal-fechar, #ficha button.fechar');
        if (fecharEspecie) fecharEspecie.click();
      }

      const potenciaEl = document.querySelector('.fi-placa.pk-selo-pot b');
      const potenciaTexto = potenciaEl ? potenciaEl.innerText.trim() : 'P1';
      const numPotencia = parseInt(potenciaTexto.replace(/\D/g, '') || '1', 10);

      const qualidadeEl = document.querySelector('.fi-placa.pk-selo-q b');
      const qualidadeTexto = qualidadeEl ? qualidadeEl.innerText.trim().replace(',', '.') : '1.000';
      const qualidade = parseFloat(qualidadeTexto) || 1.000;

      const temTagShiny = Array.from(document.querySelectorAll('.pk-tag, .fi-tag, .pk-shiny, .fi-placa')).some(
        el => el.innerText && el.innerText.trim().toUpperCase() === 'SHINY'
      );
      const isShiny = temTagShiny || nomePokemonBruto.toLowerCase().includes('shiny');

      const lerIv = (nomeStat) => {
        for (const card of document.querySelectorAll('.fi-stat')) {
          if (card.querySelector('.fi-stat-nome')?.innerText.toUpperCase() === nomeStat) {
            const match = card.querySelector('.fi-iv')?.innerText.match(/\d+/);
            return match ? parseInt(match[0], 10) : 16;
          }
        }
        return 16;
      };

      const ivs = {
        hp: lerIv('HP'),
        atk: lerIv('ATK'),
        def: lerIv('DEF'),
        spAtk: lerIv('SP.ATK'),
        spDef: lerIv('SP.DEF'),
        speed: lerIv('SPD')
      };

      const parseStatNum = (el) => {
        if (!el) return 100;
        const limpo = el.innerText.replace(/\./g, '').replace(/\D/g, '');
        return parseInt(limpo, 10) || 100;
      };

      const statEls = document.querySelectorAll('.fi-stat-num');
      const stats = {
        hp: parseStatNum(statEls[0]),
        atk: parseStatNum(statEls[1]),
        def: parseStatNum(statEls[2]),
        spAtk: parseStatNum(statEls[3]),
        spDef: parseStatNum(statEls[4]),
        speed: parseStatNum(statEls[5])
      };

      const eficienciaStats = {};
      let somaPcts = 0;
      for (const [k, ivVal] of Object.entries(ivs)) {
        let pct = Math.round((ivVal / 32) * 100);
        eficienciaStats[k] = { iv: ivVal, pct: Math.min(100, Math.max(5, pct)) };
        somaPcts += pct;
      }

      const speedIv = ivs.speed;
      const speedPct = eficienciaStats.speed.pct;
      const reducaoCdPct = Number(((speedIv / 32) * 7).toFixed(1));

      const golpes = golpesLidos.length > 0 ? golpesLidos : [
        { name: 'Ataque Padrão', type: tipo1, category: 'PHYSICAL', power: 40, cooldownMs: 10000 }
      ];

      const defesaPadrao = calcularStatusSelvagem(65, nivel);

      let dpsFisicoTotal = 0;
      let dpsEspecialTotal = 0;

      const golpesAnalise = golpes.map(g => {
        const ehFisico = g.category !== 'SPECIAL';
        const power = g.power;

        const ativAtk = ehFisico ? stats.atk : stats.spAtk;

        const baseDanoFinal = ((2 * nivel / 5 + 2) * power * (ativAtk / defesaPadrao)) / 50 + 2;
        const temStab = tipos.includes(g.type);
        const stabMult = temStab ? 1.5 : 1.0;
        const shinyMult = isShiny ? 1.15 : 1.0;
        const danoRealNivelCalc = Math.round(baseDanoFinal * stabMult * shinyMult * 0.925);

        const cdMsOriginal = g.cooldownMs || 1000;
        const cdMsAtual = cdMsOriginal * (1 - (reducaoCdPct / 100));
        const cdMsMin = cdMsOriginal * (1 - (((1 / 32) * 7) / 100));
        const cdMsMax = cdMsOriginal * (1 - (7 / 100));

        const tempoSegundos = Math.max(0.5, cdMsAtual / 1000);
        const dpsSkill = danoRealNivelCalc / tempoSegundos;

        if (ehFisico) {
          dpsFisicoTotal += dpsSkill;
        } else {
          dpsEspecialTotal += dpsSkill;
        }

        return {
          nome: g.name,
          tipo: g.type,
          categoria: ehFisico ? 'Físico' : 'Especial',
          power: power,
          cooldown: (cdMsAtual / 1000).toFixed(1),
          minCd: (cdMsMin / 1000).toFixed(1),
          maxCd: (cdMsMax / 1000).toFixed(1),
          danoRealNivel: Math.max(10, danoRealNivelCalc)
        };
      });

      const qtdFisico = golpes.filter(g => g.category !== 'SPECIAL').length;
      const qtdEspecial = golpes.filter(g => g.category === 'SPECIAL').length;

      const speedData = { iv: speedIv };

      const pctAtk = eficienciaStats.atk.pct;
      const pctSpAtk = eficienciaStats.spAtk.pct;

      let eficienciaOfensivaStats = 0;
      if (qtdEspecial > 0 && qtdFisico === 0) {
        eficienciaOfensivaStats = pctSpAtk;
      } else if (qtdFisico > 0 && qtdEspecial === 0) {
        eficienciaOfensivaStats = pctAtk;
      } else {
        const dpsGeral = Math.max(1, dpsFisicoTotal + dpsEspecialTotal);
        const pesoFisico = dpsFisicoTotal / dpsGeral;
        const pesoEspecial = dpsEspecialTotal / dpsGeral;
        eficienciaOfensivaStats = Math.round((pctAtk * pesoFisico) + (pctSpAtk * pesoEspecial));
      }

      const eficienciaAtaque = Math.round((eficienciaOfensivaStats * 0.70) + (speedPct * 0.30));

      const hpPct = eficienciaStats.hp.pct;
      const defPct = eficienciaStats.def.pct;
      const spDefPct = eficienciaStats.spDef.pct;

      let pesoDefensaBase = (hpPct * 0.35) + (defPct * 0.325) + (spDefPct * 0.325);
      const menorDef = Math.min(defPct, spDefPct);
      if (menorDef < 35) {
        pesoDefensaBase = pesoDefensaBase * 0.80;
      }
      const eficienciaDefesa = Math.round(pesoDefensaBase);

      const qualidadePct = Math.min(100, Math.max(0, ((qualidade - 1.0) / 0.8) * 100));
      const potenciaPct = (numPotencia / 5) * 100;
      const baseEstrutural = (qualidadePct * 0.6) + (potenciaPct * 0.4);

      const notaReal = Math.round((eficienciaAtaque * 0.50) + (eficienciaDefesa * 0.30) + (baseEstrutural * 0.20));

      const corAtk = getCorStatus(pctAtk);
      const corSpAtk = getCorStatus(pctSpAtk);
      const corSpeed = getCorStatus(speedPct);
      const corHp = getCorStatus(hpPct);
      const corDef = getCorStatus(defPct);
      const corSpDef = getCorStatus(spDefPct);

      let detalheAtk = '';
      if (qtdFisico === 0) {
        detalheAtk = `<span style="color: #94a3b8; font-weight: bold;">Irrelevante</span> <span style="color: #64748b; font-size: 10px;">(Sem skills físicas na espécie)</span>`;
      } else if (qtdFisico < qtdEspecial) {
        detalheAtk = `<span style="color: ${corAtk}; font-weight: bold;">${getRotuloStatus(pctAtk)}</span> <span style="color: #94a3b8; font-size: 10px;">— Apenas ${qtdFisico} skill${qtdFisico > 1 ? 's' : ''} física${qtdFisico > 1 ? 's' : ''}</span>`;
      } else if (qtdFisico > qtdEspecial) {
        detalheAtk = `<span style="color: ${corAtk}; font-weight: bold;">${getRotuloStatus(pctAtk)}</span> <span style="color: #38bdf8; font-size: 10px;">— Foco principal (${qtdFisico} skills)</span>`;
      } else {
        detalheAtk = `<span style="color: ${corAtk}; font-weight: bold;">${getRotuloStatus(pctAtk)}</span> <span style="color: #38bdf8; font-size: 10px;">— Híbrido (${qtdFisico} skills)</span>`;
      }

      let detalheSpAtk = '';
      if (qtdEspecial === 0) {
        detalheSpAtk = `<span style="color: #94a3b8; font-weight: bold;">Irrelevante</span> <span style="color: #64748b; font-size: 10px;">(Sem skills especiais na espécie)</span>`;
      } else if (qtdEspecial < qtdFisico) {
        detalheSpAtk = `<span style="color: ${corSpAtk}; font-weight: bold;">${getRotuloStatus(pctSpAtk)}</span> <span style="color: #94a3b8; font-size: 10px;">— Apenas ${qtdEspecial} skill${qtdEspecial > 1 ? 's' : ''} especial${qtdEspecial > 1 ? 'is' : ''}</span>`;
      } else if (qtdEspecial > qtdFisico) {
        detalheSpAtk = `<span style="color: ${corSpAtk}; font-weight: bold;">${getRotuloStatus(pctSpAtk)}</span> <span style="color: #38bdf8; font-size: 10px;">— Foco principal (${qtdEspecial} skills)</span>`;
      } else {
        detalheSpAtk = `<span style="color: ${corSpAtk}; font-weight: bold;">${getRotuloStatus(pctSpAtk)}</span> <span style="color: #38bdf8; font-size: 10px;">— Híbrido (${qtdEspecial} skills)</span>`;
      }

      const rotuloHp = getRotuloStatus(hpPct);
      let msgHp = '';
      if (rotuloHp === 'Ótimo') msgHp = '— Excelente sustentação geral';
      else if (rotuloHp === 'Mediano') msgHp = '— Sustentação razoável';
      else if (rotuloHp === 'Ruim') msgHp = '— Baixa sustentação (exige cuidado)';
      else if (rotuloHp === 'Crítico') msgHp = '— Sustentação crítica (exige atenção)';

      const rotuloDef = getRotuloStatus(defPct);
      let msgDef = '';
      if (rotuloDef === 'Ótimo') msgDef = '— Alta blindagem física';
      else if (rotuloDef === 'Mediano') msgDef = '— Exige cuidado a golpes físicos';
      else if (rotuloDef === 'Ruim' || rotuloDef === 'Crítico') msgDef = '— Vulnerável a golpes físicos';

      const rotuloSpDef = getRotuloStatus(spDefPct);
      let msgSpDef = '';
      if (rotuloSpDef === 'Ótimo') msgSpDef = '— Forte resistência especial';
      else if (rotuloSpDef === 'Mediano') msgSpDef = '— Exige cuidado a golpes especiais';
      else if (rotuloSpDef === 'Ruim' || rotuloSpDef === 'Crítico') msgSpDef = '— Vulnerável a golpes especiais';

      const rotuloSpeed = getRotuloStatus(speedPct);
      const msgSpeed = `— Redução CD: ~${reducaoCdPct}%`;

      const linhasAtaque = `
        <div><span style="color: ${corAtk}; font-weight: 700;">ATK (${pctAtk}%):</span> ${detalheAtk}</div>
        <div><span style="color: ${corSpAtk}; font-weight: 700;">SPATK (${pctSpAtk}%):</span> ${detalheSpAtk}</div>
        <div><span style="color: ${corSpeed}; font-weight: 700;">SPEED (${speedPct}%):</span> <span style="color: ${corSpeed}; font-weight: bold;">${rotuloSpeed}</span> <span style="color: #94a3b8; font-size: 10px;">${msgSpeed}</span></div>
      `;

      const linhasDefesa = `
        <div><span style="color: ${corHp}; font-weight: 700;">HP (${hpPct}%):</span> <span style="color: ${corHp}; font-weight: bold;">${rotuloHp}</span> <span style="color: #94a3b8; font-size: 10px;">${msgHp}</span></div>
        <div><span style="color: ${corDef}; font-weight: 700;">DEF (${defPct}%):</span> <span style="color: ${corDef}; font-weight: bold;">${rotuloDef}</span> <span style="color: #94a3b8; font-size: 10px;">${msgDef}</span></div>
        <div><span style="color: ${corSpDef}; font-weight: 700;">SPDEF (${spDefPct}%):</span> <span style="color: ${corSpDef}; font-weight: bold;">${rotuloSpDef}</span> <span style="color: #94a3b8; font-size: 10px;">${msgSpDef}</span></div>
      `;

      let veredito = {
        tituloNota: 'MEDIANO',
        classe: 'mediano',
        notaReal: notaReal,
        eficienciaAtaque: eficienciaAtaque,
        eficienciaDefesa: eficienciaDefesa,
        linhasAtaque: linhasAtaque,
        linhasDefesa: linhasDefesa,
        resumoCabecalho: ''
      };

      if (notaReal >= 80) {
        veredito.tituloNota = 'EXCELENTE';
        veredito.classe = 'excelente';
        veredito.resumoCabecalho = 'Alta eficiência com excelente sinergia de ataque e defensiva.';
      } else if (notaReal >= 65) {
        veredito.tituloNota = 'ÓTIMA';
        veredito.classe = 'otima';
        veredito.resumoCabecalho = 'Ótimo desempenho geral, com alta consistência e excelente entrega em combate.';
      } else if (notaReal >= 45) {
        veredito.tituloNota = 'MEDIANO';
        veredito.classe = 'mediano';
        veredito.resumoCabecalho = 'Desempenho equilibrado. Atende aos requisitos operacionais sem grandes destaques.';
      } else if (notaReal >= 30) {
        veredito.tituloNota = 'RUIM';
        veredito.classe = 'ruim';
        veredito.resumoCabecalho = 'Descompensação relevante em defesas ou atributo de ataque principal.';
      } else {
        veredito.tituloNota = 'HORRÍVEL';
        veredito.classe = 'horrivel';
        veredito.resumoCabecalho = 'Atributos defensivos e de dano totalmente comprometidos.';
      }

      mostrarModalResumo({
        nome: nomePokemonBruto,
        especieNome: nomePokemonBruto,
        nivel: nivel,
        potencia: potenciaTexto,
        qualidade: qualidade.toFixed(3),
        isShiny: isShiny,
        tipos: tipos,
        eficienciaStats: eficienciaStats,
        speedData: speedData,
        stats: stats,
        golpesAnalise: golpesAnalise,
        veredito: veredito
      });

    } catch (e) {
      console.error('[ /rate ] Erro:', e);
      alert('Erro ao processar os dados do /rate.');
    }
  }
})(globalThis);
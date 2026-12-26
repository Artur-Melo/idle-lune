// Porte Idle Lune (PokeIdle Hub v1.0.5, autor joaovitorbogo, porte autorizado em 26/12/2026).
// Adaptacao: removido o bloco de auto-injecao da extensao (o bundle nativo ja injeta o script).
(function (root) {
  'use strict';

  window.__rateMercadoInjetadoNativamente = true;

  let meuPokemonMemoria = null;

  const TABELA_TIPOS = {
    NORMAL: { ROCK: 0.5, GHOST: 0, STEEL: 0.5 },
    FIRE: { FIRE: 0.5, WATER: 0.5, GRASS: 2, ICE: 2, BUG: 2, ROCK: 0.5, DRAGON: 0.5, STEEL: 2 },
    WATER: { FIRE: 2, WATER: 0.5, GRASS: 0.5, GROUND: 2, ROCK: 2, DRAGON: 0.5 },
    GRASS: { FIRE: 0.5, WATER: 2, GRASS: 0.5, POISON: 0.5, GROUND: 2, FLYING: 0.5, BUG: 0.5, ROCK: 2, DRAGON: 0.5, STEEL: 0.5 },
    ELECTRIC: { WATER: 2, GRASS: 0.5, ELECTRIC: 0.5, GROUND: 0, FLYING: 2, DRAGON: 0.5 },
    ICE: { FIRE: 0.5, WATER: 0.5, GRASS: 2, GROUND: 2, FLYING: 2, DRAGON: 2, STEEL: 0.5 },
    FIGHTING: { NORMAL: 2, ICE: 2, POISON: 0.5, FLYING: 0.5, PSYCHIC: 0.5, BUG: 0.5, ROCK: 2, GHOST: 0, DARK: 2, STEEL: 2, FAIRY: 0.5 },
    POISON: { GRASS: 2, POISON: 0.5, GROUND: 0.5, ROCK: 0.5, GHOST: 0.5, STEEL: 0, FAIRY: 2 },
    GROUND: { FIRE: 2, GRASS: 0.5, ELECTRIC: 2, POISON: 2, FLYING: 0, BUG: 0.5, ROCK: 2, STEEL: 2 },
    FLYING: { GRASS: 2, ELECTRIC: 0.5, FIGHTING: 2, BUG: 2, ROCK: 0.5, STEEL: 0.5 },
    PSYCHIC: { FIGHTING: 2, POISON: 2, PSYCHIC: 0.5, DARK: 0, STEEL: 0.5 },
    BUG: { FIRE: 0.5, GRASS: 2, FIGHTING: 0.5, POISON: 0.5, FLYING: 0.5, PSYCHIC: 2, GHOST: 0.5, STEEL: 0.5, FAIRY: 0.5 },
    ROCK: { FIRE: 2, ICE: 2, FIGHTING: 0.5, GROUND: 0.5, FLYING: 2, BUG: 2, STEEL: 0.5 },
    GHOST: { NORMAL: 0, PSYCHIC: 2, GHOST: 2, DARK: 0.5 },
    DRAGON: { DRAGON: 2, STEEL: 0.5, FAIRY: 0 },
    STEEL: { FIRE: 0.5, WATER: 0.5, ELECTRIC: 0.5, ICE: 2, ROCK: 2, STEEL: 0.5, FAIRY: 2 },
    FAIRY: { FIRE: 0.5, FIGHTING: 2, POISON: 0.5, DRAGON: 2, DARK: 2, STEEL: 0.5 },
    DARK: { FIGHTING: 0.5, PSYCHIC: 2, GHOST: 2, DARK: 0.5, FAIRY: 0.5 }
  };
  const TODOS_TIPOS = Object.keys(TABELA_TIPOS);

  function parsePrecoMercado(textoPreco) {
    if (!textoPreco) return 0;
    let limpo = textoPreco.trim().toUpperCase().replace(/[^\d.,M]/g, '').replace(',', '.');
    let multiplicador = 1;
    
    if (limpo.includes('M')) {
      multiplicador = 1000000;
      limpo = limpo.replace('M', '');
    }
    
    return Math.round((parseFloat(limpo) || 0) * multiplicador);
  }

  function formatarPrecoMoedaAmigavel(valor) {
    if (!valor || isNaN(valor)) return '0';
    if (valor >= 1000000) {
      const milhoes = valor / 1000000;
      return (milhoes % 1 === 0 ? milhoes.toFixed(0) : milhoes.toFixed(1)) + 'M';
    }
    return valor.toLocaleString('pt-BR');
  }

  function capturarPerfilGolpesNaTela() {
    try {
      const botaoVerEspecie = document.getElementById('fi-verdex');
      if (!botaoVerEspecie) return { qtdFisico: 1, qtdEspecial: 1 };

      botaoVerEspecie.click();
      const linhasTabela = document.querySelectorAll('#ficha table.fi-tabela tbody tr');
      const itensIgnorados = ['POKE BALL', 'GREAT BALL', 'SUPER BALL', 'ULTRA BALL', 'BEAST BALL'];
      
      let f = 0, e = 0;
      linhasTabela.forEach(row => {
        const cols = row.querySelectorAll('td');
        if (cols.length >= 4) {
          const nomeGolpe = cols[0].textContent.trim().toUpperCase();
          if (itensIgnorados.includes(nomeGolpe)) return;
          const categoriaGolpe = cols[2].textContent.trim().toLowerCase();
          if (categoriaGolpe.includes('esp') || categoriaGolpe.includes('special')) {
            e++;
          } else {
            f++;
          }
        }
      });

      const botaoVoltarEspecie = document.getElementById('ficha-voltar') || document.querySelector('#ficha .modal-fechar, #ficha button.fechar');
      if (botaoVoltarEspecie) botaoVoltarEspecie.click();

      return { qtdFisico: Math.max(1, f), qtdEspecial: Math.max(1, e) };
    } catch (err) {
      return { qtdFisico: 1, qtdEspecial: 1 };
    }
  }

  function capturarMeuPokemonNaMemoria() {
    try {
      const nomeElemento = document.querySelector('.fi-nome');
      const nivelElemento = document.querySelector('.fi-nivel-chip');
      if (!nomeElemento) return null;

      const nomePokemon = extrairNomeLimpoPokemon(nomeElemento);
      const nivel = parseInt(nivelElemento?.innerText.replace(/\D/g, '') || '100', 10);
      
      const ivs = {
        hp: lerIvEstrito('HP'),
        atk: lerIvEstrito('ATK'),
        def: lerIvEstrito('DEF'),
        spAtk: lerIvEstrito('SP.ATK'),
        spDef: lerIvEstrito('SP.DEF'),
        speed: lerIvEstrito('SPD')
      };
      const ivSomado = Object.values(ivs).reduce((a, b) => a + b, 0);

      const potenciaEl = document.querySelector('.fi-placa.pk-selo-pot b');
      const potencia = potenciaEl ? parseInt(potenciaEl.innerText.replace(/\D/g, ''), 10) : 1;
      const qualidade = lerQualidadeAtual();
      const perfilGolpes = capturarPerfilGolpesNaTela();

      let sprite = '';
      const spriteImgEl = document.querySelector('.fi-sprite img, .pk-img img, img[src*="creatures"], img[src*="pokemon"]');
      if (spriteImgEl) sprite = spriteImgEl.src;

      meuPokemonMemoria = {
        nome: nomePokemon,
        nivel,
        potencia,
        qualidade,
        ivs,
        ivSomado,
        perfilGolpes,
        sprite
      };

      return meuPokemonMemoria;
    } catch (e) {
      console.error('[ /rate Mercado ] Erro ao salvar Pokémon na memória:', e);
      return null;
    }
  }

  function injetarBotaoMercado() {
    const acoes = document.querySelector('.fi-acoes');
    if (!acoes) return;
    if (document.querySelector('#btn-rate-mercado')) return;

    const btn = document.createElement('button');
    btn.id = 'btn-rate-mercado';
    btn.type = 'button';
    btn.className = 'pir-btn-rate';
    btn.style.marginLeft = '6px';
    btn.style.background = 'linear-gradient(180deg, #38bdf8 0%, #0284c7 100%)';
    btn.style.color = '#000000';
    btn.style.fontWeight = 'bold';
    btn.style.border = '1px solid #0284c7';
    btn.style.borderRadius = '4px';
    btn.style.padding = '4px 8px';
    btn.style.cursor = 'pointer';
    btn.style.fontSize = '12px';
    btn.style.display = 'inline-flex';
    btn.style.alignItems = 'center';
    btn.style.gap = '4px';

    btn.innerHTML = '<span class="pir-tag" style="background:#0284c7; color:#ffffff; padding:1px 4px; border-radius:3px; font-size:10px; font-weight:bold;">/rate</span> Mercado';

    btn.onclick = (e) => {
      e.preventDefault();
      e.stopPropagation();
      capturarMeuPokemonNaMemoria();
      executarAnaliseDupla();
    };

    acoes.appendChild(btn);
  }

  setInterval(injetarBotaoMercado, 400);

  function fecharPainelMercado() {
    const painel = document.querySelector('#pir-painel-resumo');
    if (painel) painel.remove();
    const overlay = document.querySelector('#pir-overlay-modal');
    if (overlay) overlay.remove();
  }

  const iconeGemaRosaHtml = '<span style="color: #db2777; font-size: 14px; line-height: 1; vertical-align: middle; margin-left: 2px;">♦️</span>';
  const iconeCoinHtml = '<span style="font-size: 13px; line-height: 1; vertical-align: middle; margin-left: 2px;">🪙</span>';

  function getCorMedidor(val32) {
    const pct = (val32 / 32) * 100;
    if (pct >= 75) return '#4ade80';
    if (pct >= 45) return '#facc15';
    return '#f87171';
  }

  function extrairNomeLimpoPokemon(elementoNome) {
    if (!elementoNome) return '';
    const clone = elementoNome.cloneNode(true);
    const nosFilhos = clone.querySelectorAll('*');
    nosFilhos.forEach(child => child.remove());
    let textoBase = clone.innerText || clone.textContent || '';
    if (!textoBase.trim()) {
      textoBase = elementoNome.innerText || elementoNome.textContent || '';
    }
    return textoBase
      .replace(/[\+\#]\s*\d+.*/g, '')
      .replace(/\s+\+\d+.*/g, '')
      .trim();
  }

  function lerQualidadeAtual() {
    try {
      const elementos = document.querySelectorAll('*');
      for (const el of elementos) {
        if (el.innerText && el.innerText.includes('QUALIDADE') && el.innerText.includes('POTÊNCIA')) {
          const linhas = el.innerText.split('\n').map(l => l.trim()).filter(Boolean);
          const idx = linhas.findIndex(l => l.toUpperCase() === 'QUALIDADE');
          if (idx !== -1 && linhas[idx + 1]) {
            const candidato = linhas[idx + 1];
            if (/^\d+[.,]\d+$/.test(candidato)) {
              return parseFloat(candidato.replace(',', '.'));
            }
          }
        }
      }
    } catch (e) {
      console.error('[ /rate ] Erro ao ler qualidade:', e);
    }
    return 1.350;
  }

  function lerIvEstrito(nomeStat) {
    try {
      const cardsStat = document.querySelectorAll('.fi-stat');
      for (const card of cardsStat) {
        const nomeStatEl = card.querySelector('.fi-stat-nome');
        if (nomeStatEl && nomeStatEl.innerText.toUpperCase().includes(nomeStat)) {
          const ivEl = card.querySelector('.fi-iv');
          if (ivEl) {
            const match = ivEl.innerText.match(/\d+/);
            return match ? parseInt(match[0], 10) : 16;
          }
        }
      }
    } catch (e) {}
    return 16;
  }

  function calcularFatorPoderOfensivoPonderado(ivs, qualidade, potencia, perfilGolpes) {
    const baseEstimada = 100;
    const multPotencia = 1 + ((potencia - 1) * 0.15);
    const fatorQualidade = Math.pow(qualidade, 1.2);

    const totalFis = perfilGolpes.qtdFisico || 1;
    const totalEsp = perfilGolpes.qtdEspecial || 1;
    const somaTotalGolpes = totalFis + totalEsp;
    
    const pesoAtk = totalFis / somaTotalGolpes;
    const pesoSpAtk = totalEsp / somaTotalGolpes;

    const ivEfetivoOfensivo = (ivs.atk * pesoAtk) + (ivs.spAtk * pesoSpAtk) + (ivs.speed * 0.5) + (ivs.hp * 0.3) + (ivs.def * 0.2) + (ivs.spDef * 0.2);
    const fatorIv = (baseEstimada + (2 * ivEfetivoOfensivo));

    return fatorIv * fatorQualidade * multPotencia;
  }

  // Fase atual da análise dupla (Coins -> Gemas), para a barra de progresso ser única.
  let faseAnalise = { idx: 0, total: 1, rotulo: '' };

  function mostrarModalCarregamento(nomePokemon) {
    fecharPainelMercado();

    const overlay = document.createElement('div');
    overlay.id = 'pir-overlay-modal';
    overlay.style.position = 'fixed';
    overlay.style.top = '0';
    overlay.style.left = '0';
    overlay.style.width = '100vw';
    overlay.style.height = '100vh';
    overlay.style.background = 'rgba(0, 0, 0, 0.75)';
    overlay.style.zIndex = '2147483646';
    overlay.style.pointerEvents = 'auto';
    document.body.appendChild(overlay);

    const painel = document.createElement('div');
    painel.id = 'pir-painel-resumo';
    painel.style.position = 'fixed';
    painel.style.top = '50%';
    painel.style.left = '50%';
    painel.style.transform = 'translate(-50%, -50%)';
    painel.style.width = '480px';
    painel.style.maxWidth = '92vw';
    painel.style.zIndex = '2147483647';
    painel.style.padding = '0';
    painel.style.textAlign = 'center';
    painel.style.background = '#9c493b';
    painel.style.border = '2px solid #6e3025';
    painel.style.borderRadius = '8px';
    painel.style.color = '#ffffff';
    painel.style.boxShadow = '0 12px 36px rgba(0, 0, 0, 0.85)';
    painel.style.overflow = 'hidden';

    painel.innerHTML = `
      <div style="background: #80392d; border-bottom: 1px solid #6e3025; padding: 10px 14px; display: flex; justify-content: space-between; align-items: center;">
        <h3 style="margin: 0; font-size: 12px; color: #ffe9a8; text-transform: uppercase; font-weight: 800;">
          /RATE — MERCADO (COINS + GEMAS)
        </h3>
        <span style="font-size: 10.5px; color: #fca5a5; font-weight: bold; background: rgba(239, 68, 68, 0.2); padding: 2px 7px; border-radius: 4px; white-space: nowrap;">
          Carregando...
        </span>
      </div>
      <div style="padding: 20px 16px; background: #9c493b;">
        <p id="pir-loading-status" style="font-size: 12.5px; color: #ffffff; margin: 0 0 15px 0; text-align: center; font-weight: 600;">Analisando o mercado para <b>${nomePokemon}</b>...</p>
        <div style="width: 100%; background: #2e1a24; height: 8px; border-radius: 4px; overflow: hidden; border: 1px solid #522131;">
          <div id="pir-loading-bar" style="width: 2%; background: linear-gradient(90deg, #f59e0b, #fef08a, #f472b6); height: 100%; transition: width 0.3s ease;"></div>
        </div>
      </div>
    `;
    document.body.appendChild(painel);
  }

  function atualizarStatusCarregamento(textoStatus, progressoPct) {
    const statusEl = document.querySelector('#pir-loading-status');
    const barEl = document.querySelector('#pir-loading-bar');
    if (statusEl) statusEl.innerHTML = `<span style="color: #ffe9a8;">[${faseAnalise.rotulo}]</span> ${textoStatus}`;
    if (barEl) {
      const geral = ((faseAnalise.idx * 100) + Math.min(100, progressoPct)) / faseAnalise.total;
      barEl.style.width = `${Math.max(2, Math.round(geral))}%`;
    }
  }

  function extrairDadosDaPaginaAtual(especieProcurada, isShinyMeu, moedaDesejada, ofertasAcc, numeroPagina) {
    try {
      const especieLower = especieProcurada.toLowerCase();
      const cards = document.querySelectorAll('.cm-card');
      let novosEncontrados = 0;

      cards.forEach((card, idxSlot) => {
        try {
          const linhas = (card.innerText || '').split('\n').map(l => l.trim()).filter(Boolean);
          if (linhas.length < 5) return;

          const textoCompleto = card.innerText.toLowerCase();
          
          const nomeNoCard = linhas.find(l => l.toLowerCase().includes(especieLower)) || '';
          if (!nomeNoCard) return;

          const isShinyAnuncio = textoCompleto.includes('shiny');
          if (isShinyAnuncio !== isShinyMeu) return;

          const linhaNv = linhas.find(l => /^Nv\s*\d+/i.test(l)) || '';
          const matchNv = linhaNv.match(/\d+/);
          const nivelNum = matchNv ? parseInt(matchNv[0], 10) : 80;

          const linhaPot = linhas.find(l => /^P[1-5]/i.test(l)) || '';
          const matchPot = linhaPot.match(/[1-5]/);
          const potenciaNum = matchPot ? parseInt(matchPot[0], 10) : 1;

          const linhaIv = linhas.find(l => /^IV\s*\d+/i.test(l)) || '';
          const matchIv = linhaIv.match(/\d+/);
          const ivSomadoVal = matchIv ? parseInt(matchIv[0], 10) : 100;

          const linhaQ = linhas.find(l => /^Q\s*[\d\.,]+/i.test(l)) || '';
          const matchQ = linhaQ.match(/[\d\.,]+/);
          const qualidadeVal = matchQ ? parseFloat(matchQ[0].replace(/\./g, '').replace(',', '.')) : 1.350;

          const linhaVend = linhas.find(l => /^de\s+/i.test(l)) || '';
          let vendedorReal = linhaVend ? linhaVend.replace(/^de\s+/i, '').trim() : '';

          if (!vendedorReal) {
            const idxComprar = linhas.findIndex(l => l.toLowerCase() === 'comprar');
            if (idxComprar > 0) vendedorReal = linhas[idxComprar - 1];
          }

          if (!vendedorReal || vendedorReal.includes('Na feira')) vendedorReal = 'Anunciante';

          const htmlCard = card.innerHTML || '';
          const isGema = htmlCard.includes('gem') || htmlCard.includes('diamond') || htmlCard.includes('pink') || card.innerText.includes('💎');
          const moedaCard = isGema ? 'gemas' : 'gold';

          if (moedaCard !== moedaDesejada) return;

          let precoVal = 0;
          const idxVend = linhas.findIndex(l => l === linhaVend);
          if (idxVend > 0) {
            const possivelPrecoStr = linhas[idxVend - 1];
            precoVal = parsePrecoMercado(possivelPrecoStr);
          }

          if (precoVal === 0) {
            for (let i = 0; i < linhas.length; i++) {
              const l = linhas[i];
              if (/\d+([.,]\d+)?\s*M?/i.test(l) && (l.includes('M') || l.length <= 10) && !l.includes('Nv') && !l.includes('IV') && !l.includes('Q')) {
                const parsed = parsePrecoMercado(l);
                if (parsed > 0) {
                  precoVal = parsed;
                  break;
                }
              }
            }
          }

          const imgEl = card.querySelector('img[src*="creatures"], img[src*="pokemon"]');
          const spriteSrc = imgEl ? imgEl.src : '';

          if (precoVal > 0) {
            ofertasAcc.push({
              especie: especieProcurada,
              preco: precoVal,
              moeda: moedaCard,
              level: nivelNum,
              potencia: potenciaNum,
              qualidade: qualidadeVal,
              ivSomado: ivSomadoVal,
              vendedor: vendedorReal,
              sprite: spriteSrc,
              pagina: numeroPagina,
              slotIndex: idxSlot,
              cardElement: card,
              ivs: { hp: 16, atk: 16, def: 16, spAtk: 16, spDef: 16, speed: 16 }
            });
            novosEncontrados++;
          }
        } catch (innerErr) {}
      });

      return novosEncontrados;
    } catch (e) {
      return 0;
    }
  }

  async function varrerTodasAsPaginasAutomaticamente(especieProcurada, isShinyMeu, moedaDesejada) {
    const ofertas = [];
    let paginaAtual = 1;
    let totalPaginas = 1;

    const containerPaginacao = document.querySelector('.cm-paginacao, .paginacao, .cm-pag-container');
    const elementosTextoPaginacao = containerPaginacao 
      ? Array.from(containerPaginacao.querySelectorAll('*')) 
      : Array.from(document.querySelectorAll('.cm-pag, button, span')).filter(el => /\d+\s*de\s*\d+/i.test(el.innerText || ''));

    const elTexto = elementosTextoPaginacao.find(el => /\d+\s*de\s*\d+/i.test(el.innerText || ''));

    if (elTexto) {
      const matchTotal = elTexto.innerText.match(/\d+\s*de\s*(\d+)/i);
      if (matchTotal) {
        const parsedVal = parseInt(matchTotal[1], 10);
        totalPaginas = (parsedVal > 0 && parsedVal < 200) ? parsedVal : 1;
      }
    }

    extrairDadosDaPaginaAtual(especieProcurada, isShinyMeu, moedaDesejada, ofertas, paginaAtual);
    atualizarStatusCarregamento(`Analisando o mercado <b>${paginaAtual} de ${totalPaginas}</b>... (${ofertas.length} ofertas)`, Math.round((1 / totalPaginas) * 100));

    while (paginaAtual < totalPaginas) {
      const botoesPag = Array.from(document.querySelectorAll('button.cm-pag, .cm-pag, .btn-paginacao'));
      const btnAvancar = botoesPag.length > 0 ? botoesPag[botoesPag.length - 1] : null;

      if (!btnAvancar) break;

      btnAvancar.click();
      paginaAtual++;
      
      await new Promise(r => setTimeout(r, 450));

      extrairDadosDaPaginaAtual(especieProcurada, isShinyMeu, moedaDesejada, ofertas, paginaAtual);
      const progresso = Math.round((paginaAtual / totalPaginas) * 100);
      atualizarStatusCarregamento(`Analisando o mercado <b>${paginaAtual} de ${totalPaginas}</b>... (${ofertas.length} ofertas)`, progresso);
    }

    atualizarStatusCarregamento(`<b>Processando dados das ofertas...</b>`, 95);
    await new Promise(r => setTimeout(r, 500));

    const unicas = [];
    const chaves = new Set();
    for (const o of ofertas) {
      const chave = `${o.vendedor}-${o.preco}-${o.moeda}-${o.level}-${o.potencia}-${o.ivSomado}`;
      if (!chaves.has(chave)) {
        chaves.add(chave);
        unicas.push(o);
      }
    }

    return { ofertas: unicas, paginaFinalAlcancada: paginaAtual };
  }

  async function navegarAteAnuncioEVerFicha(paginaDestino, slotDestino, paginaAtualNoMomento) {
    let paginaAtual = paginaAtualNoMomento;

    while (paginaAtual > paginaDestino) {
      const botoesPag = Array.from(document.querySelectorAll('button.cm-pag, .cm-pag, .btn-paginacao'));
      const btnVoltar = botoesPag.length > 0 ? botoesPag[0] : null;
      if (!btnVoltar) break;

      btnVoltar.click();
      paginaAtual--;
      await new Promise(r => setTimeout(r, 500));
    }

    while (paginaAtual < paginaDestino) {
      const botoesPag = Array.from(document.querySelectorAll('button.cm-pag, .cm-pag, .btn-paginacao'));
      const btnAvancar = botoesPag.length > 0 ? botoesPag[botoesPag.length - 1] : null;
      if (!btnAvancar) break;

      btnAvancar.click();
      paginaAtual++;
      await new Promise(r => setTimeout(r, 500));
    }

    await new Promise(r => setTimeout(r, 900));

    const cardsNaTela = document.querySelectorAll('.cm-card');
    if (cardsNaTela && cardsNaTela[slotDestino]) {
      const cardEscolhido = cardsNaTela[slotDestino];
      let elementoFicha = cardEscolhido.querySelector('.cm-ficha');
      
      if (!elementoFicha) {
        await new Promise(r => setTimeout(r, 400));
        elementoFicha = cardEscolhido.querySelector('.cm-ficha');
      }

      if (elementoFicha) {
        elementoFicha.click();
        await new Promise(r => setTimeout(r, 800));
      }
    }
    return paginaAtual;
  }

  async function fecharFichaEMercado() {
    const btnFichaReal = Array.from(document.querySelectorAll('#ficha button#modal-fechar, .modal button#modal-fechar, [class*="ficha"] button#modal-fechar, button')).filter(el => el.offsetParent !== null && (el.innerText.includes('×') || el.id === 'modal-fechar')).pop();

    if (btnFichaReal) {
      btnFichaReal.click();
      await new Promise(r => setTimeout(r, 350));
    }

    const btnMercadoReal = document.querySelector('#modal-fechar');
    if (btnMercadoReal && btnMercadoReal.offsetParent !== null) {
      btnMercadoReal.click();
      await new Promise(r => setTimeout(r, 350));
    }
  }

  // Bloco "anúncio de referência + comparativo de atributos" de uma moeda.
  function blocoComparativoMercadoHTML(dados, moedaDesejada) {
    const escolhe = dados.escolhido;
    let blocoComparativoHTML = '';

    const corPrecoAnuncio = moedaDesejada === 'gold' ? '#fef08a' : '#f472b6';
    const corPrecoSugerido = moedaDesejada === 'gold' ? '#fef08a' : '#f472b6';

    if (escolhe) {
      const estatisticas = [
        { nome: 'HP', meu: dados.ivsMeus.hp, rmt: escolhe.ivs.hp },
        { nome: 'ATK', meu: dados.ivsMeus.atk, rmt: escolhe.ivs.atk },
        { nome: 'DEF', meu: dados.ivsMeus.def, rmt: escolhe.ivs.def },
        { nome: 'SPATK', meu: dados.ivsMeus.spAtk, rmt: escolhe.ivs.spAtk },
        { nome: 'SPDEF', meu: dados.ivsMeus.spDef, rmt: escolhe.ivs.spDef },
        { nome: 'SPEED', meu: dados.ivsMeus.speed, rmt: escolhe.ivs.speed }
      ];

      let barrasHtml = estatisticas.map(st => {
        const pctMeu = Math.min(100, Math.max(0, Math.round((st.meu / 32) * 100)));
        const pctRmt = Math.min(100, Math.max(0, Math.round((st.rmt / 32) * 100)));
        const corMeu = getCorMedidor(st.meu);
        const corRmt = getCorMedidor(st.rmt);

        return `
          <div style="margin-bottom: 6px;">
            <div style="font-size: 11px; font-weight: 700; color: #ffe9a8; margin-bottom: 2px; text-transform: uppercase; letter-spacing: 0.5px;">${st.nome}</div>
            <div style="display: grid; grid-template-columns: 1fr 1px 1fr; gap: 12px; align-items: center;">
              
              <div style="display: flex; align-items: center; gap: 8px;">
                <div style="background: rgba(0,0,0,0.4); height: 7px; border-radius: 3px; flex: 1;">
                  <div style="background: ${corMeu}; height: 100%; border-radius: 3px; width: ${pctMeu}%;"></div>
                </div>
                <div style="font-size: 11px; color: ${corMeu}; font-weight: bold; width: 36px; text-align: right;">${st.meu}/32</div>
              </div>

              <div style="background: rgba(255, 255, 255, 0.25); height: 100%; min-height: 16px; width: 1px;"></div>

              <div style="display: flex; align-items: center; gap: 8px;">
                <div style="background: rgba(0,0,0,0.4); height: 7px; border-radius: 3px; flex: 1;">
                  <div style="background: ${corRmt}; height: 100%; border-radius: 3px; width: ${pctRmt}%;"></div>
                </div>
                <div style="font-size: 11px; color: ${corRmt}; font-weight: bold; width: 36px; text-align: right;">${st.rmt}/32</div>
              </div>

            </div>
          </div>
        `;
      }).join('');

      blocoComparativoHTML = `
        <div style="background: #2e1a24; border: 1.5px solid #522131; border-radius: 8px; padding: 14px; margin-top: 8px; box-shadow: inset 0 2px 6px rgba(0,0,0,0.4);">
          <div style="display: flex; justify-content: space-between; align-items: center; border-bottom: 1px solid rgba(255,255,255,0.15); padding-bottom: 8px; margin-bottom: 12px;">
            <span style="font-weight: 800; color: #ffe9a8; font-size: 12px; text-transform: uppercase; letter-spacing: 0.5px;">⚔️ ANÚNCIO REFERÊNCIA (${moedaDesejada === 'gold' ? 'COINS' : 'GEMAS'})</span>
            <span style="color: #ffffff; font-size: 11.5px;">VENDEDOR: <b style="color: #fff;">${escolhe.vendedor}</b> | PREÇO: <b style="color: ${corPrecoAnuncio};">${escolhe.precoFmt}</b></span>
          </div>

          <div style="display: grid; grid-template-columns: 1fr 1px 1fr; gap: 12px; background: rgba(0,0,0,0.35); padding: 10px 14px; border-radius: 6px; margin-bottom: 14px; align-items: center;">
            
            <div style="font-size: 12px; line-height: 1.4; color: #ffffff;">
              <b style="color: #38bdf8; font-size: 13px; display: inline-block; margin-bottom: 2px;">Seu ${dados.especieNome}</b><br>
              Lvl: <b>${dados.nivel}</b> &nbsp;|&nbsp; P: <b>P${dados.potencia}</b> &nbsp;|&nbsp; Q: <b>${dados.qualidadeMeu.toFixed(3).replace('.', ',')}</b> &nbsp;|&nbsp; IV: <b>${dados.ivSomadoMeu}</b>
            </div>

            <div style="background: rgba(255, 255, 255, 0.3); height: 100%; min-height: 44px; width: 1px;"></div>

            <div style="font-size: 12px; line-height: 1.4; color: #ffffff; padding-left: 4px;">
              <b style="color: #6fd08a; font-size: 13px; display: inline-block; margin-bottom: 2px;">Anúncio de ${escolhe.vendedor}</b><br>
              Lvl: <b>${escolhe.level || '?'}</b> &nbsp;|&nbsp; P: <b>P${escolhe.potencia || 1}</b> &nbsp;|&nbsp; Q: <b>${(escolhe.qualidade || 1.350).toFixed(3).replace('.', ',')}</b> &nbsp;|&nbsp; IV: <b>${escolhe.ivSomadoReal || escolhe.ivSomado}</b>
            </div>

          </div>

          <div>
            <div style="font-size: 11px; font-weight: 700; color: #ffe9a8; margin-bottom: 10px; text-transform: uppercase; text-align: center; letter-spacing: 0.5px;">Comparativo de Atributos (Seu vs Anúncio):</div>
            ${barrasHtml}
          </div>
        </div>
      `;
    }
    return blocoComparativoHTML;
  }
  function mostrarModalMercadoDuplo(meuPoke, resultados) {
    fecharPainelMercado();

    const overlay = document.createElement('div');
    overlay.id = 'pir-overlay-modal';
    overlay.style.position = 'fixed';
    overlay.style.top = '0';
    overlay.style.left = '0';
    overlay.style.width = '100vw';
    overlay.style.height = '100vh';
    overlay.style.background = 'rgba(0, 0, 0, 0.65)';
    overlay.style.zIndex = '999998';
    overlay.style.pointerEvents = 'auto';
    overlay.onclick = (e) => {
      e.preventDefault();
      e.stopPropagation();
      fecharPainelMercado();
    };
    document.body.appendChild(overlay);

    const painel = document.createElement('div');
    painel.id = 'pir-painel-resumo';
    painel.style.position = 'fixed';
    painel.style.top = '50%';
    painel.style.left = '50%';
    painel.style.transform = 'translate(-50%, -50%)';
    painel.style.width = '720px';
    painel.style.maxWidth = '92vw';
    painel.style.maxHeight = '85vh';
    painel.style.overflowY = 'auto';
    painel.style.zIndex = '999999';
    painel.style.background = '#9c493b';
    painel.style.border = '2px solid #6e3025';
    painel.style.borderRadius = '8px';
    painel.style.padding = '0';
    painel.style.color = '#ffffff';
    painel.style.boxShadow = '0 12px 36px rgba(0, 0, 0, 0.85)';
    painel.onclick = (e) => { e.stopPropagation(); };

    const rotulo = (moeda) => (moeda === 'gold' ? 'Coins' : 'Gemas');
    const cor = (moeda) => (moeda === 'gold' ? '#fef08a' : '#f472b6');

    // Resumo lado a lado: o preço sugerido de cada mercado
    const cartoes = resultados.map((r) => {
      let corpo;
      if (r.erro) {
        corpo = `<div style="font-size: 13px; color: #fca5a5; margin-top: 6px;">Não foi possível analisar.</div>`;
      } else if (r.vazio) {
        corpo = `<div style="font-size: 13px; color: #f1f5f9; margin-top: 6px;">Sem ofertas ativas deste pokémon.</div>`;
      } else {
        corpo = `
          <div style="font-size: 20px; font-weight: bold; margin: 4px 0 4px 0; color: ${cor(r.moeda)};">${r.dados.precoSugerido}</div>
          <div style="font-size: 11px; color: #f1f5f9; opacity: .85;">Referência: ${r.dados.escolhido.precoFmt} · ${r.dados.totalValidos} anúncios</div>`;
      }
      return `
        <div style="background: #2e1a24; border: 1px solid #522131; border-radius: 6px; padding: 12px; text-align: left;">
          <b style="font-size: 12px; text-transform: uppercase; color: #ffe9a8;">${r.moeda === 'gold' ? 'Coins Sugeridos' : 'Gemas Sugeridas'}</b>
          ${corpo}
        </div>`;
    }).join('');

    // Detalhe de cada mercado (comparativo de atributos com o anúncio de referência)
    const detalhes = resultados.filter((r) => r.dados).map((r) => blocoComparativoMercadoHTML(r.dados, r.moeda)).join('');

    painel.innerHTML = `
      <div style="position: sticky; top: 0; background: #80392d; border-bottom: 1px solid #6e3025; padding: 10px 14px; z-index: 100; display: flex; justify-content: space-between; align-items: center; border-top-left-radius: 8px; border-top-right-radius: 8px;">
        <h3 style="margin: 0; font-size: 13px; color: #ffffff; font-weight: 800;">/rate — Análise de Mercado (Coins + Gemas)</h3>
        <button id="pir-btn-fechar-mercado" type="button" style="background: #ef4444; border: none; color: #fff; width: 24px; height: 24px; border-radius: 4px; font-weight: bold; cursor: pointer; display: flex; align-items: center; justify-content: center; font-size: 14px;">×</button>
      </div>

      <div style="padding: 12px; display: flex; flex-direction: column; gap: 8px; background: #9c493b;">
        <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 10px;">${cartoes}</div>
        <div style="font-size: 12px; color: #f1f5f9; line-height: 1.5;">
          💡 <i>Sugestão baseada em dados do mercado (Potência, IVs e Qualidade), nível e perfil de golpes. Use como referência para anunciar seu <b>${meuPoke.nome}</b>; o valor final fica a critério do vendedor!</i>
        </div>
        ${detalhes}
      </div>
    `;

    document.body.appendChild(painel);

    document.querySelector('#pir-btn-fechar-mercado').onclick = (e) => {
      e.preventDefault();
      e.stopPropagation();
      fecharPainelMercado();
    };
  }

  // Analisa o mercado de uma moeda. Devolve { moeda, dados } ou { moeda, vazio: true }; não mostra tela.
  async function coletarAnaliseMercado(moedaDesejada, meuPoke) {
      const nomeBuscaMercado = meuPoke.nome;
      const isShinyMeu = meuPoke.nome.toLowerCase().includes('shiny');

      const btnAbrirMercadoJogo = Array.from(document.querySelectorAll('button, div, a')).find(el => {
        const t = (el.innerText || '').trim().toUpperCase();
        return t === 'RMT' || t === 'MERCADO' || el.classList.contains('btn-rmt');
      });

      if (btnAbrirMercadoJogo) {
        btnAbrirMercadoJogo.dispatchEvent(new MouseEvent('click', { view: window, bubbles: true, cancelable: true }));
      }

      await new Promise(r => setTimeout(r, 800));

      const btnTabPokemon = Array.from(document.querySelectorAll('div, button, span, a')).find(el => {
        const t = (el.innerText || '').trim().toLowerCase();
        return t === 'pokemon' && el.offsetParent !== null;
      });

      if (btnTabPokemon) {
        btnTabPokemon.dispatchEvent(new MouseEvent('click', { view: window, bubbles: true, cancelable: true }));
        await new Promise(r => setTimeout(r, 600));
      }

      const textoBotaoMoedaAlvo = moedaDesejada === 'gold' ? 'Coins' : 'Gemas';
      const botoesMoedaJogo = Array.from(document.querySelectorAll('div, button, span, a')).filter(el => {
        const t = (el.innerText || '').trim();
        return t === 'Coins' || t === 'Gemas';
      });
      const btnMoedaAlvo = botoesMoedaJogo.find(el => (el.innerText || '').trim() === textoBotaoMoedaAlvo);
      if (btnMoedaAlvo) {
        btnMoedaAlvo.click();
        await new Promise(r => setTimeout(r, 500));
      }

      const todosElementos = Array.from(document.querySelectorAll('label, div, span, input'));
      const elementoAgregar = todosElementos.find(el => {
        const txt = (el.innerText || '').toLowerCase();
        return txt.includes('agregar espécies') || txt.includes('agregar especies');
      });

      if (elementoAgregar) {
        const checkbox = elementoAgregar.querySelector('input[type="checkbox"]') || elementoAgregar.querySelector('input');
        if (checkbox && !checkbox.checked) {
          checkbox.click();
          checkbox.dispatchEvent(new Event('change', { bubbles: true }));
        } else if (!checkbox) {
          elementoAgregar.click();
        }
        await new Promise(r => setTimeout(r, 600));
      }

      const inputBuscaMercado = document.querySelector('#cm-busca') || Array.from(document.querySelectorAll('input')).find(input => {
        const ph = (input.placeholder || '').toLowerCase();
        const id = (input.id || '').toLowerCase();
        return id === 'cm-busca' || ph.includes('buscar pokemon') || ph.includes('buscar pokémon');
      });

      if (inputBuscaMercado) {
        inputBuscaMercado.focus();
        const nativeInputValueSetter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, "value").set;
        nativeInputValueSetter.call(inputBuscaMercado, nomeBuscaMercado);
        inputBuscaMercado.dispatchEvent(new Event('input', { bubbles: true }));
        inputBuscaMercado.dispatchEvent(new Event('change', { bubbles: true }));
        inputBuscaMercado.dispatchEvent(new KeyboardEvent('keyup', { bubbles: true, key: 'Enter', code: 'Enter', keyCode: 13 }));
        await new Promise(r => setTimeout(r, 900));
      }

      const cardsMercado = Array.from(document.querySelectorAll('.cm-card'));
      let cardAlvo = cardsMercado.find(c => {
        const textoCard = (c.innerText || '').toLowerCase();
        return textoCard.split('\n').map(l => l.trim()).includes(nomeBuscaMercado.toLowerCase());
      }) || cardsMercado[0];

      if (cardAlvo) {
        const btnVerOfertasEspecifico = Array.from(cardAlvo.querySelectorAll('button, div, a')).find(el => {
          const txt = (el.innerText || el.textContent || '').trim().toLowerCase();
          return (txt.includes('ofertas') || txt.includes('ver ofertas') || txt.includes('abrir')) && !txt.includes('dm');
        }) || cardAlvo.querySelector('button.cm-btn:not(.comprar):not(.cm-dm)');

        if (btnVerOfertasEspecifico) {
          btnVerOfertasEspecifico.click();
          await new Promise(r => setTimeout(r, 900));
        }
      }

      const dadosColetados = await varrerTodasAsPaginasAutomaticamente(nomeBuscaMercado, isShinyMeu, moedaDesejada);
      const ofertasBrutas = dadosColetados.ofertas;
      let paginaAtualNaTela = dadosColetados.paginaFinalAlcancada;

      if (ofertasBrutas.length === 0) {
        await fecharFichaEMercado();
        return { moeda: moedaDesejada, vazio: true };
      }

      let melhorIndiceNoMercado = 0;
      let menorDistancia = Infinity;

      ofertasBrutas.forEach((item, idx) => {
        const diffPot = Math.abs((item.potencia || 1) - meuPoke.potencia);
        const diffQual = Math.abs((item.qualidade || 1.350) - meuPoke.qualidade);
        const diffIv = Math.abs((item.ivSomado || 100) - meuPoke.ivSomado);
        const dist = (diffPot * 300) + (diffQual * 100) + (diffIv * 2.0);

        if (dist < menorDistancia) {
          menorDistancia = dist;
          melhorIndiceNoMercado = idx;
        }
      });

      const inicio = Math.max(0, melhorIndiceNoMercado - 3);
      const fim = Math.min(ofertasBrutas.length, melhorIndiceNoMercado + 4);
      const vizinhanca = ofertasBrutas.slice(inicio, fim);

      for (let i = 0; i < vizinhanca.length; i++) {
        const anuncio = vizinhanca[i];
        atualizarStatusCarregamento(`Analisando detalhes dos anúncios... <b>(${i + 1} de ${vizinhanca.length})</b>`, 80 + Math.round((i / vizinhanca.length) * 15));
        
        paginaAtualNaTela = await navegarAteAnuncioEVerFicha(anuncio.pagina, anuncio.slotIndex, paginaAtualNaTela);

        anuncio.ivs = {
          hp: lerIvEstrito('HP'),
          atk: lerIvEstrito('ATK'),
          def: lerIvEstrito('DEF'),
          spAtk: lerIvEstrito('SP.ATK'),
          spDef: lerIvEstrito('SP.DEF'),
          speed: lerIvEstrito('SPD')
        };
        anuncio.ivSomadoReal = Object.values(anuncio.ivs).reduce((a, b) => a + b, 0);

        const btnFichaLoop = Array.from(document.querySelectorAll('#ficha button#modal-fechar, .modal button#modal-fechar, [class*="ficha"] button#modal-fechar, button')).filter(el => el.offsetParent !== null && (el.innerText.includes('×') || el.id === 'modal-fechar')).pop();
        if (btnFichaLoop) btnFichaLoop.click();

        await new Promise(r => setTimeout(r, 400));
      }

      await fecharFichaEMercado();
      await new Promise(r => setTimeout(r, 400));

      const escolhido = ofertasBrutas[melhorIndiceNoMercado];

      const poderMeu = calcularFatorPoderOfensivoPonderado(meuPoke.ivs, meuPoke.qualidade, meuPoke.potencia, meuPoke.perfilGolpes);
      const poderEscolhido = calcularFatorPoderOfensivoPonderado(
        escolhido.ivs || { hp: 16, atk: 16, def: 16, spAtk: 16, spDef: 16, speed: 16 },
        escolhido.qualidade || 1.350,
        escolhido.potencia || 1,
        meuPoke.perfilGolpes
      );

      const razaoPoder = poderMeu / poderEscolhido;
      let precoSugeridoBase = escolhido.preco * razaoPoder;

      const nivelAnuncioRef = escolhido.level || 80;
      if (meuPoke.nivel > nivelAnuncioRef) {
        const diffNivel = meuPoke.nivel - nivelAnuncioRef;
        const fatorBonusNivel = 1 + (diffNivel * 0.0005);
        precoSugeridoBase *= fatorBonusNivel;
      }

      if (meuPoke.potencia < (escolhido.potencia || 1)) {
        const tetoRespeito = escolhido.preco * 1.15;
        precoSugeridoBase = Math.min(precoSugeridoBase, tetoRespeito);
      }

      const precoFinalSugerido = Math.max(1, Math.round(precoSugeridoBase));
      const precoFmtAmigavel = formatarPrecoMoedaAmigavel(escolhido.preco);
      const precoSugeridoAmigavel = formatarPrecoMoedaAmigavel(precoFinalSugerido);

      const sufixoValorFinal = moedaDesejada === 'gold' ? `Coins ${iconeCoinHtml}` : `Gemas ${iconeGemaRosaHtml}`;

      return { moeda: moedaDesejada, dados: {
        nome: meuPoke.nome,
        especieNome: nomeBuscaMercado,
        nivel: meuPoke.nivel,
        potencia: meuPoke.potencia,
        qualidadeMeu: meuPoke.qualidade,
        ivSomadoMeu: meuPoke.ivSomado,
        ivsMeus: meuPoke.ivs,
        totalValidos: ofertasBrutas.length,
        amostraTamanho: vizinhanca.length,
        escolhido: {
          ...escolhido,
          precoFmt: `${precoFmtAmigavel} ${sufixoValorFinal}`
        },
        precoSugerido: `${precoSugeridoAmigavel} ${sufixoValorFinal}`
      } };
  }

  // Roda Coins e Gemas, uma depois da outra (as duas usam a mesma tela do jogo), e mostra os dois resultados.
  async function executarAnaliseDupla() {
    try {
      const meuPoke = meuPokemonMemoria || capturarMeuPokemonNaMemoria();
      if (!meuPoke) {
        alert('Erro ao identificar o seu Pokémon na tela.');
        return;
      }

      mostrarModalCarregamento(meuPoke.nome);

      const moedas = [['gold', 'Coins'], ['gemas', 'Gemas']];
      const resultados = [];
      for (let i = 0; i < moedas.length; i++) {
        const [moeda, nome] = moedas[i];
        faseAnalise = { idx: i, total: moedas.length, rotulo: nome };
        atualizarStatusCarregamento('Abrindo o mercado...', 5);
        try {
          resultados.push(await coletarAnaliseMercado(moeda, meuPoke));
        } catch (e) {
          console.error(`[ /rate Mercado ] Erro na análise de ${nome}:`, e);
          await fecharFichaEMercado();
          resultados.push({ moeda, erro: true });
        }
        await new Promise(r => setTimeout(r, 500));
      }

      mostrarModalMercadoDuplo(meuPoke, resultados);
    } catch (e) {
      console.error('[ /rate Mercado ] Erro crítico:', e);
      fecharPainelMercado();
      alert('Erro ao processar análise do mercado.');
    }
  }
})(globalThis);
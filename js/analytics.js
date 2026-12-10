/* ============================================================
   Aurora — métricas locais (PRD §9 · Indicadores de sucesso)
   Registra eventos no localStorage para leitura da equipe:
   Metricas.resumo() no console do navegador.
   Nada é enviado para servidores externos.
   ============================================================ */

const Metricas = {
  chave: 'aurora_metricas',
  limite: 1000,

  dispositivo() {
    const w = window.innerWidth || 0;
    if (w <= 600) return 'celular';
    if (w <= 940) return 'tablet';
    return 'desktop';
  },

  pagina() {
    const nome = document.body.dataset.pagina;
    const arquivo = location.pathname.split('/').pop() || 'index.html';
    return nome ? arquivo + ':' + nome : arquivo;
  },

  _ler() {
    try {
      const v = JSON.parse(localStorage.getItem(this.chave));
      if (v && Array.isArray(v.eventos)) return v;
    } catch { /* silencioso */ }
    return { eventos: [], contagens: {} };
  },

  registrar(evento, dados) {
    try {
      const base = this._ler();
      base.eventos.push(Object.assign({
        e: evento,
        t: Date.now(),
        p: this.pagina(),
        d: this.dispositivo()
      }, dados || {}));
      if (base.eventos.length > this.limite) {
        base.eventos = base.eventos.slice(-this.limite);
      }
      base.contagens[evento] = (base.contagens[evento] || 0) + 1;
      localStorage.setItem(this.chave, JSON.stringify(base));
    } catch { /* modo privado / cota — silencioso */ }
  },

  /* Resumo agregado para a equipe da loja */
  resumo() {
    const base = this._ler();
    const porPagina = {};
    const porDispositivo = {};
    let carrinhoAberto = 0;

    base.eventos.forEach(ev => {
      porPagina[ev.p] = (porPagina[ev.p] || 0) + 1;
      porDispositivo[ev.d] = (porDispositivo[ev.d] || 0) + 1;
      if (ev.e === 'carrinho_visualizado') carrinhoAberto++;
    });

    return {
      contagens: Object.assign({}, base.contagens),
      visitasPorPagina: porPagina,
      eventosPorDispositivo: porDispositivo,
      carrinhoAbertoSemCompra: carrinhoAberto,
      totalEventos: base.eventos.length
    };
  },

  limpar() {
    try { localStorage.removeItem(this.chave); } catch { /* silencioso */ }
  }
};

/* ---------- Eventos automáticos ---------- */
document.addEventListener('DOMContentLoaded', () => {
  Metricas.registrar('visita');

  // visualizações de produto (clique em qualquer card/link)
  document.addEventListener('click', e => {
    const link = e.target.closest('a[href*="produto.html"]');
    if (link) {
      let id = '';
      try { id = new URL(link.href, location.href).searchParams.get('id') || ''; } catch { /* silencioso */ }
      Metricas.registrar('produto_visto', { id: id });
    }
  }, true);

  // cliques no WhatsApp
  const whats = document.getElementById('whats');
  if (whats) whats.addEventListener('click', () => Metricas.registrar('whatsapp_clicado'));

  // itens que permanecem na sacola ao sair (abandono aproximado)
  window.addEventListener('beforeunload', () => {
    try {
      const itens = JSON.parse(localStorage.getItem('aurora_carrinho') || '[]');
      if (itens.length) Metricas.registrar('sacola_nao_finalizada', { itens: itens.length });
    } catch { /* silencioso */ }
  });
});

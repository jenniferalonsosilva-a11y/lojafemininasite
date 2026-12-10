/* Aurora — página de favoritos */
(function () {
  "use strict";

  var elGrade = document.getElementById("fav-grade");
  var elVazio = document.getElementById("fav-vazio");
  var elContagem = document.getElementById("fav-contagem");
  var elEsvaziar = document.getElementById("fav-esvaziar");

  function ids() { return Favoritos.lista(); }

  function render() {
    var lista = ids().map(acharProduto).filter(Boolean);
    var n = lista.length;

    elContagem.innerHTML = "<strong>" + n + "</strong> " +
      (n === 1 ? "peça salva" : "peças salvas");

    if (!n) {
      elVazio.hidden = false;
      elGrade.innerHTML = "";
      elEsvaziar.hidden = true;
      return;
    }

    elVazio.hidden = true;
    elEsvaziar.hidden = false;
    elGrade.innerHTML = lista.map(cardProduto).join("");
    ligarFavoritos(elGrade);
    Metricas.registrar("favoritos_visualizados", { qtd: n });
  }

  if (elEsvaziar) {
    elEsvaziar.addEventListener("click", function () {
      Store.gravar(FAVORITOS_CHAVE, []);
      UI.atualizarContadorFavoritos();
      render();
      toast("Lista de favoritos esvaziada");
    });
  }

  // atualiza a contagem quando um favorito é removido pelo próprio card
  document.addEventListener("click", function (e) {
    if (e.target.closest("[data-fav]")) {
      setTimeout(UI.atualizarContadorFavoritos, 0);
      setTimeout(render, 0);
    }
  });

  render();
})();

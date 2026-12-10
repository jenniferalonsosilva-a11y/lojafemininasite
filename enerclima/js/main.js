/* =========================================================
   Enerclima Serviços — interações do site
   ========================================================= */
(function () {
  "use strict";

  /* ---------- dados de contato ---------- */
  var CONFIG = {
    whatsapp: "5521964155690",           // (21) 96415-5690
    telefone: "+5521964155690",
    email: "contato@enerclima.com.br",
    waze: "https://waze.com/ul?q=Pechincha%2C%20Jacarepagu%C3%A1%20-%20Rio%20de%20Janeiro%20-%20RJ&navigate=yes"
  };

  var $ = function (sel, ctx) { return (ctx || document).querySelector(sel); };
  var $$ = function (sel, ctx) { return Array.prototype.slice.call((ctx || document).querySelectorAll(sel)); };

  /* ---------- links de WhatsApp com mensagem pronta ---------- */
  function montarZap(assunto) {
    var texto = assunto || "Olá! Vim pelo site e gostaria de um orçamento.";
    return "https://wa.me/" + CONFIG.whatsapp + "?text=" + encodeURIComponent(texto);
  }
  $$("[data-whats]").forEach(function (el) {
    el.setAttribute("href", montarZap(el.getAttribute("data-assunto")));
    el.setAttribute("target", "_blank");
    el.setAttribute("rel", "noopener");
  });

  /* ---------- menu móvel ---------- */
  var menu = $("#menu-movel");
  var btnMenu = $("#btn-menu");
  var btnFechar = $("#menu-fechar");
  var fundo = document.createElement("div");
  fundo.className = "fundo-menu";
  document.body.appendChild(fundo);

  function abrirMenu() {
    menu.hidden = false;
    void menu.offsetWidth; // reflow para a transição animar
    menu.classList.add("aberto");
    fundo.classList.add("ativo");
    btnMenu.setAttribute("aria-expanded", "true");
    document.body.style.overflow = "hidden";
    // animação encadeada dos itens
    $$("nav a", menu).forEach(function (a, i) { a.style.transitionDelay = (60 + i * 45) + "ms"; });
  }
  function fecharMenu() {
    menu.classList.remove("aberto");
    fundo.classList.remove("ativo");
    btnMenu.setAttribute("aria-expanded", "false");
    document.body.style.overflow = "";
    $$("nav a", menu).forEach(function (a) { a.style.transitionDelay = "0ms"; });
    setTimeout(function () { if (!menu.classList.contains("aberto")) menu.hidden = true; }, 450);
  }
  if (btnMenu) btnMenu.addEventListener("click", abrirMenu);
  if (btnFechar) btnFechar.addEventListener("click", fecharMenu);
  fundo.addEventListener("click", fecharMenu);
  document.addEventListener("keydown", function (e) {
    if (e.key === "Escape" && menu.classList.contains("aberto")) fecharMenu();
  });
  $$("a", menu).forEach(function (a) { a.addEventListener("click", fecharMenu); });

  /* ---------- cabeçalho fixo + botão topo ---------- */
  var cabecalho = $("#cabecalho");
  var btnTopo = $("#btn-topo");
  function aoRolar() {
    var y = window.scrollY || 0;
    cabecalho.classList.toggle("fixo", y > 10);
    if (btnTopo) btnTopo.classList.toggle("visivel", y > 600);
  }
  window.addEventListener("scroll", aoRolar, { passive: true });
  aoRolar();

  /* ---------- animações de entrada ---------- */
  var animas = $$("[data-anima]");
  if ("IntersectionObserver" in window) {
    var obs = new IntersectionObserver(function (entradas) {
      entradas.forEach(function (ent) {
        if (!ent.isIntersecting) return;
        ent.target.classList.add("visivel");
        obs.unobserve(ent.target);
      });
    }, { threshold: 0.14, rootMargin: "0px 0px -40px 0px" });

    animas.forEach(function (el, i) {
      // escalonamento entre irmãos da mesma grade
      var irmaos = el.parentElement ? Array.prototype.indexOf.call(el.parentElement.children, el) : 0;
      el.style.setProperty("--d", Math.min(irmaos, 5) * 90 + "ms");
      obs.observe(el);
    });
  } else {
    animas.forEach(function (el) { el.classList.add("visivel"); });
  }

  /* ---------- contadores ---------- */
  var contadores = $$(".contador");
  function animarContador(el) {
    if (el.dataset.feito) return;
    el.dataset.feito = "1";
    var alvo = parseFloat(el.getAttribute("data-contador")) || 0;
    var sufixo = el.getAttribute("data-sufixo") || "";
    var divisor = parseFloat(el.getAttribute("data-divisor") || 1);
    var duracao = 1600, inicio = null;
    function passo(ts) {
      if (!inicio) inicio = ts;
      var p = Math.min((ts - inicio) / duracao, 1);
      var suave = 1 - Math.pow(1 - p, 3);
      var valor = alvo * suave / divisor;
      var texto = divisor === 1
        ? Math.round(valor).toLocaleString("pt-BR")
        : valor.toFixed(1);
      el.textContent = texto + sufixo;
      if (p < 1) requestAnimationFrame(passo);
    }
    requestAnimationFrame(passo);
  }
  var faixaNumeros = $(".numeros");
  if ("IntersectionObserver" in window && faixaNumeros && contadores.length) {
    var obsCont = new IntersectionObserver(function (ents) {
      ents.forEach(function (e) {
        if (!e.isIntersecting) return;
        contadores.forEach(animarContador);
        obsCont.disconnect();
      });
    }, { threshold: 0.3 });
    obsCont.observe(faixaNumeros);
    // rede de segurança: se a faixa já passou da tela, mostra o valor final
    setTimeout(function () {
      var r = faixaNumeros.getBoundingClientRect();
      if (r.bottom < 0 || r.top > window.innerHeight) contadores.forEach(animarContador);
    }, 1200);
  } else {
    contadores.forEach(animarContador);
  }

  /* ---------- carrossel de depoimentos ---------- */
  var carrossel = $("#carrossel-depo");
  if (carrossel) {
    var anterior = $("#depo-ant");
    var proximo = $("#depo-prox");
    var passo = function () {
      var card = carrossel.querySelector(".depo");
      return card ? card.getBoundingClientRect().width + 24 : 400;
    };
    if (anterior) anterior.addEventListener("click", function () {
      carrossel.scrollBy({ left: -passo(), behavior: "smooth" });
    });
    if (proximo) proximo.addEventListener("click", function () {
      var fim = carrossel.scrollLeft + carrossel.clientWidth >= carrossel.scrollWidth - 8;
      carrossel.scrollTo({ left: fim ? 0 : carrossel.scrollLeft + passo(), behavior: "smooth" });
    });

    // avanço automático (pausa ao passar o mouse)
    var auto = setInterval(function () {
      if (document.hidden) return;
      var fim = carrossel.scrollLeft + carrossel.clientWidth >= carrossel.scrollWidth - 8;
      carrossel.scrollTo({ left: fim ? 0 : carrossel.scrollLeft + passo(), behavior: "smooth" });
    }, 6000);
    ["mouseenter", "touchstart", "focusin"].forEach(function (ev) {
      carrossel.addEventListener(ev, function () { clearInterval(auto); }, { passive: true });
    });
  }

  /* ---------- FAQ: apenas um aberto por vez ---------- */
  var itensFaq = $$(".acordeao details");
  itensFaq.forEach(function (d) {
    d.addEventListener("toggle", function () {
      if (!d.open) return;
      itensFaq.forEach(function (outro) { if (outro !== d) outro.open = false; });
    });
  });

  /* ---------- navegação ativa por seção ---------- */
  var secoes = $$("main section[id]");
  var linksNav = $$(".nav-link");
  if ("IntersectionObserver" in window && secoes.length) {
    var obsSec = new IntersectionObserver(function (ents) {
      ents.forEach(function (e) {
        if (!e.isIntersecting) return;
        linksNav.forEach(function (l) {
          l.classList.toggle("ativo", l.getAttribute("href") === "#" + e.target.id);
        });
      });
    }, { threshold: 0.35 });
    secoes.forEach(function (s) { obsSec.observe(s); });
  }

  /* ---------- toast ---------- */
  var toast = $("#toast");
  var tempoToast;
  function mostrarToast(msg) {
    if (!toast) return;
    toast.textContent = msg;
    toast.classList.add("visivel");
    clearTimeout(tempoToast);
    tempoToast = setTimeout(function () { toast.classList.remove("visivel"); }, 4200);
  }

  /* ---------- formulário de contato ---------- */
  var form = $("#form-contato");
  if (form) {
    var status = $("#form-status");
    var canal = "whatsapp";

    $$("[data-canal]", form).forEach(function (btn) {
      btn.addEventListener("click", function () { canal = btn.getAttribute("data-canal"); });
    });

    function validar() {
      var ok = true;
      ["f-nome", "f-zap", "f-msg"].forEach(function (id) {
        var campo = $("#" + id);
        var vazio = !campo.value.trim();
        campo.classList.toggle("erro", vazio);
        if (vazio) ok = false;
      });
      var email = $("#f-email");
      if (email.value.trim() && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.value.trim())) {
        email.classList.add("erro");
        ok = false;
      } else {
        email.classList.remove("erro");
      }
      return ok;
    }

    form.addEventListener("submit", function (e) {
      e.preventDefault();
      if (!validar()) {
        status.textContent = "Preencha nome, WhatsApp e mensagem para continuar.";
        mostrarToast("Confira os campos destacados.");
        return;
      }

      var nome = $("#f-nome").value.trim();
      var zap = $("#f-zap").value.trim();
      var mail = $("#f-email").value.trim();
      var servico = $("#f-servico").value;
      var msg = $("#f-msg").value.trim();

      var texto =
        "Olá, Enerclima! Meu nome é " + nome + ".%0A" +
        "Serviço de interesse: " + servico + "%0A" +
        "Mensagem: " + msg.replace(/\n/g, "%0A") + "%0A" +
        "Meu contato: " + zap + (mail ? "%0AE-mail: " + mail : "");

      if (canal === "email") {
        var assunto = encodeURIComponent("Orçamento — " + servico + " (" + nome + ")");
        var corpo = [
          "Nome: " + nome,
          "WhatsApp: " + zap,
          "E-mail: " + (mail || "não informado"),
          "Serviço: " + servico,
          "",
          msg
        ].join("\n");
        window.location.href = "mailto:" + CONFIG.email + "?subject=" + assunto + "&body=" + encodeURIComponent(corpo);
        status.textContent = "Abrindo seu aplicativo de e-mail…";
        mostrarToast("Abrindo o e-mail para você.");
      } else {
        window.open(montarZap(decodeURIComponent(texto)), "_blank", "noopener");
        status.textContent = "Abrindo o WhatsApp com sua mensagem pronta…";
        mostrarToast("Mensagem pronta no WhatsApp!");
      }
    });

    // limpa o erro assim que o usuário digita
    $$("input, textarea", form).forEach(function (campo) {
      campo.addEventListener("input", function () { campo.classList.remove("erro"); });
    });
  }

  /* ---------- ano do rodapé ---------- */
  var ano = $("#ano");
  if (ano) ano.textContent = new Date().getFullYear();

})();

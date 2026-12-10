# Projetos — sites institucionais e apps

Repositório com **três sites** (HTML + CSS + JavaScript puro, sem frameworks) e **um app Android**.

| Projeto | Pasta | Descrição | Status |
|---|---|---|---|
| **Aurora** | raiz (`index.html`) | Loja de moda feminina — e-commerce completo com carrinho, favoritos e checkout simulado | ✅ |
| **Espaço D'Liras** | `espaco-dliras/` | Site institucional de salão de festas | ✅ |
| **Enerclima** | `enerclima/` | Landing page de manutenção e instalação de ar-condicionado (WhatsApp, Waze, e-mail) | ✅ |
| **AirPlay TV** | `airplay-tv-receiver/` | App Android/Google TV — receptor de espelhamento do iPhone | ⚠️ em desenvolvimento |

---

## 1 · Aurora — loja de moda feminina

E-commerce de vitrine com visual de boutique: paleta creme/areia/marrom/dourado, tipografia serifada + sans e imagens reais.

| Página | Arquivo | Destaque |
|---|---|---|
| Home | `index.html` | Hero, categorias, novidades, mais vendidas, looks, newsletter |
| Categoria | `categoria.html` | Filtros (tamanho, cor, preço, disponibilidade), chips, ordenação, busca |
| Produto | `produto.html` | Galeria, cores/tamanhos com estoque, guia de medidas, avaliações, aviso de reposição |
| Sacola | `carrinho.html` | Quantidades, cupom `AURORA10`, frete por CEP (grátis > R$ 299), checkout simulado |
| Favoritos | `favoritos.html` | Peças salvas com contagem no cabeçalho em todas as páginas |
| Sobre | `sobre.html` | História e compromissos da marca |
| Atendimento | `atendimento.html` | Entrega, trocas, pagamento, FAQ e contato |

```bash
# rodar localmente (na raiz do repositório)
python3 -m http.server 8000   # http://localhost:8000
```

- Carrinho, favoritos e métricas usam `localStorage`.
- Checkout é **simulado** (protótipo front-end); pagamento não está integrado.
- Métricas locais (`js/analytics.js`): no console, `Metricas.resumo()` / `Metricas.limpar()`.
- Catálogo inteiro em `js/data.js` — edite apenas esse arquivo para atualizar produtos.
- Lighthouse: acessibilidade, boas práticas e SEO em 100.

## 2 · Espaço D'Liras — salão de festas

Landing page com design system extraído do PDF da marca (`espaco-dliras/DESIGN-SYSTEM.md`).

```bash
cd espaco-dliras && python3 -m http.server 8000
```

## 3 · Enerclima — ar-condicionado

Landing page única (hero, serviços, como funciona, depoimentos, FAQ, contato) com:

- **WhatsApp** com mensagem pronta em todos os botões (23 links);
- **Waze** abrindo direto no endereço (Pechincha, Jacarepaguá — Rio de Janeiro/RJ);
- **E-mail** com assunto/corpo prontos + formulário que envia por WhatsApp ou `mailto:`;
- Animações (reveal ao rolar, contadores, carrossel, acordeão) com `prefers-reduced-motion`;
- Lighthouse **100 · 100 · 100** (acessibilidade, boas práticas, SEO).

```bash
cd enerclima && python3 -m http.server 8090   # http://localhost:8090
```

Dados da empresa ficam em um só lugar: **`enerclima/js/main.js` → objeto `CONFIG`**.
Detalhes completos em `enerclima/README.md`.

## 4 · AirPlay TV Receiver (Android)

Receptor de espelhamento nativo do iPhone para Android TV/Google TV: anúncio mDNS, pareamento HAP
(X25519 + Ed25519 + HKDF-SHA512 + ChaCha20-Poly1305), RTSP, vídeo H.246/H.264 por RTP e áudio AAC-LC.
Detalhes e roteiro de validação em `airplay-tv-receiver/README.md`.

```bash
cd airplay-tv-receiver && ./gradlew assembleDebug
```

---

## Estrutura do repositório

```
├── index.html · categoria.html · produto.html · carrinho.html
├── favoritos.html · sobre.html · atendimento.html
├── css/style.css                 # design system da Aurora
├── js/                           # data, app, analytics + páginas
├── assets/img/                   # 53 fotos da Aurora
├── espaco-dliras/                # site do salão de festas
├── enerclima/                    # site da Enerclima (ver README próprio)
└── airplay-tv-receiver/          # app Android/TV
```

## Hospedagem

- **Enerclima** publicado no Netlify (build sem comandos, public directory `enerclima`).
- Os demais sites são estáticos e podem ser publicados do mesmo jeito, apontando a pasta correta.

## Segurança

Auditoria AppSec feita em dez/2026: sem backend, sem banco e sem área de admin — nenhum dado de
cadastro ou senha trafega. Recomendações registradas (`.gitignore`, CSP, cabeçalhos de segurança,
correção dos endpoints de controle do app Android) seguem o plano de ação da auditoria.

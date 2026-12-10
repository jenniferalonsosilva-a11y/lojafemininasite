# Enerclima Serviços — site institucional

Landing page completa para loja de **manutenção e instalação de ar-condicionado**, criada no mesmo modelo do site atual (HTML + CSS + JavaScript puro, sem frameworks), mas com animações, navegação facilitada e botões de contato direto.

## Como rodar

```bash
cd enerclima
python3 -m http.server 8090
# http://localhost:8090
```

Ou simplesmente abra `enerclima/index.html` no navegador.

## Funcionalidades

| Recurso | Como funciona |
|---|---|
| **WhatsApp** | Botão flutuante, cabeçalho, hero, cards e rodapé — todos abrem `wa.me` com **mensagem pronta** (o texto vem do atributo `data-assunto`) |
| **Waze** | Botões “Abrir no Waze” abrem o Waze já com o destino **Pechincha, Jacarepaguá — Rio de Janeiro/RJ** |
| **E-mail** | `mailto:` com assunto e corpo prontos; o formulário também pode enviar por e-mail |
| **Formulário** | Validação em tempo real + envio por WhatsApp ou e-mail, com toast de confirmação |
| **Animações** | Reveal ao rolar, contadores animados, hero com zoom, carrossel de depoimentos, acordeão, menu lateral com itens encadeados, bolhas/brilhos nas ilustrações SVG |
| **Navegação** | Âncoras com destaque da seção ativa, menu hambúrguer no celular, botão “voltar ao topo” |
| **Acessibilidade** | Lighthouse: **Acessibilidade 100 · Boas práticas 100 · SEO 100**, `prefers-reduced-motion` respeitado |

## Onde alterar os dados da empresa

Tudo em um único lugar: **`js/main.js` → objeto `CONFIG`**.

```js
whatsapp: "5521964155690",   // (21) 96415-5690 — só números, com 55
email:    "contato@enerclima.com.br",
waze:     "https://waze.com/ul?q=..."
```

Os links de WhatsApp do HTML usam `data-assunto` para a mensagem inicial; os links de Waze e e-mail estão direto nos `href` (topo, seção de contato e rodapé).

## Estrutura

```
enerclima/
├── index.html              # landing page única
├── css/style.css           # design system completo (tokens, componentes, responsivo)
├── js/main.js              # menu, animações, contadores, carrossel, formulário
└── assets/img/
    ├── hero.jpg            # técnico em serviço (CC BY 2.0)
    ├── comercial.jpg       # ambiente climatizado (CC BY-SA 4.0)
    ├── higienizacao.svg    # ilustração animada
    └── sobre.svg           # ilustração animada
```

## Imagens

- As duas fotos vêm do Wikimedia Commons e estão creditadas no rodapé (licenças CC).
- As ilustrações são SVG autoriais, com animações leves e `prefers-reduced-motion`.
- Para trocar por fotos próprias, basta substituir os arquivos em `assets/img/`.

## Conteúdo das seções

Faixa de contato → cabeçalho fixo → hero → números → serviços (6) → diferenciais (4) → como funciona (4 passos) → destaques (higienização e PMOC/empresas) → sobre → depoimentos → FAQ → contato (formulário + canais) → CTA → rodapé.

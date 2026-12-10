# Vídeos do Safra LIMS

Dois vídeos do Safra LIMS, software da DSM Tecnologia Científica:

- **Promocional** (`motion.html`, 29,5 s): chamada curta, para redes sociais.
- **Apresentação comercial** (`comercial.html`, 60 s): mostra o sistema
  funcionando — um cliente novo do cadastro ao laudo assinado, com o cursor
  clicando, a tela antes e depois de cada ação e a leitura de pH
  estabilizando ao vivo. Telas de `capturar-comercial.mjs`.

## Vídeo promocional

Vídeo de 29,5 s (1920×1080, 30 fps, sem áudio) com a marca da DSM, que
distribui o sistema. A identidade segue o material comercial da DSM:
fundo claro, azul-marinho e verde-água, o fluxo em setas (recepção,
etiquetas, bancada, revisão, laudo), as matrizes e o fechamento com os
contatos.

As telas são do próprio sistema, fotografadas depois de cada ação de
verdade (protocolar um lote, ler o pH na bancada virtual, abrir o laudo
em PDF), com a massa de demonstração.

## O que fica fora do repositório

- `assets/telas/`: as telas capturadas e o `manifesto.js` com as caixas
  que o vídeo destaca. Saem de `capturar.mjs`.
- `assets/marca/`: as logos da DSM (`logo-dsm-cor-recorte.svg` e
  `logo-dsm-branco-recorte.svg`) e os contatos do fechamento
  (`contatos.js`, que define `window.CONTATOS` com `telefone`, `email` e
  `site`). São da DSM e o repositório é público.
- `saida/`: os vídeos e quadros gerados.

## Como gerar

```bash
# 1. sistema rodando, com a massa de demonstração
npx vite --config vite.bancada.config.ts --host 127.0.0.1 --port 8090

# 2. telas (tema claro; --tema escuro para o outro)
node marketing/motion/capturar.mjs http://127.0.0.1:8090

# 3. vídeo inteiro em marketing/motion/saida/safra-lims-promocional.mp4
node marketing/motion/renderizar.mjs --nome safra-lims-promocional

# apresentação comercial: telas novas e vídeo de 60 s
node marketing/motion/capturar-comercial.mjs http://127.0.0.1:8090
node marketing/motion/renderizar.mjs --pagina comercial.html --nome safra-lims-apresentacao

# só alguns instantes, em PNG, para revisar
node marketing/motion/renderizar.mjs --quadros 3,8.2,15
```

Precisa de ffmpeg no PATH e do Playwright (a variável `PLAYWRIGHT_PATH`
aponta para outro, se for o caso).

`motion.html` também abre no navegador, servido desta pasta:
`?t=12.4` mostra um quadro, `?tocar` toca em tempo real.

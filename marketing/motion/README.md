# Vídeos do Safra LIMS

Três vídeos do Safra LIMS, software da DSM Tecnologia Científica:

- **Promocional** (`motion.html`, 29,5 s): chamada curta, para redes sociais.
- **Apresentação comercial** (`comercial.html`, 60 s): mostra o sistema
  funcionando — um cliente novo do cadastro ao laudo assinado, com o cursor
  clicando, a tela antes e depois de cada ação e a leitura de pH
  estabilizando ao vivo. Telas de `capturar-comercial.mjs`.
- **Apresentação completa** (`completa.html`, 5 min 40 s): para mandar a
  quem não viu a demonstração. Acompanha quatro amostras de solo em oito
  etapas (recepção, etiquetas, planilhas, bancada, resultados, liberação,
  laudo e arquivo), com texto na tela explicando cada uma, e fecha com a
  qualidade analítica, a gestão do laboratório, a implantação e os links
  da página de dúvidas e da demonstração. Sem narração, com trilha leve
  sintetizada em `trilha.py` (nenhuma música de terceiros). Telas de
  `capturar-completa.mjs`.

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
- `assets/completa/`: o mesmo para a apresentação completa, de
  `capturar-completa.mjs` (com `VITE_BANCADA_DEMO=1` no sistema).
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

# apresentação completa: telas, vídeo e trilha (-17 LUFS) juntos no MP4
VITE_BANCADA_DEMO=1 npx vite --config vite.bancada.config.ts --host 127.0.0.1 --port 8090
node marketing/motion/capturar-completa.mjs http://127.0.0.1:8090
node marketing/motion/renderizar.mjs --pagina completa.html --nome completa
python3 marketing/motion/trilha.py 340 marketing/motion/saida/trilha.f32
cd marketing/motion/saida
ffmpeg -f f32le -ar 48000 -ac 2 -i trilha.f32 -af loudnorm=I=-17:print_format=summary -f null -
ffmpeg -f f32le -ar 48000 -ac 2 -i trilha.f32 -af volume=<-17 menos o medido>dB trilha.wav
ffmpeg -i completa.mp4 -i trilha.wav -map 0:v -map 1:a -c:v copy -c:a aac -b:a 160k \
  -movflags +faststart safra-lims-apresentacao-completa.mp4
```

O vídeo completo leva uns 12 minutos numa máquina de 4 núcleos se for
gerado em quatro partes ao mesmo tempo (`--de 0 --ate 85`, `--de 85
--ate 170` e assim por diante), juntadas depois com o concat do ffmpeg.

Precisa de ffmpeg no PATH e do Playwright (a variável `PLAYWRIGHT_PATH`
aponta para outro, se for o caso).

`motion.html` também abre no navegador, servido desta pasta:
`?t=12.4` mostra um quadro, `?tocar` toca em tempo real.

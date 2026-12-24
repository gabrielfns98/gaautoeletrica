# Comercial do launcher

- `c4-lounge-launcher-comercial.mp4`: 16:9, 1920x1080, 38 s, sem som.
- `capa.jpg`: imagem de capa.
- `gerar_comercial.py`: gera o vídeo a partir das telas em `telas/` e dos renders do carro.
  Uso: `python3 promo/gerar_comercial.py . promo/carro_mascara.npy saida.mp4`
  Precisa de numpy, opencv-python-headless, Pillow e ffmpeg.

Todas as imagens são do app (telas e renders do carro). A placa é "C4 LOUNGE", não a real.
- `post-facebook.jpg`: imagem 1080x1350 (4:5) para post em grupo. Gerada por `gerar_post.py` (mesmos argumentos do comercial).
- `post-grupo-c4-lounge.jpg` e `post-grupo-car-launcher.jpg`: imagens 4:5 (2160x2700) para grupos, sem preço.
  O do Car Launcher mostra os 13 modelos (C4 Lounge prata na tela grande, Onix na tela em pé) e foi refeito em 24/12.
  Telas tiradas do próprio app (velocidade, consumo, rota e música preenchidos) e carros em 3D do app.
  Fonte em `post-grupos/` (HTML + CSS, gerado com `node render.cjs 2` no Chromium do Playwright).
  As telas (c4gar.png, oxgar.png...) e os recortes dos carros (cars/) não vão no repositório: são prints do app
  e recortes dos renders de `app/res/drawable-nodpi/`.
- `car-launcher-video.mp4`: vídeo de propaganda do Car Launcher, 1080x1350 (4:5), 38 s, com música.
  Versão 3, com cara de comercial de TV: a central já aparece ligada desde o primeiro quadro, câmera lenta
  e estável, 6 ângulos de cabine à noite (`video-cabines/`: imagens geradas, sem marca de carro) com
  profundidade 2.5D, foco de lente, luz de poste passando e reflexo leve no vidro.
  As telas são prints reais do app (teste de telas em 2x); nas centrais 4:3 da vista do motorista
  entram prints feitos em 1024x768. O carro principal é o C4 Lounge prata (abre e fecha o vídeo, e aparece
  nas cores, no mapa e nos visuais). Mostra a lista de carros, a troca rápida dos 14 modelos, as 6 cores,
  mapa e rota, consumo e motor em tempo real (avisa que precisa de leitor OBD2 Bluetooth, tipo ELM327),
  álcool ou gasolina, os 3 visuais e a tela em pé. Sem preço e sem câmera de ré.
  Música: "Arpent", de Kevin MacLeod, em domínio público (CC0), do acervo do FreePD; não precisa de crédito.
  `gerar_video_car_launcher_v3.py` monta a imagem (usa os textos e funções de `gerar_video_car_launcher.py`,
  a versão 1) e `profundidade_cabines.py` gera os mapas de profundidade.
  `gerar_trilha_car_launcher.py` é a trilha sintetizada das versões anteriores (não é mais usada).

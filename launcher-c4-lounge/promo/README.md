# Comercial do launcher

- `c4-lounge-launcher-comercial.mp4`: 16:9, 1920x1080, 38 s, sem som.
- `capa.jpg`: imagem de capa.
- `gerar_comercial.py`: gera o vídeo a partir das telas em `telas/` e dos renders do carro.
  Uso: `python3 promo/gerar_comercial.py . promo/carro_mascara.npy saida.mp4`
  Precisa de numpy, opencv-python-headless, Pillow e ffmpeg.

Todas as imagens são do app (telas e renders do carro). A placa é "C4 LOUNGE", não a real.
- `post-facebook.jpg`: imagem 1080x1350 (4:5) para post em grupo. Gerada por `gerar_post.py` (mesmos argumentos do comercial).
- `post-grupo-c4-lounge.jpg` e `post-grupo-car-launcher.jpg`: imagens 4:5 (2160x2700) para grupos, sem preço.
  Telas tiradas do próprio app (velocidade, consumo, rota e música preenchidos) e carros em 3D do app.
  Fonte em `post-grupos/` (HTML + CSS, gerado com `node render.js 2` no Chromium do Playwright).
  As telas (c4gar.png, oxgar.png...) e os recortes dos carros (cars/) não vão no repositório: são prints do app
  e recortes dos renders de `app/res/drawable-nodpi/`.
- `car-launcher-video.mp4`: vídeo de propaganda do Car Launcher, 1080x1350 (4:5), 38 s, com trilha.
  A central aparece dentro de uma cabine à noite (`video-cabines/`: duas imagens geradas, sem marca de carro),
  com as telas reais do app (prints do teste de telas em 2x) aplicadas na tela. Mostra a lista de carros,
  a troca rápida dos 14 modelos, as 6 cores, mapa e rota, consumo pelo OBD2, álcool ou gasolina,
  os 3 visuais e a tela em pé. Sem preço e sem câmera de ré.
  `gerar_video_car_launcher.py` monta o vídeo (numpy, opencv, Pillow, ffmpeg) e
  `gerar_trilha_car_launcher.py` sintetiza a trilha (120 BPM, feita do zero, sem música de terceiros).
  Os caminhos dos prints e das cabines estão no começo dos scripts.

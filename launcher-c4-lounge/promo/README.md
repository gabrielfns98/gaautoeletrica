# Comercial do launcher

- `c4-lounge-launcher-comercial.mp4`: 16:9, 1920x1080, 38 s, sem som.
- `capa.jpg`: imagem de capa.
- `gerar_comercial.py`: gera o vídeo a partir das telas em `telas/` e dos renders do carro.
  Uso: `python3 promo/gerar_comercial.py . promo/carro_mascara.npy saida.mp4`
  Precisa de numpy, opencv-python-headless, Pillow e ffmpeg.

Todas as imagens são do app (telas e renders do carro). A placa é "C4 LOUNGE", não a real.
- `post-facebook.jpg`: imagem 1080x1350 (4:5) para post em grupo. Gerada por `gerar_post.py` (mesmos argumentos do comercial).

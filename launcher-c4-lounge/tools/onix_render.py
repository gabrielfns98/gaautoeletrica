#!/usr/bin/env python3
"""Monta os renders do Onix hatch e do Onix Plus (edição ./build.sh onix) no estúdio escuro do app.

Entrada: recortes PNG (fundo transparente, rembg birefnet-general) de renders 3D gerados por IA,
com o carro de três quartos olhando para a esquerda, como o C4.

    python3 tools/onix_render.py <pasta dos recortes> <pasta de saída>

Saída: garage_render_on.jpg / garage_render_off.jpg (hatch) e garage_render_on_plus.jpg /
garage_render_off_plus.jpg (sedã). On e off são a mesma imagem (sem faróis acesos).
"""
import sys

sys.path.insert(0, __file__.rsplit('/', 1)[0])
from onix_estudio import monta  # noqa: E402

# chave, arquivo, largura do carro na tela (a mesma do C4)
CARROS = [("hatch", "hatch.png", 800), ("plus", "plus.png", 820)]
PRIMEIRO = "hatch"


def main(srcdir, outdir):
    for key, f, car_w in CARROS:
        im = monta(f"{srcdir}/{f}", False, None, car_w)
        names = (["garage_render_on", "garage_render_off"] if key == PRIMEIRO
                 else [f"garage_render_on_{key}", f"garage_render_off_{key}"])
        for n in names:
            im.save(f"{outdir}/{n}.jpg", quality=88, optimize=True)
        print(key, "ok")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])

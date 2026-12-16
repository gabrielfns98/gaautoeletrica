#!/usr/bin/env python3
"""Monta os renders do Onix hatch e do Onix Plus (edição ./build.sh onix) no estúdio escuro do app.

Entrada: recortes PNG (fundo transparente, rembg birefnet-general) de renders 3D gerados por IA,
com o carro de três quartos olhando para a esquerda, como o C4.

    python3 tools/onix_render.py <pasta dos recortes> <pasta de saída>

Saída: garage_render_on.jpg / garage_render_off.jpg (hatch branco, a cor original do render) e
garage_render_on_<chave>.jpg para as outras opções (Car.KEYS da edição Onix): o sedã prata
(cor original) e as outras cores pintadas por tools/onix_cores.py. Só o primeiro tem a versão
"off"; o app usa a mesma imagem quando ela falta.
"""
import sys

sys.path.insert(0, __file__.rsplit('/', 1)[0])
import os  # noqa: E402
import tempfile  # noqa: E402
from onix_estudio import monta  # noqa: E402
from onix_cores import CORES, pinta  # noqa: E402

# modelo, arquivo, largura do carro na tela (a mesma do C4), cor original do render
CARROS = [("hatch", "hatch.png", 800, "branco"), ("plus", "plus.png", 820, "prata")]
PRIMEIRO = "hatch"


def main(srcdir, outdir):
    tmp = tempfile.mkdtemp()
    for mod, f, car_w, original in CARROS:
        for cor in CORES:
            src = f"{srcdir}/{f}"
            if cor != original:
                src = os.path.join(tmp, f"{mod}_{cor}.png")
                pinta(f"{srcdir}/{f}", mod, cor).save(src)
            im = monta(src, False, None, car_w)
            if cor == original:
                names = (["garage_render_on", "garage_render_off"] if mod == PRIMEIRO
                         else [f"garage_render_on_{mod}"])
            else:
                names = [f"garage_render_on_{mod}_{cor}"]
            for n in names:
                im.save(f"{outdir}/{n}.jpg", quality=88, optimize=True)
            print(mod, cor, "ok")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])

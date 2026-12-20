#!/usr/bin/env python3
"""Monta os renders dos carros (menos o C4) no estúdio escuro do app, em todas as cores.

Entrada: recortes PNG (tools/recortes/<carro>/) (fundo transparente, rembg birefnet-general) de renders 3D gerados por IA,
com o carro de três quartos olhando para a esquerda, como o C4.

    python3 tools/carros_render.py <carro> <pasta dos recortes> <pasta de saída>

carro: uma das chaves de CARROS abaixo (os arquivos de cada modelo estão na lista).
Saída: garage_render_on_<carro>_<modelo>_<cor>.jpg (Car.renderName). A cor original do render
fica como está (None: pinta todas, para renders de branco acinzentado); as outras são pintadas por tools/cores_render.py.
"""
import os
import sys
import tempfile

sys.path.insert(0, __file__.rsplit('/', 1)[0])
from onix_estudio import monta  # noqa: E402
from cores_render import CORES, pinta  # noqa: E402

# carro: [(modelo no app, arquivo, máscara em cores_render, largura na tela, cor original[, placa])]
# placa: (4 cantos no recorte: sup.esq, sup.dir, inf.dir, inf.esq; texto) desenhada por cima da placa do render
CARROS = {
    "onix": [("hatch", "hatch.png", "hatch", 800, "branco"), ("plus", "plus.png", "plus", 820, "prata")],
    "hb20": [("hatch", "hatch.png", "hb20", 790, "branco"), ("sedan", "sedan.png", "hb20s", 820, "branco")],
    "gol": [("hatch", "gol.png", "gol", 790, None)],
    "strada": [("cd", "strada.png", "strada", 860, None)],
    "corolla": [("sedan", "corolla.png", "corolla", 830, "branco")],
    "civic": [("sedan", "civic.png", "civic", 830, "branco")],
    "hilux": [("cd", "hilux.png", "hilux", 860, "branco")],
    "p207": [("hatch", "p207.png", "p207", 780, "branco")],
    "c4g1": [("hatch", "hatch.png", "c4hatch", 800, "branco"), ("pallas", "pallas.png", "c4pallas", 830, "branco")],
    # C4 Lounge 2013 a 2016 (antes do facelift): do tamanho do render do C4 Lounge 2017+
    # (o branco também é pintado: o branco original do render saía mais escuro que o prata)
    # Citroën C3: 2003 a 2012, 2013 a 2022 e 2023 em diante (o branco também é pintado, como no c4l1)
    "c3": [("g1", "g1.png", "c3g1", 780, None), ("g2", "g2.png", "c3g2", 790, None),
           ("g3", "g3.png", "c3g3", 800, None)],
    # Peugeot 2008 2016 a 2020 (1ª geração, depois da reestilização; o branco também é pintado)
    "p2008": [("suv", "p2008.png", "p2008", 800, None)],
    # Peugeot 408 sedã 2011 a 2019 (1ª geração, feita na Argentina; o branco também é pintado)
    "p408": [("sedan", "p408.png", "p408", 830, None)],
    "c4l1": [("sedan", "sedan.png", "c4l1", 820, None,
              ([(280, 452.5), (412.5, 456), (412.5, 494.5), (280, 489)], "C4 LOUNGE"))],
}


def main(carro, srcdir, outdir):
    tmp = tempfile.mkdtemp()
    for mod, f, mask, car_w, original, *placa in CARROS[carro]:
        quad, texto = placa[0] if placa else (None, None)
        for cor in CORES:
            src = f"{srcdir}/{f}"
            if cor != original:
                src = os.path.join(tmp, f"{mod}_{cor}.png")
                pinta(f"{srcdir}/{f}", mask, cor).save(src)
            monta(src, False, quad, car_w, texto, bandeira=True).save(
                f"{outdir}/garage_render_on_{carro}_{mod}_{cor}.jpg", quality=88, optimize=True)
            print(carro, mod, cor, "ok")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], sys.argv[3])

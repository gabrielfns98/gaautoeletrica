#!/usr/bin/env python3
"""
Gera a base de lugares (empresas, comércios, serviços) que o launcher baixa para buscar sem
depender do Google Maps/Waze. Os dados vêm da base aberta da Overture Maps Foundation
(tema "places": Meta, Microsoft, Foursquare e outros), que pode ser usada em app comercial
e dentro do carro, com o crédito e as licenças junto (ver LICENCAS.txt gerado).

Uso:
  python3 tools/lugares_build.py baixar 2026-12-16.0 /tmp/brasil.parquet
  python3 tools/lugares_build.py gerar /tmp/brasil.parquet 2026-12-16.0 lugares/

"baixar" lê só o retângulo do Brasil (anônimo, sem conta) e guarda as colunas que importam.
"gerar" filtra, tira repetidos, divide o país em regiões (cada uma com até MAX_LUGARES) e
escreve lugares/<versão>/: manifesto.txt, r/<região>.lug e LICENCAS.txt.

Formato de r/<região>.lug (gzip; dentro, UTF-8 + números):
  LUG1\\n
  <n>\\t<nc>\\t<x0>\\t<y0>\\n            n lugares, nc cidades, origem em 1e-5 grau
  nc linhas "<cidade>\\t<UF>"
  n linhas com o nome
  n linhas com o endereço (rua, número, bairro; vazia se não tem)
  n números (varint): cidade (0 = sem, i = i-ésima cidade da lista)
  n números (varint): categoria (0 = sem, i = i-ésima categoria do manifesto)
  n bytes: confiança 0..100
  n números (varint com sinal): longitude, diferença para o anterior (o 1º, para x0), 1e-5 grau
  n números (varint com sinal): latitude, idem
"""
import collections
import datetime
import gzip
import io
import os
import re
import sys
import unicodedata

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from lugares_categorias import tabela  # noqa: E402

BRASIL = (-74.5, -34.5, -34.0, 6.0)
CONFIANCA_MIN = 0.40      # abaixo disso a Overture diz que pode nem existir mais
MAX_LUGARES = 20000       # por região (arquivo de ~0,5 MB)
LADO_MIN = 1.0 / 128      # região menor que isso não divide mais (~0,9 km)
LADO_MAX = 4.0            # nem maior que isso, mesmo vazia (o launcher baixa por perto)
RAIZ = (-80.0, -40.0, 64.0)  # quadrado que cobre o Brasil: x0, y0, lado
CIDADE_MIN = 5            # cidade entra no índice com pelo menos isso de lugares
UFS = set("AC AL AP AM BA CE DF ES GO MA MT MS MG PA PB PR PE PI RJ RN RS RO RR SC SP SE TO".split())


# ------------------------------------------------------------------------------- baixar

def baixar(release, saida):
    import pyarrow as pa
    import pyarrow.compute as pc
    import pyarrow.dataset as ds
    import pyarrow.fs as pfs
    import pyarrow.parquet as pq

    os.environ.setdefault("AWS_CA_BUNDLE", "/root/.ccr/ca-bundle.crt")
    proxy = os.environ.get("https_proxy") or os.environ.get("HTTPS_PROXY")
    fs = pfs.S3FileSystem(anonymous=True, region="us-west-2", proxy_options=proxy) if proxy \
        else pfs.S3FileSystem(anonymous=True, region="us-west-2")
    d = ds.dataset(f"overturemaps-us-west-2/release/{release}/theme=places/type=place/",
                   filesystem=fs, format="parquet")
    x0, y0, x1, y1 = BRASIL
    f = ((pc.field("bbox", "xmin") >= x0) & (pc.field("bbox", "xmax") <= x1) &
         (pc.field("bbox", "ymin") >= y0) & (pc.field("bbox", "ymax") <= y1))
    cols = {
        "name": pc.field("names", "primary"), "cat": pc.field("basic_category"),
        "tax": pc.field("taxonomy", "primary"), "conf": pc.field("confidence"),
        "x": pc.field("bbox", "xmin"), "y": pc.field("bbox", "ymin"),
        "status": pc.field("operating_status"), "addresses": pc.field("addresses"),
        "sources": pc.field("sources"),
    }

    def primeiro(arr):
        if isinstance(arr, pa.ChunkedArray):
            arr = arr.combine_chunks()
        vazia = pc.fill_null(pc.equal(pc.list_value_length(arr), 0), False)
        if pc.any(vazia).as_py():
            arr = pc.if_else(vazia, pa.scalar(None, arr.type), arr)
        return pc.list_element(arr, 0)

    w, total = None, 0
    for b in d.scanner(columns=cols, filter=f, batch_size=200_000).to_batches():
        if b.num_rows == 0:
            continue
        a = primeiro(b.column("addresses"))
        src = pc.list_flatten(b.column("sources"))
        # Fontes de cada lugar (para as licenças): "meta,Foursquare" etc.
        par = pc.list_parent_indices(b.column("sources")).to_pylist()
        nomes = src.field("dataset").to_pylist()
        fontes = [set() for _ in range(b.num_rows)]
        for i, n in zip(par, nomes):
            if n and n not in ("Overture", "Overture-signals"):
                fontes[i].add(n)
        tb = pa.table({
            "name": b.column("name"), "cat": b.column("cat"), "tax": b.column("tax"),
            "conf": b.column("conf"), "x": b.column("x"), "y": b.column("y"),
            "status": b.column("status"), "street": a.field("freeform"),
            "city": a.field("locality"), "uf": a.field("region"), "country": a.field("country"),
            "src": pa.array([",".join(sorted(s)) for s in fontes], pa.string()),
        })
        if w is None:
            w = pq.ParquetWriter(saida, tb.schema, compression="zstd")
        w.write_table(tb)
        total += tb.num_rows
        print(f"\r{total} lugares", end="", flush=True)
    if w:
        w.close()
    print(f"\n{total} lugares em {saida}")


# ------------------------------------------------------------------------------- limpar

def dobra(s):
    """Minúsculas sem acento, só letras e números (para comparar nomes)."""
    s = unicodedata.normalize("NFKD", s.lower())
    s = "".join(c for c in s if not unicodedata.combining(c))
    return re.sub(r"[^a-z0-9]+", " ", s).strip()


ESPACOS = re.compile(r"\s+")
CEP = re.compile(r"\b\d{5}-?\d{3}\b")
TELEFONE = re.compile(r"(?i)\b(zap|whats\w*|wpp|telefone|fone|celular|tel)\b|\(\d{2}\)|\b\d{4,5}[-. ]\d{4}\b")


def limpa_nome(s):
    s = ESPACOS.sub(" ", s.replace("\t", " ").replace("\n", " ")).strip()
    return corta(s, 70)


def limpa_rua(rua, cidade):
    if not rua:
        return ""
    s = ESPACOS.sub(" ", rua.replace("\t", " ").replace("\n", " ")).strip()
    if TELEFONE.search(s):
        return ""  # "Zap (11 - 97107.9312": telefone no lugar do endereço
    s = CEP.sub("", s)
    s = re.sub(r"(?i)[,\s-]*\bbra[sz]il\s*$", "", s)
    if cidade:
        # "..., Brasília - DF," / "..., Uberaba-MG" no fim: a cidade já aparece separada.
        s = re.sub(r"(?i)[,\s-]*" + re.escape(cidade) + r"\s*([-/,]\s*[A-Z]{2})?[\s,.-]*$", "", s)
    s = re.sub(r"[,\s-]+\b(" + "|".join(UFS) + r")\b[\s,.]*$", "", s)
    s = re.sub(r"^[,\s.-]+|[,\s-]+$", "", s)
    return corta(s, 70)


def corta(s, n):
    if len(s) <= n:
        return s
    c = s[:n].rsplit(" ", 1)[0]
    return (c if len(c) > n // 2 else s[:n]).rstrip(" ,-") + "…"


def uf_de(region):
    if region and region.startswith("BR-") and region[3:] in UFS:
        return region[3:]
    return ""


# ------------------------------------------------------------------------------- gerar

def varint(n, out):
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            out.append(b | 0x80)
        else:
            out.append(b)
            return


def zigzag(n):
    return (n << 1) if n >= 0 else ((-n << 1) - 1)


def morton(x, y):
    """Ordem em Z: lugares vizinhos ficam juntos (as diferenças de posição ficam pequenas)."""
    def espalha(v):
        v &= 0xFFFF
        v = (v | (v << 8)) & 0x00FF00FF
        v = (v | (v << 4)) & 0x0F0F0F0F
        v = (v | (v << 2)) & 0x33333333
        v = (v | (v << 1)) & 0x55555555
        return v
    return espalha(x) | (espalha(y) << 1)


def gerar(entrada, release, pasta):
    import numpy as np
    import pandas as pd
    import pyarrow.parquet as pq

    rotulos, mapa = tabela()
    t = pq.read_table(entrada, columns=["name", "cat", "tax", "conf", "x", "y", "status",
                                        "street", "city", "uf", "country", "src"]).to_pandas()
    n0 = len(t)
    t = t[(t.country == "BR") & (t.conf >= CONFIANCA_MIN)
          & ~t.status.isin(["permanently_closed", "temporarily_closed"])]
    t = t[t.name.notna()]
    t["name"] = t.name.map(limpa_nome)
    t = t[t.name.str.len() >= 2]
    t = t[~t.name.str.fullmatch(r"[\d\s.,/-]+")]
    t["city"] = t.city.fillna("").map(lambda s: ESPACOS.sub(" ", s).strip())
    t["uf"] = t.uf.fillna("").map(uf_de)
    t["street"] = [limpa_rua(r, c) for r, c in zip(t.street.fillna(""), t.city)]
    t["src"] = t.src.fillna("")
    t["tax"], t["cat"] = t.tax.fillna(""), t.cat.fillna("")
    # Categoria: a mais específica que tem rótulo, senão a geral.
    t["k"] = [mapa.get(a) or mapa.get(b) or 0 for a, b in zip(t.tax, t.cat)]
    t["xi"] = np.round(t.x.to_numpy() * 1e5).astype(np.int64)
    t["yi"] = np.round(t.y.to_numpy() * 1e5).astype(np.int64)
    print(f"{n0} no retângulo -> {len(t)} no Brasil com confiança >= {CONFIANCA_MIN}")

    # Repetidos: mesmo nome a menos de ~100 m (as fontes às vezes trazem o mesmo lugar 2x).
    t["chave"] = t.name.map(dobra)
    t = t.sort_values("conf", ascending=False)
    t["gx"], t["gy"] = t.xi // 100, t.yi // 100
    antes = len(t)
    t = t.drop_duplicates(["chave", "gx", "gy"])
    vistos = set()
    manter = []
    for ch, gx, gy in zip(t.chave, t.gx, t.gy):
        dup = any((ch, gx + a, gy + b) in vistos for a in (-1, 0, 1) for b in (-1, 0, 1))
        manter.append(not dup)
        vistos.add((ch, gx, gy))
    t = t[manter]
    # E o mesmo nome no mesmo endereço da mesma cidade (posições diferentes nas fontes).
    t["rk"] = t.street.map(dobra)
    t = t[(t.rk == "") | ~t.duplicated(["chave", "rk", "city"])]
    print(f"repetidos: {antes - len(t)}; ficam {len(t)}")
    # Cidade sem estado: o estado que a mesma cidade tem nos outros lugares da região (~1 grau).
    t["cel"] = (t.xi // 100000).astype(str) + ":" + (t.yi // 100000).astype(str)
    com = t[(t.city != "") & (t.uf != "")].groupby(["cel", "city"]).uf.agg(lambda u: u.value_counts().index[0])
    falta = (t.city != "") & (t.uf == "")
    t.loc[falta, "uf"] = [com.get((c, n), "") for c, n in zip(t.cel[falta], t.city[falta])]

    # Índice de cidades: posição = mediana dos lugares da cidade.
    cid = t[(t.city != "") & (t.uf != "")].groupby(["city", "uf"]).agg(
        n=("xi", "size"), x=("xi", "median"), y=("yi", "median"))
    cid = cid[cid.n >= CIDADE_MIN].reset_index()
    # A mesma cidade escrita de dois jeitos ("Sao Paulo"/"São Paulo"): fica a mais usada.
    cid["d"] = cid.city.map(dobra)
    cid = cid.sort_values("n", ascending=False).drop_duplicates(["d", "uf"])

    # Regiões (quadtree): divide até cada uma ter no máximo MAX_LUGARES.
    xs, ys = t.xi.to_numpy(), t.yi.to_numpy()
    regioes = []

    def divide(idx, x0, y0, lado, nome):
        if len(idx) == 0:
            return
        if (len(idx) <= MAX_LUGARES or lado <= LADO_MIN) and lado <= LADO_MAX:
            regioes.append((nome, x0, y0, lado, idx))
            return
        m = lado / 2
        mx, my = round((x0 + m) * 1e5), round((y0 + m) * 1e5)
        dx, dy = xs[idx] >= mx, ys[idx] >= my
        divide(idx[~dx & ~dy], x0, y0, m, nome + "0")
        divide(idx[dx & ~dy], x0 + m, y0, m, nome + "1")
        divide(idx[~dx & dy], x0, y0 + m, m, nome + "2")
        divide(idx[dx & dy], x0 + m, y0 + m, m, nome + "3")

    divide(np.arange(len(t)), RAIZ[0], RAIZ[1], RAIZ[2], "")

    raiz = os.path.join(pasta, release)
    os.makedirs(os.path.join(raiz, "r"), exist_ok=True)
    nomes, ruas, cidades, ufs = t.name.to_numpy(), t.street.to_numpy(), t.city.to_numpy(), t.uf.to_numpy()
    ks, confs = t.k.to_numpy(), t.conf.to_numpy()
    linhas_reg = []
    total_bytes = 0
    for nome, x0, y0, lado, idx in regioes:
        ordem = sorted(idx, key=lambda i: morton((xs[i] - round(x0 * 1e5)) >> 4, (ys[i] - round(y0 * 1e5)) >> 4))
        cidx, clista = {}, []
        for i in ordem:
            c = (cidades[i], ufs[i])
            if c[0] and c not in cidx:
                cidx[c] = len(clista) + 1
                clista.append(c)
        ox, oy = round(x0 * 1e5), round(y0 * 1e5)
        txt = io.StringIO()
        txt.write("LUG1\n%d\t%d\t%d\t%d\n" % (len(ordem), len(clista), ox, oy))
        for c, u in clista:
            txt.write(f"{c}\t{u}\n")
        for i in ordem:
            txt.write(nomes[i] + "\n")
        for i in ordem:
            txt.write(ruas[i] + "\n")
        b = bytearray(txt.getvalue().encode("utf-8"))
        for i in ordem:
            varint(cidx.get((cidades[i], ufs[i]), 0) if cidades[i] else 0, b)
        for i in ordem:
            varint(int(ks[i]), b)
        for i in ordem:
            b.append(max(0, min(100, int(round(confs[i] * 100)))))
        px = ox
        for i in ordem:
            varint(zigzag(int(xs[i]) - px), b)
            px = int(xs[i])
        py = oy
        for i in ordem:
            varint(zigzag(int(ys[i]) - py), b)
            py = int(ys[i])
        dados = gzip.compress(bytes(b), compresslevel=9, mtime=0)
        with open(os.path.join(raiz, "r", nome + ".lug"), "wb") as f:
            f.write(dados)
        total_bytes += len(dados)
        lx = round(lado * 1e5)
        linhas_reg.append(f"{nome}\t{ox}\t{oy}\t{ox + lx}\t{oy + lx}\t{len(ordem)}\t{len(dados)}")

    fontes = collections.Counter()
    for s in t.src:
        for f in (s or "").split(","):
            if f:
                fontes[f] += 1
    hoje = datetime.date.today().isoformat()
    with open(os.path.join(raiz, "manifesto.txt"), "w", encoding="utf-8", newline="\n") as f:
        f.write("LUGARES 1\n")
        f.write(f"versao\t{release}\n")
        f.write(f"gerado\t{hoje}\n")
        f.write("credito\tOverture Maps Foundation (Meta, Microsoft, Foursquare e outros)\n")
        f.write(f"categorias\t{len(rotulos)}\n")
        for r, p in rotulos:
            f.write(f"{r}\t{p}\n")
        f.write(f"regioes\t{len(linhas_reg)}\n")
        for ln in linhas_reg:
            f.write(ln + "\n")
        f.write(f"cidades\t{len(cid)}\n")
        for c, u, n, x, y in zip(cid.city, cid.uf, cid.n, cid.x, cid.y):
            f.write(f"{c}\t{u}\t{int(x)}\t{int(y)}\t{int(n)}\n")
        f.write("fim\n")
    escreve_licencas(raiz, release, fontes, len(t))
    tam = [r[-1] for r in (ln.split("\t") for ln in linhas_reg)]
    print(f"{len(regioes)} regiões, {total_bytes / 1e6:.1f} MB; maior {max(map(int, tam)) / 1e3:.0f} kB; "
          f"{len(cid)} cidades; fontes {dict(fontes)}")


LICENCAS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "licencas")


def escreve_licencas(raiz, release, fontes, total):
    partes = [f"""Base de lugares do Car Launcher / C4 Lounge Launcher
=====================================================

Estes arquivos têm {total} lugares do Brasil (empresas, comércios, serviços) tirados da base
aberta da Overture Maps Foundation, versão {release} (tema "places"): https://overturemaps.org

O que foi mudado: só lugares do Brasil com confiança >= {CONFIANCA_MIN:.2f}, sem os fechados,
sem repetidos; ficaram o nome, o endereço, a cidade, a categoria, a confiança e a posição,
num formato compacto dividido por região. Gerado por tools/lugares_build.py.

Lugares por fonte nesta base: {", ".join(f"{k} {v}" for k, v in fontes.most_common())}

Créditos e licenças das fontes (como a Overture Maps Foundation pede):
- Dados da Meta, Microsoft, PinMeTo, Krick, RenderSEO, DAC, BrightQuery, Birdeye, Uberall e
  OpenTravel Alliance: licença CDLA Permissive 2.0 (texto abaixo, https://cdla.dev/permissive-2-0/).
- Dados da Foursquare: "Copyright 2024 Foursquare Labs, Inc. All rights reserved." Licença
  Apache 2.0 (texto abaixo, https://www.apache.org/licenses/LICENSE-2.0). A Overture converteu
  esses dados para o formato dela ("Foursquare data was transformed to the Overture schema.
  Changed: 2026-03-18") e aqui eles foram filtrados e reformatados como descrito acima.
  NOTICE da Foursquare: https://opensource.foursquare.com/places-notice-txt/
- Dados do AllThePlaces: CC0 1.0 (domínio público, texto abaixo).
"""]
    for nome in ("CDLA-Permissive-2.0", "Apache-2.0", "CC0-1.0"):
        with open(os.path.join(LICENCAS, nome + ".txt"), encoding="utf-8") as f:
            partes.append("\n\n" + "=" * 78 + "\n" + nome + "\n" + "=" * 78 + "\n\n" + f.read())
    with open(os.path.join(raiz, "LICENCAS.txt"), "w", encoding="utf-8", newline="\n") as f:
        f.write("".join(partes))


if __name__ == "__main__":
    if len(sys.argv) == 4 and sys.argv[1] == "baixar":
        baixar(sys.argv[2], sys.argv[3])
    elif len(sys.argv) == 5 and sys.argv[1] == "gerar":
        gerar(sys.argv[2], sys.argv[3], sys.argv[4])
    else:
        print(__doc__)
        sys.exit(1)

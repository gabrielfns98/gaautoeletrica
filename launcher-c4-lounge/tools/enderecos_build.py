#!/usr/bin/env python3
"""
Gera a base de endereços (rua + número com a posição certa) que o launcher usa para achar
endereço digitado sem depender do Google: os dados são o Cadastro Nacional de Endereços para
Fins Estatísticos (CNEFE) do IBGE, que a Overture Maps Foundation distribui no tema "addresses"
(Brasil: IBGE, via AddressForAll/OpenAddresses; pede o crédito ao IBGE).

Roda depois do lugares_build.py: usa as mesmas regiões do manifesto de lugares, escreve
lugares/<versão>/e/<região>.end e acrescenta duas colunas em cada linha de região do
manifesto (endereços guardados e tamanho do arquivo), que launchers antigos ignoram.

Uso:
  python3 tools/enderecos_build.py baixar 2026-12-16.0 lugares/2026-12-16.0/manifesto.txt /tmp/end
  python3 tools/enderecos_build.py gerar /tmp/end lugares/2026-12-16.0 [lugares.parquet]

"baixar" lê o retângulo do Brasil (anônimo, sem conta), fica só com endereço com número e
guarda por região (/tmp/end/leaf=<i>/...). "gerar" junta as casas de cada rua em trechos,
tira números repetidos e pontos fora do lugar e guarda só as casas-âncora: entre duas
âncoras, a posição de qualquer número sai por conta (erro de até TOLERANCIA_M metros).
O lugares.parquet (opcional, o mesmo do lugares_build) só serve para pôr acento nos nomes
("RUA MAJOR EUSTAQUIO" vira "Rua Major Eustáquio").

Formato de e/<região>.end (gzip; dentro, UTF-8 + números):
  END1\\n
  <nr>\\t<ng>\\t<nc>\\t<x0>\\t<y0>\\n      nr ruas, ng trechos, nc cidades, origem em 1e-5 grau
  nc linhas "<cidade>\\t<UF>"
  nr linhas com o nome da rua (outros nomes da mesma rua depois de "|")
  ng trechos, cada um (varint): rua (0..nr-1), cidade (1..nc), k âncoras e, para cada âncora,
  o número (o 1º inteiro, os outros a diferença para o anterior), e a longitude e a latitude
  (varint com sinal, diferença para a âncora anterior; a 1ª do arquivo, para x0/y0), 1e-5 grau.
"""
import collections
import gzip
import io
import math
import os
import re
import sys
import unicodedata

BRASIL = (-74.5, -34.5, -34.0, 6.0)
RAIZ = (-80.0, -40.0, 64.0)       # o mesmo quadrado do lugares_build.py
PROFUNDIDADE = 13                 # 64 / 2^13 = 1/128 grau, a menor região
TOLERANCIA_M = 20.0               # erro máximo da conta entre duas âncoras
TRECHO_GRAU = 0.004               # casas da mesma rua a mais de ~450 m sem nada entre elas: outro trecho
PONTA_M = 150.0                   # casa longe das duas vizinhas (que estão perto entre si): erro, sai
# Não é rua (fazenda, sítio...) ou não tem nome: não entra.
NAO_RUA = set("FAZENDA SITIO CHACARA ESTANCIA RANCHO GRANJA HARAS OUTROS OLEODUTO PROPRIEDADE "
              "POSTO RETIRO".split())
MINUSCULAS = set("de da do das dos e a o em na no nas nos para".split())
ROMANOS = re.compile(r"^(?=[IVXLC]+$)M{0,3}(C[MD]|D?C{0,3})(X[CL]|L?X{0,3})(I[XV]|V?I{0,3})$")
UFS = set("AC AL AP AM BA CE DF ES GO MA MT MS MG PA PB PR PE PI RJ RN RS RO RR SC SP SE TO BR".split())


# ------------------------------------------------------------------------------- regiões

def le_regioes(manifesto):
    """[(nome, x0, y0, x1, y1)] do manifesto de lugares (1e-5 grau)."""
    linhas = open(manifesto, encoding="utf-8").read().split("\n")
    i = 0
    while not linhas[i].startswith("regioes\t"):
        i += 1
    n = int(linhas[i].split("\t")[1])
    out = []
    for ln in linhas[i + 1:i + 1 + n]:
        p = ln.split("\t")
        out.append((p[0], int(p[1]), int(p[2]), int(p[3]), int(p[4])))
    return out


def chaves_das_regioes(regioes):
    """Para cada profundidade, as células (ix * 2^d + iy) que são uma região e o índice dela."""
    por_prof = collections.defaultdict(dict)
    for k, (nome, *_r) in enumerate(regioes):
        ix = iy = 0
        for ch in nome:
            q = int(ch)
            ix = ix * 2 + (q & 1)
            iy = iy * 2 + (q >> 1)
        d = len(nome)
        por_prof[d][ix * (1 << d) + iy] = k
    return por_prof


def regiao_de(xs, ys, por_prof, regioes):
    """Índice da região de cada ponto (graus); fora de todas: a região mais perto."""
    import numpy as np
    px = (xs - RAIZ[0]) / RAIZ[2]
    py = (ys - RAIZ[1]) / RAIZ[2]
    out = np.full(len(xs), -1, dtype=np.int32)
    for d in sorted(por_prof):
        lado = 1 << d
        ix = np.clip(np.floor(px * lado), 0, lado - 1).astype(np.int64)
        iy = np.clip(np.floor(py * lado), 0, lado - 1).astype(np.int64)
        chave = ix * lado + iy
        tab = por_prof[d]
        ks = np.fromiter(tab.keys(), dtype=np.int64)
        vs = np.fromiter(tab.values(), dtype=np.int32)
        ordem = np.argsort(ks)
        ks, vs = ks[ordem], vs[ordem]
        pos = np.searchsorted(ks, chave)
        pos = np.clip(pos, 0, len(ks) - 1)
        acha = (ks[pos] == chave) & (out < 0)
        out[acha] = vs[pos[acha]]
    falta = np.where(out < 0)[0]
    if len(falta):
        cx = np.array([(r[1] + r[3]) / 2e5 for r in regioes])
        cy = np.array([(r[2] + r[4]) / 2e5 for r in regioes])
        for i in falta:
            out[i] = int(np.argmin((cx - xs[i]) ** 2 + (cy - ys[i]) ** 2))
    return out


# ------------------------------------------------------------------------------- baixar

def baixar(release, manifesto, saida):
    import numpy as np
    import pyarrow as pa
    import pyarrow.compute as pc
    import pyarrow.dataset as ds
    import pyarrow.fs as pfs

    regioes = le_regioes(manifesto)
    por_prof = chaves_das_regioes(regioes)
    os.environ.setdefault("AWS_CA_BUNDLE", "/root/.ccr/ca-bundle.crt")
    proxy = os.environ.get("https_proxy") or os.environ.get("HTTPS_PROXY")
    fs = pfs.S3FileSystem(anonymous=True, region="us-west-2", proxy_options=proxy) if proxy \
        else pfs.S3FileSystem(anonymous=True, region="us-west-2")
    d = ds.dataset(f"overturemaps-us-west-2/release/{release}/theme=addresses/type=address/",
                   filesystem=fs, format="parquet")
    x0, y0, x1, y1 = BRASIL
    f = ((pc.field("bbox", "xmin") >= x0) & (pc.field("bbox", "xmax") <= x1) &
         (pc.field("bbox", "ymin") >= y0) & (pc.field("bbox", "ymax") <= y1) &
         (pc.field("country") == "BR"))
    esquema = pa.schema([("leaf", pa.int32()), ("street", pa.string()), ("n", pa.int32()),
                         ("city", pa.string()), ("uf", pa.string()), ("x", pa.int32()), ("y", pa.int32())])
    lidos = [0, 0]

    def lotes():
        cols = {"street": pc.field("street"), "number": pc.field("number"),
                "uf": pc.list_element(pc.field("address_levels"), 0),
                "city": pc.list_element(pc.field("address_levels"), 1),
                "x": pc.field("bbox", "xmin"), "y": pc.field("bbox", "ymin")}
        for b in d.scanner(columns=cols, filter=f, batch_size=500_000).to_batches():
            lidos[0] += b.num_rows
            num = pc.extract_regex(pc.fill_null(b["number"], ""), r"^\s*(?P<n>\d{1,6})")
            n = pc.cast(pc.struct_field(num, [0]), pa.int32())
            rua = b["street"]
            # (fazenda, sítio, rua sem nome: o gerar tira, olhando o nome todo)
            ok = pc.and_(pc.and_(pc.is_valid(n), pc.greater(pc.fill_null(n, 0), 0)), pc.is_valid(rua))
            b = b.filter(ok)
            n = n.filter(ok)
            if b.num_rows == 0:
                continue
            xs = b["x"].to_numpy(zero_copy_only=False)
            ys = b["y"].to_numpy(zero_copy_only=False)
            leaf = regiao_de(xs, ys, por_prof, regioes)
            uf = pc.struct_field(b["uf"], [0])
            city = pc.struct_field(b["city"], [0])
            lidos[1] += b.num_rows
            if lidos[0] // 5_000_000 != (lidos[0] - b.num_rows) // 5_000_000:
                print(f"  {lidos[0] / 1e6:.0f} M lidos, {lidos[1] / 1e6:.1f} M com número", flush=True)
            yield pa.record_batch([pa.array(leaf, pa.int32()), b["street"], n, city, uf,
                                   pa.array(np.round(xs * 1e5).astype(np.int32)),
                                   pa.array(np.round(ys * 1e5).astype(np.int32))], schema=esquema)

    leitor = pa.RecordBatchReader.from_batches(esquema, lotes())
    ds.write_dataset(leitor, saida, format="parquet", partitioning=["leaf"], partitioning_flavor="hive",
                     existing_data_behavior="overwrite_or_ignore", max_rows_per_group=1_000_000)
    print(f"{lidos[0]} endereços lidos, {lidos[1]} com número")


# ------------------------------------------------------------------------------- nomes

def dobra(s):
    s = unicodedata.normalize("NFD", s.lower())
    return "".join(c for c in s if unicodedata.category(c) != "Mn")


def acentos(parquet):
    """palavra sem acento -> com acento, tirado dos nomes e endereços da base de lugares."""
    import pyarrow.parquet as pq
    t = pq.read_table(parquet, columns=["name", "street"]).to_pandas()
    texto = pd_concat_palavras(t)
    cont = collections.defaultdict(collections.Counter)
    for w, c in texto.items():
        cont[dobra(w)][w.lower()] += c
    out = {}
    for k, v in cont.items():
        total = sum(v.values())
        com = [(c, w) for w, c in v.items() if w != k]
        if not com or total < 3:
            continue
        c, w = max(com)
        if c >= 0.6 * total:
            out[k] = w
    return out


def pd_concat_palavras(t):
    import pandas as pd
    s = pd.concat([t["name"].fillna(""), t["street"].fillna("")], ignore_index=True)
    return s.str.findall(r"[A-Za-zÀ-ÖØ-öø-ÿ]{2,}").explode().dropna().value_counts()


def bonito(nome, acento):
    """RUA MAJOR EUSTAQUIO -> Rua Major Eustáquio; RODOVIA BR 262 fica BR."""
    out = []
    ws = nome.split()
    for i, w in enumerate(ws):
        if ROMANOS.match(w) or (w in UFS and i + 1 < len(ws) and re.match(r"^\d", ws[i + 1])) or re.search(r"\d", w):
            out.append(w)
            continue
        low = w.lower()
        low = acento.get(dobra(low), low)
        if i > 0 and low in MINUSCULAS:
            out.append(low)
        else:
            out.append(low[:1].upper() + low[1:])
    return " ".join(out)


def nomes_da_rua(rua):
    """'RUA X (ou RUA Y)' -> ['RUA X', 'RUA Y']; vazio se não é rua (fazenda, sem nome...)."""
    rua = re.sub(r"\s+", " ", rua.strip().upper())
    partes = [p.strip() for p in re.split(r"\s*\(\s*OU\s+|\)\s*", rua) if p.strip()]
    out = []
    for p in partes:
        w = p.split(" ", 1)[0]
        if w in NAO_RUA or "SEM DENOMINACAO" in p or "SEM NOME" in p or len(p) < 4:
            continue
        out.append(p)
    return out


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
    def espalha(v):
        v &= 0xFFFF
        v = (v | (v << 8)) & 0x00FF00FF
        v = (v | (v << 4)) & 0x0F0F0F0F
        v = (v | (v << 2)) & 0x33333333
        v = (v | (v << 1)) & 0x55555555
        return v
    return espalha(x) | (espalha(y) << 1)


def ancoras(pts):
    """pts ordenados pelo número [(n, x, y)] em 1e-5 grau: as que ficam (Douglas-Peucker no número)."""
    if len(pts) <= 2:
        return list(range(len(pts)))
    cl = math.cos(math.radians(pts[0][2] / 1e5)) * 1.1132
    tol2 = TOLERANCIA_M * TOLERANCIA_M
    keep = {0, len(pts) - 1}
    pilha = [(0, len(pts) - 1)]
    while pilha:
        a, b = pilha.pop()
        if b - a < 2:
            continue
        na, xa, ya = pts[a]
        nb, xb, yb = pts[b]
        pior, pi = -1.0, -1
        dn = nb - na
        for i in range(a + 1, b):
            n, x, y = pts[i]
            t = (n - na) / dn if dn else 0.0
            ex = (xa + t * (xb - xa) - x) * cl
            ey = (ya + t * (yb - ya) - y) * 1.1132
            e = ex * ex + ey * ey
            if e > pior:
                pior, pi = e, i
        if pior > tol2:
            keep.add(pi)
            pilha.append((a, pi))
            pilha.append((pi, b))
    return sorted(keep)


def tira_pontas(pts):
    if len(pts) < 3:
        return pts
    cl = math.cos(math.radians(pts[0][2] / 1e5)) * 1.1132

    def d(p, q):
        return math.hypot((p[1] - q[1]) * cl, (p[2] - q[2]) * 1.1132)

    ok = [True] * len(pts)
    for i in range(1, len(pts) - 1):
        if d(pts[i], pts[i - 1]) > PONTA_M and d(pts[i], pts[i + 1]) > PONTA_M and d(pts[i - 1], pts[i + 1]) < PONTA_M:
            ok[i] = False
    if d(pts[0], pts[1]) > 4 * PONTA_M and len(pts) > 3 and d(pts[1], pts[2]) < PONTA_M:
        ok[0] = False
    if d(pts[-1], pts[-2]) > 4 * PONTA_M and len(pts) > 3 and d(pts[-2], pts[-3]) < PONTA_M:
        ok[-1] = False
    return [p for p, o in zip(pts, ok) if o]


def quebra(pts):
    """
    Separa onde a numeração pula muito sem a casa andar ("72" no meio dos 1100: número
    anotado errado ou outra numeração): cada pedaço vira um trecho; pedaço de 1 ou 2 casas
    ao lado de um grande é erro e sai.
    """
    if len(pts) < 3:
        return [pts]
    cl = math.cos(math.radians(pts[0][2] / 1e5)) * 1.1132

    def d(p, q):
        return math.hypot((p[1] - q[1]) * cl, (p[2] - q[2]) * 1.1132)

    rs = sorted(d(a, b) / (b[0] - a[0]) for a, b in zip(pts, pts[1:]) if b[0] - a[0] >= 2)
    tip = max(0.3, rs[len(rs) // 2]) if rs else 1.0  # metros por número, o comum da rua
    partes, cur = [], [pts[0]]
    for a, b in zip(pts, pts[1:]):
        dn = b[0] - a[0]
        if dn >= 100 and d(a, b) < dn * tip / 4:
            partes.append(cur)
            cur = [b]
        else:
            cur.append(b)
    partes.append(cur)
    maior = max(len(x) for x in partes)
    return [x for x in partes if len(x) >= 3 or len(x) == maior]


def suaviza(pts):
    """Mediana de 5 vizinhos (pela numeração): tira o zigue-zague dos dois lados da rua."""
    if len(pts) < 5:
        return pts
    xs = [p[1] for p in pts]
    ys = [p[2] for p in pts]
    out = []
    for i, (n, _x, _y) in enumerate(pts):
        a, b = max(0, i - 2), min(len(pts), i + 3)
        out.append((n, int(sorted(xs[a:b])[(b - a) // 2]), int(sorted(ys[a:b])[(b - a) // 2])))
    return out


def trechos(xs, ys):
    """Índices de cada trecho: casas ligadas por células vizinhas de ~450 m."""
    cel = TRECHO_GRAU * 1e5
    cells = collections.defaultdict(list)
    for i, (x, y) in enumerate(zip(xs, ys)):
        cells[(int(x // cel), int(y // cel))].append(i)
    pai = {k: k for k in cells}

    def acha(k):
        while pai[k] != k:
            pai[k] = pai[pai[k]]
            k = pai[k]
        return k

    for (a, b) in cells:
        for da in (-1, 0, 1):
            for db in (-1, 0, 1):
                o = (a + da, b + db)
                if o in cells:
                    ra, rb = acha((a, b)), acha(o)
                    if ra != rb:
                        pai[ra] = rb
    comp = collections.defaultdict(list)
    for k, idx in cells.items():
        comp[acha(k)].extend(idx)
    return list(comp.values())


def gera_regiao(args):
    import pyarrow.parquet as pq
    pasta_leaf, nome, ox, oy, destino, acento = args
    t = pq.read_table(pasta_leaf).to_pandas()
    if len(t) == 0:
        return nome, 0, 0, 0
    t["city"] = t["city"].fillna("")
    t["uf"] = t["uf"].fillna("")
    # Nome da rua: o principal junta as casas ("RUA X (ou RUA Y)" é a mesma RUA X, com outro
    # nome que também se acha na busca).
    principal, outros = {}, {}
    for s in t["street"].unique():
        ns = [bonito(n, acento) for n in nomes_da_rua(s)]
        principal[s] = ns[0] if ns else ""
        outros[s] = ns[1:]
    t["nome"] = t["street"].map(principal)
    t = t[t["nome"] != ""]
    if len(t) == 0:
        return nome, 0, 0, 0
    apelidos = collections.defaultdict(collections.Counter)
    for (s, city, uf), c in t.groupby(["street", "city", "uf"], sort=False).size().items():
        for o in outros[s]:
            if o != principal[s]:
                apelidos[(principal[s], city, uf)][o] += int(c)
    # Mesmo número na mesma rua e cidade: a média (prédio com vários apartamentos).
    g = t.groupby(["nome", "city", "uf", "n"], sort=False).agg(x=("x", "mean"), y=("y", "mean"), c=("x", "size")).reset_index()
    ruas, ri = [], {}
    cidades, ci = [], {}
    grupos = []  # (chave morton, rua, cidade, [(n, x, y)])
    for (pn_, city, uf), s in g.groupby(["nome", "city", "uf"], sort=False):
        ap = [o for o, _c in apelidos.get((pn_, city, uf), collections.Counter()).most_common(3)]
        rn = "|".join([pn_] + ap)
        xs, ys = s["x"].to_numpy(), s["y"].to_numpy()
        ns = s["n"].to_numpy()
        for idx in trechos(xs, ys):
            pts = sorted((int(ns[i]), int(round(xs[i])), int(round(ys[i]))) for i in idx)
            pts = tira_pontas(pts)
            if not pts:
                continue
            for parte in quebra(pts):
                parte = suaviza(parte)
                anc = [parte[i] for i in ancoras(parte)]
                if rn not in ri:
                    ri[rn] = len(ruas)
                    ruas.append(rn)
                c = (city, uf)
                if city and c not in ci:
                    ci[c] = len(cidades) + 1
                    cidades.append(c)
                mx = morton(max(0, (anc[0][1] - ox)) >> 6, max(0, (anc[0][2] - oy)) >> 6)
                grupos.append((mx, ri[rn], ci.get(c, 0) if city else 0, anc))
    grupos.sort(key=lambda q: q[0])
    txt = io.StringIO()
    txt.write("END1\n%d\t%d\t%d\t%d\t%d\n" % (len(ruas), len(grupos), len(cidades), ox, oy))
    for c, u in cidades:
        txt.write(f"{c}\t{u}\n")
    for r in ruas:
        txt.write(r + "\n")
    b = bytearray(txt.getvalue().encode("utf-8"))
    px, py = ox, oy
    total = 0
    for _m, r, c, anc in grupos:
        varint(r, b)
        varint(c, b)
        varint(len(anc), b)
        pn = 0
        for k, (n, x, y) in enumerate(anc):
            varint(n if k == 0 else n - pn, b)
            pn = n
            varint(zigzag(x - px), b)
            varint(zigzag(y - py), b)
            px, py = x, y
        total += len(anc)
    dados = gzip.compress(bytes(b), compresslevel=9, mtime=0)
    with open(os.path.join(destino, nome + ".end"), "wb") as f:
        f.write(dados)
    return nome, int(g["c"].sum()), total, len(dados)


def gerar(entrada, raiz, lugares_parquet=None):
    from multiprocessing import Pool

    manifesto = os.path.join(raiz, "manifesto.txt")
    regioes = le_regioes(manifesto)
    if lugares_parquet and lugares_parquet.endswith(".pkl"):
        import pickle
        acento = pickle.load(open(lugares_parquet, "rb"))
    else:
        acento = acentos(lugares_parquet) if lugares_parquet else {}
    print(f"{len(acento)} palavras com acento", flush=True)
    destino = os.path.join(raiz, "e")
    os.makedirs(destino, exist_ok=True)
    tarefas = []
    for k, (nome, ox, oy, _x1, _y1) in enumerate(regioes):
        p = os.path.join(entrada, f"leaf={k}")
        if os.path.isdir(p):
            tarefas.append((p, nome, ox, oy, destino, acento))
    res = {}
    with Pool(max(1, (os.cpu_count() or 2))) as pool:
        for i, (nome, casas, anc, tam) in enumerate(pool.imap_unordered(gera_regiao, tarefas, chunksize=2)):
            res[nome] = (casas, anc, tam)
            if (i + 1) % 50 == 0:
                print(f"  {i + 1}/{len(tarefas)} regiões", flush=True)
    # Manifesto: + endereços (âncoras) e bytes do e/<região>.end em cada região.
    linhas = open(manifesto, encoding="utf-8").read().split("\n")
    i = 0
    while not linhas[i].startswith("regioes\t"):
        i += 1
    n = int(linhas[i].split("\t")[1])
    for j in range(i + 1, i + 1 + n):
        p = linhas[j].split("\t")[:7]
        casas, anc, tam = res.get(p[0], (0, 0, 0))
        linhas[j] = "\t".join(p + [str(anc), str(tam)])
    linhas = [ln for ln in linhas if not ln.startswith("credito_enderecos\t")]
    k = next(j for j, ln in enumerate(linhas) if ln.startswith("credito\t"))
    linhas.insert(k + 1, "credito_enderecos\tIBGE (Cadastro Nacional de Endereços para Fins Estatísticos)")
    with open(manifesto, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(linhas))
    escreve_licenca(raiz)
    casas = sum(v[0] for v in res.values())
    anc = sum(v[1] for v in res.values())
    tam = sum(v[2] for v in res.values())
    maior = max((v[2] for v in res.values()), default=0)
    print(f"{len(res)} regiões com endereço; {casas} casas -> {anc} âncoras; {tam / 1e6:.1f} MB; maior {maior / 1e3:.0f} kB")


LICENCA_IBGE = """

Endereços (busca por rua e número)
----------------------------------
Os endereços com número vêm do Cadastro Nacional de Endereços para Fins Estatísticos (CNEFE)
do Instituto Brasileiro de Geografia e Estatística (IBGE), distribuídos pela Overture Maps
Foundation (tema "addresses"; no Brasil: IBGE, processado pela AddressForAll e publicado pela
OpenAddresses). A Overture informa esses dados do IBGE sob CC0 1.0 (domínio público); o crédito
ao IBGE é dado mesmo assim, como a OpenAddresses pede.
Fonte: IBGE, Cadastro Nacional de Endereços para Fins Estatísticos.
https://www.ibge.gov.br/estatisticas/sociais/populacao/38734-cadastro-nacional-de-enderecos-para-fins-estatisticos.html
Texto da CC0 1.0 mais abaixo, neste arquivo.
Alterações: só ficam endereços com número; casas da mesma rua viram pontos de referência
(a posição dos números entre eles é calculada) e os nomes das ruas ganharam acentos.
"""


def escreve_licenca(raiz):
    p = os.path.join(raiz, "LICENCAS.txt")
    txt = open(p, encoding="utf-8").read()
    marca = "\n\nEndereços (busca por rua e número)\n"
    if marca in txt:
        txt = txt[:txt.index(marca)]
    # Antes dos textos completos das licenças, se o arquivo os tiver no fim.
    corte = txt.find("\n\n=====")
    if corte > 0:
        txt = txt[:corte] + LICENCA_IBGE.rstrip("\n") + txt[corte:]
    else:
        txt = txt.rstrip("\n") + LICENCA_IBGE
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        f.write(txt)


if __name__ == "__main__":
    if len(sys.argv) >= 5 and sys.argv[1] == "baixar":
        baixar(sys.argv[2], sys.argv[3], sys.argv[4])
    elif len(sys.argv) >= 4 and sys.argv[1] == "gerar":
        gerar(sys.argv[2], sys.argv[3], sys.argv[4] if len(sys.argv) > 4 else None)
    else:
        print(__doc__)
        sys.exit(1)

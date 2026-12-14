"""Pinta o render do carro preto em outras cores (mesmo ângulo, luz e faróis).

Uso: python3 pintar_render.py cores.json render.png mascara.png
Gera src_<cor>.png para cada cor; depois cada um passa por ../render_farois.py com a mesma
máscara e o mesmo render_farois_luzes.json (as luzes ficam no mesmo lugar).
A pintura é a máscara do carro menos vidros, faróis, grade, placa, para-choque de baixo e rodas
(polígonos medidos no render de 1680×945, em coordenadas da metade: 840×472).
"""
import sys, json
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
SRC=sys.argv[2]
MASK=sys.argv[3]
im=Image.open(SRC).convert('RGB'); W,H=im.size
car=np.asarray(Image.open(MASK).getchannel('A')).astype(np.float32)/255
S=2  # coordenadas medidas na imagem de 840x472
ex=Image.new('L',(W,H),0); d=ImageDraw.Draw(ex)
def poly(p): d.polygon([(x*S,y*S) for x,y in p],fill=255)
def ell(cx,cy,rx,ry,v=255): d.ellipse([(cx-rx)*S,(cy-ry)*S,(cx+rx)*S,(cy+ry)*S],fill=v)
# vidros
poly([(183,138),(235,88),(300,52),(440,40),(562,40),(548,66),(522,104),(506,141),(380,139),(260,141)])
poly([(548,70),(592,46),(690,50),(742,95),(744,126),(655,134),(560,146)])
# faróis, grade, placa, para-choque de baixo, faróis de neblina
poly([(312,214),(398,188),(468,176),(470,206),(442,228),(380,243),(314,244)])
poly([(22,190),(48,180),(72,212),(70,246),(30,246),(18,225)])
poly([(42,201),(180,194),(330,218),(330,258),(60,254),(30,236)])
poly([(110,260),(234,260),(234,306),(110,306)])
poly([(322,268),(442,262),(440,342),(330,345)])
poly([(6,268),(52,272),(52,338),(8,330)])
poly([(42,282),(330,288),(330,362),(40,358)])
# rodas e pneus
ell(513,335,70,95); ell(788,292,48,84)
poly([(0,350),(445,352),(445,472),(0,472)])
poly([(440,380),(840,330),(840,472),(440,472)])
# retrovisor volta a ser pintura
mir=Image.new('L',(W,H),0); ImageDraw.Draw(mir).ellipse([576*S,108*S,648*S,152*S],fill=255)
ex=np.maximum(0,np.asarray(ex).astype(np.float32)-np.asarray(mir).astype(np.float32))/255
ex=np.asarray(Image.fromarray((ex*255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(7))).astype(np.float32)/255
a=np.asarray(im).astype(np.float32)/255
L=a@np.array([.2126,.7152,.0722],np.float32)
sat=a.max(2)-a.min(2)
paint=car*(1-ex)*(sat<0.18)  # lanterna vermelha e azul da placa ficam
Image.fromarray((paint*255).astype(np.uint8)).save('paintmask.png')
Lb=np.asarray(Image.fromarray((L*255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2.5))).astype(np.float32)/255
def recolor(rgb, gain, spec, gamma, floor=0.0):
    c=np.array(rgb,np.float32)/255
    # sombreado do preto (suavizado, sem o ruído) -> sombreado da cor
    sh=floor+(1-floor)*np.clip((Lb/0.10)**gamma,0,3.0)
    body=c[None,None,:]*np.clip(gain*sh,0,1.6)[...,None]
    hl=np.clip((L-0.30)/0.70,0,1)[...,None]*spec
    out=np.clip(body+hl,0,1)
    out=np.maximum(out, a*(L[...,None]>0.6))  # reflexos fortes continuam brancos
    m=paint[...,None]
    return np.clip(a*(1-m)+out*m,0,1)
colors=json.load(open(sys.argv[1]))
for name,v in colors.items():
    o=recolor(v['rgb'],v.get('gain',0.55),v.get('spec',0.6),v.get('gamma',0.6),v.get('floor',0.0))
    Image.fromarray((o*255).astype(np.uint8)).save(f'src_{name}.png')
    Image.fromarray((o*255).astype(np.uint8)).resize((840,472)).save(f'view_{name}.png')

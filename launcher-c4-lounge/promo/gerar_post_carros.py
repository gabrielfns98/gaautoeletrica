import sys
import os
# Imagem de post (1080x1350) para o grupo de cada carro.
# Uso: gerar_post_carros.py <launcher_dir> <alpha.npy> <saida.jpg> <indice do carro 0-8>
# Tela: telas/carros/garagem-<indice>.png (visual Garagem, 2560x1440)
src = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'gerar_comercial.py')).read().split('if PREVIEW:')[0]
src = src.replace('W, H, FPS = 1920, 1080, 30', 'W, H, FPS = 1080, 1350, 30')
CAR = int(sys.argv[4])
sys.argv = ['x', sys.argv[1], sys.argv[2], sys.argv[3]]
exec(src)
OUTP = sys.argv[3]
SCR['garagem'] = imread('telas/carros/garagem-%d.png' % CAR)
TITULOS = ['Feito para o C4 Lounge', 'Feito para o Onix', 'Feito para o HB20', 'Feito para o Gol',
           'Feito para a Strada', 'Feito para o Corolla', 'Feito para o Civic', 'Feito para a Hilux',
           'Feito para o Peugeot 207']
CORES = ['O carro em 3D, 6 cores'] * 9
CORES[0] = 'O carro em 3D, 7 cores'
CORES[1] = 'Hatch ou sedã, 6 cores'
CORES[2] = 'Hatch ou sedã, 6 cores'
f = BG_DEV.copy() + BOKEH[:H, :W] * 0.45
rgb, a = screen_with('garagem', level=0, sheen=0.35)
q = project(a.shape[1], a.shape[0], 0, -60, 4900, -14, 6)
f *= (1 - 0.65 * np.clip((yy - 880) / 60, 0, 1) * np.clip((1110 - yy) / 60, 0, 1))[..., None]
warp_panel(f, rgb, a, q, reflect=0.0, glow=0.6)
f *= (1 - 0.6 * np.clip((330 - yy) / 330, 0, 1))[..., None]
put_text(f, 'CAR LAUNCHER', T_KICK, W / 2, 80, 9, 0, (0.45, 0.68, 1.0), align='center', tracking=12)
T64 = font('InterDisplay-Black.otf', 76)
put_text(f, TITULOS[CAR], T64, W / 2, 122, 9, 0, align='center')
T36 = font('Inter-SemiBold.otf', 36)
put_text(f, 'Tela inicial nova para a central Android', T36, W / 2, 222, 9, 0, (0.72, 0.78, 0.88), align='center')
diesel = CAR == 7
items = ['Waze e Maps no mapa', 'Consumo em km/L (flex)' if diesel else 'Consumo em km/L (OBD2)',
         'Histórico de viagens', 'Música do celular', CORES[CAR], 'Também para tela em pé']
T30 = font('Inter-SemiBold.otf', 30)
for i, it in enumerate(items):
    c, r = i % 2, i // 2
    x, y = 90 + c * 470, 915 + r * 62
    cv2.circle(f, (x + 10, y + 21), 7, (0.3, 0.6, 1.0), -1, cv2.LINE_AA)
    put_text(f, it, T30, x + 34, y, 9, 0, (0.88, 0.92, 0.98))
nota = ('Consumo em km/L só no motor flex (não no diesel). Usa adaptador OBD2 Bluetooth.' if diesel
        else 'Funciona em qualquer central Android. Consumo usa adaptador OBD2 Bluetooth.')
put_text(f, nota, T_FINE, W / 2, 1200, 9, 0, (0.5, 0.55, 0.65), align='center')
bloom(f)
f = finish(f, 0, bars=False)
Image.fromarray((np.clip(f, 0, 1) * 255).astype(np.uint8)).save(OUTP, quality=92)

import sys
import os
src = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'gerar_comercial.py')).read().split('if PREVIEW:')[0]
src = src.replace('W, H, FPS = 1920, 1080, 30', 'W, H, FPS = 1080, 1350, 30')
sys.argv = ['x', sys.argv[1], sys.argv[2], sys.argv[3]]
exec(src)
OUTP = sys.argv[3]
f = BG_DEV.copy() + BOKEH[:H, :W] * 0.45
# central em 3D
rgb, a = screen_with('garagem', level=0, sheen=0.35)
q = project(a.shape[1], a.shape[0], 0, -60, 4900, -14, 6)
f *= (1 - 0.65 * np.clip((yy - 880) / 60, 0, 1) * np.clip((1110 - yy) / 60, 0, 1))[..., None]
warp_panel(f, rgb, a, q, reflect=0.0, glow=0.6)
f *= (1 - 0.6 * np.clip((330 - yy) / 330, 0, 1))[..., None]
put_text(f, 'C4 LOUNGE LAUNCHER', T_KICK, W / 2, 80, 9, 0, (0.45, 0.68, 1.0), align='center', tracking=12)
T64 = font('InterDisplay-Black.otf', 76)
put_text(f, 'Feito para o C4 Lounge', T64, W / 2, 122, 9, 0, align='center')
T36 = font('Inter-SemiBold.otf', 36)
put_text(f, 'Launcher para a central Android do carro', T36, W / 2, 222, 9, 0, (0.72, 0.78, 0.88), align='center')
# lista de funções em duas colunas
items = ['Waze e Maps no mapa', 'Consumo em km/L (OBD2)', 'Histórico de viagens', 'Música do celular',
         'Seu carro em 3D, na sua cor', 'Três visuais e atalhos']
T30 = font('Inter-SemiBold.otf', 30)
for i, it in enumerate(items):
    c, r = i % 2, i // 2
    x, y = 90 + c * 470, 915 + r * 62
    cv2.circle(f, (x + 10, y + 21), 7, (0.3, 0.6, 1.0), -1, cv2.LINE_AA)
    put_text(f, it, T30, x + 34, y, 9, 0, (0.88, 0.92, 0.98))
# botão
rgbt, at = text_img('R$ 49,90 · Pix ou cartão', T_SUB, (1, 1, 1))
bw, bh = at.shape[1] + 80, 88
pill = np.zeros((bh, bw), np.uint8)
cv2.rectangle(pill, (bh // 2, 0), (bw - bh // 2, bh), 255, -1)
cv2.circle(pill, (bh // 2, bh // 2), bh // 2, 255, -1, cv2.LINE_AA); cv2.circle(pill, (bw - bh // 2, bh // 2), bh // 2, 255, -1, cv2.LINE_AA)
bx, by = int(W / 2 - bw / 2), 1125
over(f, np.ones((bh, bw, 3), np.float32) * np.array([0.24, 0.52, 1.0], np.float32), pill.astype(np.float32) / 255, bx, by)
over(f, rgbt, at, bx + 40, by + 20)
put_text(f, 'Testado em central Android 10, tela 1280×720. Consumo usa adaptador OBD2 Bluetooth.', T_FINE, W / 2, 1262, 9, 0, (0.5, 0.55, 0.65), align='center')
bloom(f)
f = finish(f, 0, bars=False)
Image.fromarray((np.clip(f, 0, 1) * 255).astype(np.uint8)).save(OUTP, quality=92)

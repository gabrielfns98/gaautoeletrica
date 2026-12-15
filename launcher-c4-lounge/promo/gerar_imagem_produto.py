import sys
src = open('film.py').read().split('if PREVIEW:')[0]
src = src.replace('W, H, FPS = 1920, 1080, 30', 'W, H, FPS = 600, 500, 30')
sys.argv = ['x', sys.argv[1], sys.argv[2], sys.argv[3]]
exec(src)
f = BG_CAR.copy() + BOKEH[:H, :W] * 0.35
x, y, s, al = place_car(f, CAR_ON, W / 2 + 10, 300, 560, expo=1.0)
for lx, ly, w_ in LIGHTS: flare(f, x + lx * s, y + ly * s, 0.25 * w_)
f *= (1 - 0.55 * np.clip((150 - yy) / 150, 0, 1))[..., None]
TK = font('Inter-Bold.otf', 20); TT = font('InterDisplay-Black.otf', 54)
put_text(f, 'C4 LOUNGE', TK, W / 2, 34, 9, 0, (0.45, 0.68, 1.0), align='center', tracking=10)
put_text(f, 'Launcher', TT, W / 2, 62, 9, 0, align='center')
bloom(f, thr=0.85, k=0.35)
f = finish(f, 0, bars=False)
Image.fromarray((np.clip(f, 0, 1) * 255).astype(np.uint8)).save(sys.argv[3], quality=92)

# Mapa de profundidade das fotos de cabine (Depth Anything V2 Small, ONNX, da onnx-community no Hugging Face).
# uso: python3 profundidade_cabines.py model.onnx pasta_saida foto1.jpg foto2.jpg ...
# Saída: <nome>.npy (0 = longe, 1 = perto) e <nome>.png para conferir. Precisa de onnxruntime, numpy e Pillow.
import sys, numpy as np, onnxruntime as ort
from PIL import Image
sess = ort.InferenceSession(sys.argv[1], providers=['CPUExecutionProvider'])
inp = sess.get_inputs()[0].name
for path in sys.argv[3:]:
    im = Image.open(path).convert('RGB')
    W, H = im.size
    w = 14 * 52; h = int(round(H * w / W / 14)) * 14
    x = np.asarray(im.resize((w, h), Image.BICUBIC)).astype(np.float32) / 255.0
    x = (x - np.array([0.485, 0.456, 0.406], np.float32)) / np.array([0.229, 0.224, 0.225], np.float32)
    x = x.transpose(2, 0, 1)[None]
    d = sess.run(None, {inp: x})[0][0]
    d = np.asarray(Image.fromarray(d.astype(np.float32)).resize((W, H), Image.BICUBIC))
    lo, hi = np.percentile(d, 1), np.percentile(d, 99.5)
    d = np.clip((d - lo) / (hi - lo), 0, 1).astype(np.float32)
    name = path.split('/')[-1].rsplit('.', 1)[0]
    np.save(sys.argv[2] + '/' + name + '.npy', d)
    Image.fromarray((d * 255).astype(np.uint8)).save(sys.argv[2] + '/' + name + '.png')
    print('ok', name, d.shape)

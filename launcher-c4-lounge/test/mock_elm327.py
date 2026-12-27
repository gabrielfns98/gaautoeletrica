"""ELM327 simulado (Wi-Fi/TCP) imitando um C4 Lounge 2.0 Flex: sem MAF, com MAP.
Uso: python3 mock_elm327.py [porta]   (padrão 35000)
Também serve para testar o app de verdade: rode no PC e configure o adaptador Wi-Fi com o IP do PC."""
import socket, sys, time, threading

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 35000
# --sem-auto: a busca automática (ATSP0) falha e só o protocolo 6 (CAN 11/500) responde.
NOAUTO = "--sem-auto" in sys.argv
# --duas-centrais: o câmbio automático (TCU) responde ao 0100 antes do motor, como no C4 Lounge AT6.
MULTI = "--duas-centrais" in sys.argv
# --falhas: adaptador que às vezes não traz a resposta (NO DATA): temperatura em 1 de cada 2
# pedidos, pressão do coletor em 1 de cada 3 e rotação em 1 de cada 5.
FAILS = "--falhas" in sys.argv
ASKED = {}
T0 = None
# Códigos de falha gravados (some depois do modo 04).
DTCS = {"on": True}

def state():
    t = time.time() - T0
    if t < 4:      # acelerando 0 -> 60 km/h
        v = 15 * t; return dict(v=v, rpm=900 + 600 * t, map=70, load=60, fs=2)
    if t < 8:      # cruzeiro 100 km/h, 2500 rpm, MAP 55 kPa
        return dict(v=100, rpm=2500, map=55, load=45, fs=2)
    if t < 10:     # freio-motor: corte de combustível
        return dict(v=80, rpm=1800, map=22, load=10, fs=4)
    return dict(v=0, rpm=800, map=35, load=25, fs=2)   # marcha lenta

def answer(cmd, proto="0", headers=False):
    c = cmd.upper().replace(" ", "")
    if c in ("03", "07", "04"):
        if c == "04":
            DTCS["on"] = False
            return "44" if not MULTI else "44\r44"
        if c == "07":
            return "7E8 02 47 00" if headers else "47 00"
        if not DTCS["on"]:
            return ("7E8 02 43 00" + ("\r7E9 02 43 00" if MULTI else "")) if headers else "43 00"
        if not headers:
            return "43 02 01 33 03 01"
        # Motor: P0133 e P0301 em quadro único; câmbio: P0700 + 3 códigos em vários quadros.
        eng = "7E8 06 43 02 01 33 03 01"
        tcu = "7E9 10 0C 43 05 07 00 07 31\r7E9 21 07 40 07 15 07 20 00"
        return eng + ("\r" + tcu if MULTI else "")
    if NOAUTO and not c.startswith("AT") and proto != "6":
        return "SEARCHING...\rUNABLE TO CONNECT" if proto == "0" else "NO DATA"
    if c == "ATZ": return "\r\rELM327 v1.5"
    if c == "ATI": return "ELM327 v1.5"
    if c == "ATDP": return "AUTO, ISO 15765-4 (CAN 11/500)"
    if c == "ATRV": return "13.9V"
    if c.startswith("AT"): return "OK"
    s = state()
    pids = {
        "0100": "41 00 BE 3E B0 13",   # sem 0x10 (MAF); 0x01 suportado
        "0120": "41 20 80 02 20 01",
        "0140": "41 40 40 00 40 00",
        "010D": "41 0D %02X" % int(s["v"]),
        "010C": "41 0C %02X %02X" % divmod(int(s["rpm"] * 4), 256),
        "010B": "41 0B %02X" % s["map"],
        "010F": "41 0F %02X" % (30 + 40),
        "0103": "41 03 %02X 00" % s["fs"],
        "0104": "41 04 %02X" % int(s["load"] * 255 / 100),
        "0105": "41 05 %02X" % (90 + 40),
        "0106": "41 06 82",            # +1,6%
        "0107": "41 07 7E",            # -1,6%
        "0142": "NO DATA",             # anunciado mas não responde
        "012F": "NO DATA",
        "0152": "41 52 45",            # 27% etanol
        "0101": "41 01 82 07 E5 00" if DTCS["on"] else "41 01 00 07 E5 00",  # luz de injeção, 2 códigos
    }
    if MULTI:
        tcu = {"0100": "41 00 80 08 00 01", "0120": "41 20 00 00 00 00"}
        if c in tcu: return ("SEARCHING...\r" if c == "0100" else "") + tcu[c] + "\r" + pids[c]
    if c == "0100": return "SEARCHING...\r" + pids[c]
    if FAILS and c in ("0105", "010B", "010C"):
        n = ASKED[c] = ASKED.get(c, 0) + 1
        if n % {"0105": 2, "010B": 3, "010C": 5}[c] == 0: return "NO DATA"
    return pids.get(c, "NO DATA")

def client(conn):
    global T0
    echo, buf, proto, headers = True, b"", "0", False
    while True:
        d = conn.recv(256)
        if not d: return
        buf += d
        while b"\r" in buf:
            line, buf = buf.split(b"\r", 1)
            cmd = line.decode().strip()
            if not cmd: continue
            cu = cmd.upper().replace(" ", "")
            if cu == "ATE0": echo = False
            if cu.startswith("ATSP"): proto = cu[4:] or "0"
            if cu == "ATH1": headers = True
            if cu == "ATH0": headers = False
            if cmd.upper() == "0100" and T0 is None: T0 = time.time()
            if T0 is None: T0 = time.time()
            time.sleep(0.02)  # latência típica de adaptador
            out = (cmd + "\r" if echo else "") + answer(cmd, proto, headers) + "\r\r>"
            conn.sendall(out.encode())

srv = socket.socket(); srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
srv.bind(("0.0.0.0", PORT)); srv.listen(1)
print("mock ELM327 na porta", PORT, flush=True)
while True:
    c, _ = srv.accept(); threading.Thread(target=client, args=(c,), daemon=True).start()

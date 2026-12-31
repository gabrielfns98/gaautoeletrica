// Recebe o relatório do teste da porta do launcher (botão ENVIAR RELATÓRIO) e escreve nos logs
// da Vercel, em partes. Nada fica guardado aqui: o dono lê pelos logs, que somem em pouco tempo.
// GET ?t=algo só responde "ok" (para testar se está no ar).
module.exports = async (req, res) => {
  res.setHeader('Cache-Control', 'no-store');
  if (req.method === 'GET') {
    const t = String((req.query && req.query.t) || '').replace(/[^\w-]/g, '').slice(0, 40);
    console.log('RELATORIO ping ' + t);
    res.statusCode = 200;
    res.setHeader('Content-Type', 'text/plain; charset=utf-8');
    return res.end('ok');
  }
  if (req.method !== 'POST') {
    res.statusCode = 405;
    return res.end('use POST');
  }
  let body;
  try { body = req.body; } catch (e) { body = undefined; }
  if (body === undefined) {
    body = await new Promise((ok) => {
      let s = '';
      const done = () => ok(s);
      setTimeout(done, 3000);
      req.on('data', (c) => { if (s.length < 400000) s += c; });
      req.on('end', done);
      req.on('error', done);
    });
  }
  if (Buffer.isBuffer(body)) body = body.toString('utf8');
  if (typeof body === 'string') {
    try { body = JSON.parse(body); } catch (e) { body = { texto: body }; }
  }
  body = body || {};
  const id = String(body.id || '').replace(/[^A-Za-z0-9]/g, '').slice(0, 10)
    || Math.random().toString(36).slice(2, 7).toUpperCase();
  const v = String(body.v || '').replace(/[^\w. -]/g, '').slice(0, 40);
  const app = String(body.app || '').replace(/[^\w.]/g, '').slice(0, 60);
  const texto = String(body.texto || '').slice(0, 200000);
  const parts = [];
  for (let i = 0; i < texto.length; i += 1500) parts.push(texto.slice(i, i + 1500));
  console.log(`RELATORIO ${id} inicio v=${v} app=${app} partes=${parts.length} tamanho=${texto.length}`);
  parts.forEach((p, i) => console.log(`RELATORIO ${id} parte ${i + 1}/${parts.length}\n${p}`));
  res.statusCode = 200;
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.end(JSON.stringify({ ok: true, id, partes: parts.length }));
};

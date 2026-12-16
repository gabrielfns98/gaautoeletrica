R = '/home/user/gaautoeletrica/launcher-c4-lounge/'
s = open(R + 'loja-onix/index.html', encoding='utf-8').read()


def rep(old, new, count=1):
    global s
    n = s.count(old)
    assert n == count, (n, old[:80])
    s = s.replace(old, new)


CARS = ['C4 Lounge', 'Onix e Onix Plus', 'HB20 e HB20S', 'Gol', 'Strada', 'Corolla', 'Civic', 'Hilux', 'Peugeot 207']

rep('<title>Onix Launcher · feito para o Onix</title>', '<title>Car Launcher · o seu carro na tela da central Android</title>')
rep('content="Launcher feito para a central Android do Onix e do Onix Plus: rota do Waze e Maps, consumo em km/L pelo OBD2, histórico de viagens, música e o seu Onix na tela. R$ 49,90, Pix ou cartão."',
    'content="Tela inicial para central Android com o seu carro em 3D: C4 Lounge, Onix, HB20, Gol, Strada, Corolla, Civic, Hilux e Peugeot 207. Rota do Waze e Maps, consumo em km/L, histórico de viagens e música. R$ 49,90, Pix ou cartão."')
rep('<meta property="og:title" content="Onix Launcher">', '<meta property="og:title" content="Car Launcher">')
rep('content="Launcher feito para a central Android do Onix e do Onix Plus. R$ 49,90, Pix ou cartão."',
    'content="O seu carro na tela da central Android. 9 carros, 6 cores. R$ 49,90, Pix ou cartão."')
rep('<div class="brand">ONIX <b>LAUNCHER</b></div>', '<div class="brand">CAR <b>LAUNCHER</b></div>')
rep('<span class="kick">ONIX LAUNCHER</span>', '<span class="kick">CAR LAUNCHER</span>')
rep('<h1>Feito para o Onix</h1>', '<h1>O seu carro na tela da central</h1>')
rep('<p class="lead">Launcher para a central Android do Onix e do Onix Plus. O seu Onix na tela, rota do Waze e do Maps, consumo em km/L, histórico de viagens e música do celular, tudo na tela inicial.</p>',
    '<p class="lead">Uma nova tela inicial para a central Android. Você escolhe o seu carro e a cor dele, e tem rota do Waze e do Maps, consumo em km/L, histórico de viagens e música do celular na mesma tela.</p>')

# capa: as telas dos 9 carros se alternando
slides = '\n'.join(
    '        <img src="img/tela-%d.webp" alt="Tela inicial com o %s" width="1280" height="720"%s>' % (
        i, c, '' if i == 0 else ' loading="lazy"') for i, c in enumerate(CARS))
rep('''      <div class="film rv">
        <img src="img/capa.webp" alt="Tela inicial com o Onix no meio" width="1280" height="720">
      </div>''', '''      <div class="film rv" id="film">
%s
        <div class="film-tag" id="film-tag">C4 Lounge</div>
      </div>''' % slides)
rep('.film video,.film img{display:block;width:100%;height:auto;aspect-ratio:16/9;object-fit:cover;background:#000}',
    '''.film video,.film img{display:block;width:100%;height:auto;aspect-ratio:16/9;object-fit:cover;background:#000}
.film img+img{position:absolute;inset:0}
.film img{transition:opacity .9s ease}
.film img+img:not(.on){opacity:0}
.film.go img:first-child:not(.on){opacity:0}
.film-tag{position:absolute;left:50%;top:14px;transform:translateX(-50%);font-size:13px;font-weight:700;letter-spacing:.06em;
  background:rgba(7,9,13,.72);border:1px solid var(--line);border-radius:999px;padding:6px 14px;color:var(--tx)}''')
rep('<span class="chip">Hatch e Plus em 3D, 6 cores</span>', '<span class="chip">9 carros em 3D, 6 cores</span>')
rep('Rota no Onix', 'Rota no Launcher', 3)
rep('<img src="img/garagem.webp" alt="Visual Garagem com o Onix Plus no meio da tela"', '<img src="img/tela-5.webp" alt="Visual Garagem com o Corolla no meio da tela"')
rep('<h3>O seu Onix no meio da tela</h3>', '<h3>O seu carro no meio da tela</h3>')
rep('<p>O Onix em 3D, hatch ou sedã, na cor do seu, com relógio, velocidade e consumo de um lado e a música do outro.</p>',
    '<p>O seu carro em 3D, no modelo e na cor do seu, com relógio, velocidade e consumo de um lado e a música do outro.</p>')
rep('<img src="img/classico.webp" alt="Visual clássico com atalhos"', '<img src="img/classico.webp" alt="Visual Clássico com atalhos"')

cards = '\n'.join('''        <figure class="car"><img src="img/carro-%d.webp" alt="%s em 3D" loading="lazy" width="640" height="333"><figcaption>%s</figcaption></figure>''' % (i, c, c) for i, c in enumerate(CARS))
rep('''        <h2>Hatch ou sedã, na cor do seu</h2>
        <p>Branco, prata, cinza, preto, vermelho ou azul. Escolha no menu Visual e o seu Onix aparece no meio da tela.</p>
      </div>
      <div class="shot rv" style="transform:none"><img src="img/cores.webp" alt="Onix hatch e Onix Plus nas 6 cores" loading="lazy" width="1500" height="1000"></div>''',
    '''        <h2>Escolha o seu carro</h2>
        <p>Cada um em 6 cores: branco, prata, cinza, preto, vermelho e azul. O app pergunta qual é o seu carro na primeira vez que abre, e dá para trocar depois no menu Visual.</p>
      </div>
      <div class="garage rv">
%s
      </div>
      <p class="garage-note rv">O seu carro não está na lista? O app funciona igual em qualquer carro. Só a imagem do meio da tela é de outro modelo: escolha o mais parecido com o seu.</p>''' % cards)
rep('/* carro */', '''/* carros */
.garage{display:grid;grid-template-columns:repeat(3,1fr);gap:14px}
.car{background:var(--card);border:1px solid var(--line);border-radius:16px;overflow:hidden;margin:0}
.car img{width:100%;height:auto;aspect-ratio:640/333;object-fit:cover}
.car figcaption{padding:12px 16px 14px;font-weight:700;font-size:16px}
.garage-note{text-align:center;color:var(--mut);font-size:15px;max-width:720px;margin:24px auto 0}
/* carro */''')
rep('.steps,.compat,.cars{grid-template-columns:1fr}', '.steps,.compat,.cars{grid-template-columns:1fr}\n  .garage{grid-template-columns:1fr 1fr;gap:10px}\n  .film-tag{top:8px;font-size:11px;padding:4px 10px}\n  .car figcaption{font-size:14px;padding:9px 12px 11px}')

rep('Quando ela perguntar, escolha o Onix Launcher como tela inicial.', 'Quando ela perguntar, escolha o Car Launcher como tela inicial e depois escolha o seu carro.')
rep('<li>O app nasceu num C4 Lounge e usa o OBD2 padrão, que o Onix também tem</li>',
    '<li>O consumo usa a tomada OBD2 padrão, que os carros a gasolina e flex vendidos no Brasil desde 2010 têm</li>')
rep('<li>Não funciona na central de fábrica (MyLink), só em central Android</li>',
    '<li>Não funciona na central original de fábrica, só em central Android</li>\n            <li>O consumo em km/L é para motor a gasolina ou flex. Em carro a diesel a conta ainda não fica certa</li>')
rep('<div class="kick">ONIX LAUNCHER</div>', '<div class="kick">CAR LAUNCHER</div>')
rep('alt="Telas Garagem, Painel e Clássico do Onix numa central de tela em pé"', 'alt="Telas Garagem, Painel e Clássico numa central de tela em pé"')
rep('O resto do app funciona normal sem ele: mapa, música, o Onix na tela e atalhos.', 'O resto do app funciona normal sem ele: mapa, música, o carro na tela e atalhos.')
rep('''          <summary>Já foi testado num Onix?</summary>
          <p>O app foi feito e testado num C4 Lounge com central Android 10. No Onix funciona do mesmo jeito, porque a tela inicial, o mapa e a música não dependem do carro e o consumo usa o OBD2 padrão. Se algo não funcionar no seu, você tem 7 dias para pedir o dinheiro de volta.</p>''',
    '''          <summary>Já foi testado no meu carro?</summary>
          <p>O app foi feito e testado num C4 Lounge com central Android 10. Nos outros carros funciona do mesmo jeito, porque a tela inicial, o mapa e a música não dependem do carro e o consumo usa o OBD2 padrão. Se algo não funcionar no seu, você tem 7 dias para pedir o dinheiro de volta.</p>
        </details>
        <details>
          <summary>Meu carro não está na lista. Funciona?</summary>
          <p>Funciona. Mapa, música, consumo e atalhos não dependem do carro. Só a imagem do meio da tela vai ser de outro modelo, então escolha o mais parecido com o seu. Se preferir, o visual Clássico não mostra carro nenhum.</p>
        </details>
        <details>
          <summary>Dá para trocar o carro ou a cor depois?</summary>
          <p>Sim. No menu Visual da tela inicial você troca o carro, o modelo e a cor quando quiser.</p>''')
rep('''    Onix Launcher · app independente, sem ligação com a Chevrolet, a GM ou o fabricante da central.<br>
    Chevrolet, Onix e MyLink são marcas dos seus donos e aparecem aqui só para dizer em qual carro o app funciona.''',
    '''    Car Launcher · app independente, sem ligação com as montadoras ou com o fabricante da central.<br>
    Os nomes dos carros e das marcas pertencem aos seus donos e aparecem aqui só para dizer em qual carro o app funciona.''')

rep('''// aparece ao rolar''', '''// capa: troca o carro a cada 2,6 s
(function () {
  var imgs = document.querySelectorAll('#film img'), tag = document.getElementById('film-tag'), i = 0;
  var nomes = %s;
  if (!imgs.length) return;
  imgs[0].classList.add('on');
  document.getElementById('film').classList.add('go');
  window.addEventListener('load', function () { imgs.forEach(function (im) { im.loading = 'eager'; }); });
  if (window.matchMedia && matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  setInterval(function () {
    imgs[i].classList.remove('on');
    i = (i + 1) %% imgs.length;
    imgs[i].loading = 'eager';
    imgs[i].classList.add('on');
    tag.textContent = nomes[i];
  }, 2600);
})();

// aparece ao rolar''' % ('[' + ', '.join("'%s'" % c for c in CARS) + ']'))

rep("""
        <div class="feat rv">
          <div class="shot"><img src="img/classico.webp" alt="Visual Clássico com atalhos" loading="lazy" width="1280" height="720"></div>
          <div class="txt">
            <div class="n">VISUAL</div>
            <h3>Três visuais e atalhos do seu jeito</h3>
            <p>Escolha entre os visuais Garagem, Painel e Clássico, a cor de destaque e o app de cada atalho. Os apps da central continuam lá: rádio, Bluetooth, câmera de ré e configurações.</p>
          </div>
        </div>
      </div>""", """
      </div>
      <div class="vis rv">
        <div class="txt vis-txt">
          <div class="n">VISUAL</div>
          <h3>Três visuais e atalhos do seu jeito</h3>
          <p>Escolha o visual da tela inicial, a cor de destaque e o app de cada atalho. Os apps da central continuam lá: rádio, Bluetooth, câmera de ré e configurações.</p>
        </div>
        <div class="vis-grid">
          <figure><div class="shot"><img src="img/tela-5.webp" alt="Visual Garagem" loading="lazy" width="1280" height="720"></div>
            <figcaption><b>Garagem</b>O seu carro no meio da tela</figcaption></figure>
          <figure><div class="shot"><img src="img/painel-corolla.webp" alt="Visual Painel" loading="lazy" width="1280" height="720"></div>
            <figcaption><b>Painel</b>Mapa, carro e música lado a lado</figcaption></figure>
          <figure><div class="shot"><img src="img/classico.webp" alt="Visual Clássico" loading="lazy" width="1280" height="720"></div>
            <figcaption><b>Clássico</b>Atalhos grandes, sem o carro</figcaption></figure>
        </div>
      </div>""")
rep('/* carros */', """/* três visuais */
.vis-txt{text-align:center;max-width:720px;margin:0 auto 30px}
.vis-grid{display:grid;grid-template-columns:repeat(3,1fr);gap:16px}
.vis-grid figure{margin:0}
.vis-grid .shot{transform:none}
.vis-grid figcaption{margin-top:12px;text-align:center;color:var(--mut);font-size:14px}
.vis-grid figcaption b{display:block;color:var(--tx);font-size:17px;font-weight:700;margin-bottom:2px}
/* carros */""")
rep('  .garage{grid-template-columns:1fr 1fr;gap:10px}', '  .garage{grid-template-columns:1fr 1fr;gap:10px}\n  .vis-grid{grid-template-columns:1fr;gap:22px}')

i = s.index('  <section id="carro">'); j = s.index('  <section id="como">')
bloco = s[i:j]; s = s[:i] + s[j:]
k = s.index('  <section id="funcoes">'); s = s[:k] + bloco + s[k:]
open(R + 'loja-carros/index.html', 'w', encoding='utf-8').write(s)
print('ok', len(s))

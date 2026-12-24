const { chromium } = require('playwright');
(async () => {
  const dir = __dirname + '/';
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 1080, height: 1350 }, deviceScaleFactor: +(process.argv[2] || 2) });
  for (const n of (process.argv[3] ? process.argv[3].split(',') : ['c4', 'geral'])) {
    await p.goto('file://' + dir + n + '.html');
    await p.waitForLoadState('networkidle');
    await p.evaluate(() => document.fonts.ready);
    const info = await p.evaluate(() => {
      const r = s => { const e = document.querySelector(s); if (!e) return null; const b = e.getBoundingClientRect(); return [Math.round(b.top), Math.round(b.bottom)]; };
      return { head: r('.head'), pe: r('.pe'), hero: r('.hero'), row: r('.row'), grid: r('.grid') || r('.grid13'), label: r('.label'), foot: r('.foot'),
               fonts: [...document.fonts].filter(f => f.status === 'loaded').map(f => f.family + f.weight).join(',') };
    });
    console.log(n, JSON.stringify(info));
    await p.screenshot({ path: dir + 'out-' + n + '.png' });
  }
  await b.close();
})();

/* ============================================================
   SAFRA LIMS — o catálogo que chegou depois da gaveta

   O laboratório guardou o trabalho antes de o sistema ganhar um
   elemento novo (a areia, o silte) ou de um pacote mudar de
   composição. Ao abrir, o que é novo entra; o que o laboratório
   cadastrou ou editou fica como está.
   ============================================================ */

interface ParametroMinimo {
  id: string;
  codigo: string;
  grupoId: string;
}

interface PacoteMinimo {
  id: string;
  codigo: string;
  grupoId: string;
  parametroIds: string[];
  preco?: number;
}

const mesmaComposicao = (a: readonly string[], b: readonly string[]) =>
  a.length === b.length && [...a].sort().join('|') === [...b].sort().join('|');

export function completarCatalogo<
  P extends ParametroMinimo,
  T extends PacoteMinimo,
  E extends { parametros: P[]; tiposAnalise: T[] },
>(
  estado: E,
  catalogo: { parametros: readonly P[]; tiposAnalise: readonly T[] },
  pacotesAnteriores: Readonly<Record<string, ReadonlyArray<readonly string[]>>> = {},
): E {
  /* Elemento novo entra, a menos que o laboratório já tenha um com o
     mesmo código no grupo: dois "AREIA" no solo confundiriam a grade,
     a fórmula e o laudo. */
  const idsParametro = new Set(estado.parametros.map((p) => p.id));
  const codigos = new Set(estado.parametros.map((p) => `${p.grupoId}|${p.codigo.toUpperCase()}`));
  const novosParametros = catalogo.parametros.filter(
    (p) => !idsParametro.has(p.id) && !codigos.has(`${p.grupoId}|${p.codigo.toUpperCase()}`),
  );
  const parametros = novosParametros.length > 0 ? [...estado.parametros, ...novosParametros] : estado.parametros;
  const existe = new Set(parametros.map((p) => p.id));

  const doCatalogo = new Map(catalogo.tiposAnalise.map((t) => [t.id, t]));
  let mudou = novosParametros.length > 0;

  const pacotes = estado.tiposAnalise.map((t) => {
    const atual = doCatalogo.get(t.id);
    const anteriores = pacotesAnteriores[t.id];
    if (!atual || !anteriores) return t;
    // Só troca o pacote que ainda está como o sistema o trouxe.
    if (!anteriores.some((velha) => mesmaComposicao(velha, t.parametroIds))) return t;
    const parametroIds = atual.parametroIds.filter((id) => existe.has(id));
    if (mesmaComposicao(parametroIds, t.parametroIds)) return t;
    mudou = true;
    return { ...t, parametroIds, preco: t.preco ?? atual.preco };
  });

  const idsPacote = new Set(pacotes.map((t) => t.id));
  const codigosPacote = new Set(pacotes.map((t) => t.codigo.toUpperCase()));
  const novosPacotes = catalogo.tiposAnalise.filter(
    (t) => !idsPacote.has(t.id) && !codigosPacote.has(t.codigo.toUpperCase())
      && t.parametroIds.every((id) => existe.has(id)),
  );
  if (novosPacotes.length > 0) mudou = true;

  if (!mudou) return estado;
  return { ...estado, parametros, tiposAnalise: [...pacotes, ...novosPacotes] };
}

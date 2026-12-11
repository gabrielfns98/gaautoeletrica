/* ============================================================
   BANCADA — etiquetas impressas na massa de demonstração
   ------------------------------------------------------------
   Etiqueta sai por pedido, logo depois do protocolo, e o pedido
   sai inteiro: nada de uma etiqueta verde solta no meio de um
   lote ainda por imprimir. Os pedidos mais recentes esperam a
   impressão, como no balcão de manhã; os anteriores já estão
   etiquetados. Contar pedidos, e não "os de hoje", garante fila
   para mostrar a qualquer hora do dia.
   ============================================================ */

import type { Amostra, LoteRecepcao } from '../types';

/** Quantos pedidos, dos mais recentes, ficam esperando a etiqueta. */
export const PEDIDOS_A_ETIQUETAR = 2;

const VINTE_MINUTOS = 20 * 60_000;

/** Quando a etiqueta de cada amostra já etiquetada saiu (id → instante). */
export function etiquetasDaDemonstracao(
  amostras: Pick<Amostra, 'id' | 'loteRecepcaoId' | 'dataRecepcao'>[],
  lotes: Pick<LoteRecepcao, 'id' | 'dataRecepcao'>[],
): Map<string, string> {
  const esperando = new Set(
    [...lotes]
      .sort((a, b) => Date.parse(b.dataRecepcao) - Date.parse(a.dataRecepcao))
      .slice(0, PEDIDOS_A_ETIQUETAR)
      .map((l) => l.id),
  );
  const marcas = new Map<string, string>();
  for (const a of amostras) {
    if (esperando.has(a.loteRecepcaoId)) continue;
    const t = Date.parse(a.dataRecepcao);
    if (!Number.isNaN(t)) marcas.set(a.id, new Date(t + VINTE_MINUTOS).toISOString());
  }
  return marcas;
}

/**
 * Demonstração guardada no navegador antes de a marcação existir:
 * nenhuma amostra tem etiqueta impressa, e a tela mostraria o acervo
 * inteiro "a imprimir". Completa do mesmo jeito que a massa nova. Se
 * alguma já tem a marca, a pessoa já usou a tela: nada é mexido.
 */
export function completarEtiquetasDemonstracao<
  T extends { amostras: Amostra[]; lotesRecepcao: LoteRecepcao[] },
>(estado: T): T {
  if (estado.amostras.length === 0 || estado.amostras.some((a) => a.etiquetaImpressaEm)) return estado;
  const marcas = etiquetasDaDemonstracao(estado.amostras, estado.lotesRecepcao);
  if (marcas.size === 0) return estado;
  return {
    ...estado,
    amostras: estado.amostras.map((a) => (marcas.has(a.id) ? { ...a, etiquetaImpressaEm: marcas.get(a.id) } : a)),
  };
}

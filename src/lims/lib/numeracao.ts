/* ============================================================
   BANCADA — a numeração do balcão

   Pedido e amostra recebem número em sequência, como no livro de
   entrada do laboratório: o próximo é o que vem depois do maior do
   ano (a mesma regra do número de laudo, em liberacao.ts).

   Antes o número saía de "tamanho da lista + uma base", e isso
   pulava: com os 210 pedidos da demonstração, o primeiro pedido novo
   saía 80 números adiante do último e a primeira amostra nova uns
   5.800. Na importação a base era outra e o número de pedido chegava
   a repetir um que já existia.
   ============================================================ */

/** A maior sequência entre os números que começam com o prefixo, mais um; 1 se não há nenhum. */
export function proximaSequencia(numeros: Iterable<string>, prefixo: string): number {
  let maior = 0;
  for (const n of numeros) {
    if (!n.startsWith(prefixo)) continue;
    const seq = Number(n.slice(prefixo.length));
    if (Number.isInteger(seq) && seq > maior) maior = seq;
  }
  return maior + 1;
}

/** O número de pedido: REC-2026-0820 é o de sequência 820 em 2026. */
export const montarNumeroPedido = (ano: number, seq: number) => `REC-${ano}-${String(seq).padStart(4, '0')}`;

/** O próximo número de pedido do ano: REC-2026-1030 depois de REC-2026-1029. */
export const proximoNumeroPedido = (numeros: Iterable<string>, ano: number) =>
  montarNumeroPedido(ano, proximaSequencia(numeros, `REC-${ano}-`));

/** O começo do protocolo de amostra no ano: "26." em 2026. */
export const prefixoProtocolo = (ano: number) => `${String(ano).slice(2)}.`;

/** O protocolo da amostra: 26.016192 é o de sequência 16.192 em 2026. */
export const montarProtocolo = (ano: number, seq: number) => `${prefixoProtocolo(ano)}${String(seq).padStart(6, '0')}`;

/** A sequência da próxima amostra do ano (a primeira de um pedido novo). */
export const proximaSequenciaProtocolo = (protocolos: Iterable<string>, ano: number) =>
  proximaSequencia(protocolos, prefixoProtocolo(ano));

/**
 * Compara pela sequência: o protocolo 26.016139 antes do 26.016174, o
 * pedido REC-2026-0999 antes do REC-2026-1000, e o ano anterior antes
 * do atual. Um só comparador para tudo: criar um a cada comparação pesa
 * em lista de milhares.
 */
export const compararNumero: (a: string, b: string) => number =
  new Intl.Collator('pt-BR', { numeric: true }).compare;

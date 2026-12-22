/* ============================================================
   BANCADA — a etiqueta da amostra

   Mora fora da página de etiquetas porque a bancada reimprime uma
   avulsa a partir do detalhe da amostra, e a etiqueta reimpressa
   tem de sair idêntica à da folha: é o mesmo código de barras que o
   leitor vai ler na importação.

   Além do número e do cliente, a etiqueta traz o que o saco de
   amostra do balcão costuma trazer: pedido, material, identificação
   do cliente, datas e nota fiscal. Quem pega a amostra na bancada
   não precisa abrir o sistema para saber o que tem na mão.
   ============================================================ */

import { CodigoBarras } from './CodigoBarras';
import { data as formatarData } from '../lib/format';
import type { DadosEtiqueta } from '../lib/dadosEtiqueta';
import type { Amostra } from '../types';

export type FormatoEtiqueta = 'a4-3x8' | 'a4-2x7' | 'termica';

/** Medidas reais das folhas de etiqueta mais comuns no mercado. */
export const FORMATOS_ETIQUETA: Record<FormatoEtiqueta, {
  rotulo: string; colunas: number; largura: string; altura: string; barras: number;
}> = {
  'a4-3x8': { rotulo: 'A4 · 3 × 8', colunas: 3, largura: '63.5mm', altura: '33.9mm', barras: 24 },
  'a4-2x7': { rotulo: 'A4 · 2 × 7', colunas: 2, largura: '99.1mm', altura: '38.1mm', barras: 28 },
  termica: { rotulo: 'Térmica 50 × 25', colunas: 1, largura: '50mm', altura: '25mm', barras: 18 },
};

/** Ano com dois dígitos: na etiqueta cada milímetro conta. */
const dataCurta = (d: string) => formatarData(d).replace(/\/\d{2}(\d{2})$/, '/$1');

const PRIORIDADE = { urgente: 'Urgente', emergencial: 'Emergencial' } as const;

export function Etiqueta({ amostra, dados, formato }: {
  amostra: Amostra; dados: DadosEtiqueta; formato: FormatoEtiqueta;
}) {
  const { altura, barras } = FORMATOS_ETIQUETA[formato];
  /* Na térmica de 50 mm a nota fiscal não cabe inteira, e número de
     nota cortado pela metade é pior que nota nenhuma. */
  const termica = formato === 'termica';
  const { cliente, grupo, pedido } = dados;
  const prioridade = amostra.prioridade === 'normal' ? undefined : PRIORIDADE[amostra.prioridade];
  const datas = [
    `Entrada ${dataCurta(amostra.dataRecepcao)}`,
    amostra.dataColeta ? `Coleta ${dataCurta(amostra.dataColeta)}` : '',
    !termica && pedido?.notaFiscalRemessa ? `NF ${pedido.notaFiscalRemessa}` : '',
  ].filter(Boolean).join(' · ');

  return (
    <div
      className="etiqueta flex flex-col justify-between overflow-hidden border border-dashed border-neutral-300 px-2 py-1.5 text-black"
      style={{ height: altura }}
    >
      <div className="flex items-center justify-between gap-1.5 text-[0.58rem] leading-none">
        <span className="truncate font-semibold uppercase tracking-wide">{cliente}</span>
        {prioridade && (
          <span className="shrink-0 border border-black px-0.5 text-[0.5rem] font-bold uppercase">{prioridade}</span>
        )}
      </div>

      <div className="flex justify-center">
        <CodigoBarras valor={amostra.protocolo} altura={barras} largura={1.3} />
      </div>

      <div className="flex items-baseline justify-between gap-2 leading-none">
        <span className="shrink-0 font-mono text-[0.72rem] font-semibold tracking-tight">{amostra.protocolo}</span>
        {pedido && (
          <span className="truncate text-[0.55rem]">
            {!termica && 'Pedido '}<span className="font-semibold">{pedido.numero}</span>
          </span>
        )}
      </div>

      <div className="flex items-baseline justify-between gap-2 text-[0.6rem] leading-tight">
        <span className="truncate font-semibold">{grupo?.nome}</span>
        {amostra.profundidade && <span className="shrink-0">{amostra.profundidade}</span>}
      </div>

      <p className="truncate text-[0.6rem] leading-tight">{amostra.identificacaoCampo}</p>

      <p className="truncate text-[0.52rem] leading-tight">{datas}</p>
    </div>
  );
}

/**
 * Uma etiqueta sozinha, pronta para o `window.print()` — a reimpressão
 * que a recepção faz quando a etiqueta original rasgou ou borrou.
 */
export function FolhaEtiquetaAvulsa({ amostra, dados, formato = 'termica' }: {
  amostra: Amostra; dados: DadosEtiqueta; formato?: FormatoEtiqueta;
}) {
  return (
    <div
      className="folha-etiquetas grid w-max justify-start gap-2 bg-white p-3"
      style={{ gridTemplateColumns: FORMATOS_ETIQUETA[formato].largura }}
    >
      <Etiqueta amostra={amostra} dados={dados} formato={formato} />
    </div>
  );
}

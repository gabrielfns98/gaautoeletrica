/* ============================================================
   SAFRA LIMS — folha da planilha do setor

   Desenha um formulário de controle do laboratório em branco, do
   tamanho do papel: o número da amostra e as análises de cada linha
   são escritos à mão na bancada. As medidas estão em milímetros
   porque o que importa aqui é a folha impressa, não a tela.
   ============================================================ */

import { cn } from '@/lib/utils';

import {
  ALTURA_CABECALHO, ALTURA_LINHA_RODAPE, ALTURA_TITULO_COLUNA, AREA_UTIL, alturaDaLinha,
} from '../../data/planilhasSetor';
import type { FormularioSetor, PlanilhaSetor, TabelaRodape } from '../../data/planilhasSetor';

export function PaginaSetor({
  planilha, rodapeEmissao,
}: {
  planilha: PlanilhaSetor;
  /** "Minha unidade · impressa em 11/12/2026 pelo Safra LIMS" */
  rodapeEmissao: string;
}) {
  const util = AREA_UTIL[planilha.orientacao];
  const altura = alturaDaLinha(planilha);
  const lado = planilha.formularios.length > 1;

  return (
    <section
      className={cn(
        'pagina-planilha pagina-setor mx-auto bg-white text-neutral-900',
        planilha.orientacao === 'retrato' && 'pagina-retrato',
      )}
      style={{ width: `${util.largura}mm` }}
      data-planilha={planilha.id}
    >
      <div className={cn(lado && 'grid grid-cols-2 gap-[6mm]')}>
        {planilha.formularios.map((f) => (
          <Formulario key={f.titulo} formulario={f} alturaLinha={altura} compacto={lado} />
        ))}
      </div>
      <p className="mt-[2mm] text-[7.5pt] text-neutral-500">{rodapeEmissao}</p>
    </section>
  );
}

function Formulario({
  formulario: f, alturaLinha, compacto,
}: { formulario: FormularioSetor; alturaLinha: number; compacto: boolean }) {
  const agrupado = f.grupos.some((g) => g.rotulo);
  const borda = 'border border-neutral-500';

  return (
    <div>
      {/* Cabeçalho: o que o analista escreve antes de começar. */}
      {compacto ? (
        <div className={cn(borda, 'grid grid-cols-2 text-[8pt]')} style={{ minHeight: `${ALTURA_CABECALHO + 6}mm` }}>
          <p className="col-span-2 border-b border-neutral-500 py-[1mm] text-center text-[10pt] font-bold tracking-wide">
            {f.titulo}
          </p>
          <Casa rotulo="PEDIDO" className="border-r border-neutral-500" />
          <Casa rotulo="DATA" />
          <Casa rotulo="ANALISTA" className="col-span-2 border-t border-neutral-500" />
        </div>
      ) : (
        <div
          className={cn(borda, 'grid grid-cols-[1fr_2.2fr_1.3fr_1fr] items-stretch text-[8pt]')}
          style={{ height: `${ALTURA_CABECALHO}mm` }}
        >
          <Casa rotulo="PEDIDO" className="border-r border-neutral-500" />
          <p className="flex items-center justify-center border-r border-neutral-500 px-2 text-center text-[11pt] font-bold tracking-wide">
            {f.titulo}
          </p>
          <Casa rotulo="ANALISTA" className="border-r border-neutral-500" />
          <Casa rotulo="DATA" />
        </div>
      )}

      <table className="mt-[1.5mm] w-full table-fixed border-collapse text-[7.5pt]">
        <colgroup>
          {f.identificacao.map((c, i) => (
            // "Nº" ao lado do nome é estreito; sozinho, o número da amostra pede espaço.
            <col key={c} style={{ width: i === 0 && f.identificacao.length > 1 ? '9mm' : compacto ? '26mm' : '30mm' }} />
          ))}
          {f.grupos.flatMap((g, gi) => g.colunas.map((c, ci) => <col key={`${gi}-${ci}`} />))}
        </colgroup>
        <thead>
          <tr style={{ height: `${ALTURA_TITULO_COLUNA}mm` }}>
            {f.identificacao.map((c) => (
              <th key={c} rowSpan={agrupado ? 2 : 1} className={cn(borda, 'bg-neutral-100 px-1 font-semibold')}>{c}</th>
            ))}
            {f.grupos.map((g, gi) => (g.rotulo ? (
              <th key={gi} colSpan={g.colunas.length} className={cn(borda, 'bg-neutral-100 px-1 text-[8pt] font-bold')}>
                {g.rotulo}
              </th>
            ) : g.colunas.map((c) => (
              <th key={`${gi}-${c}`} rowSpan={agrupado ? 2 : 1} className={cn(borda, 'bg-neutral-100 px-0.5 font-semibold')}>
                {c}
              </th>
            ))))}
          </tr>
          {agrupado && (
            <tr style={{ height: `${ALTURA_TITULO_COLUNA}mm` }}>
              {f.grupos.flatMap((g, gi) => (g.rotulo ? g.colunas.map((c, ci) => (
                <th
                  key={`${gi}-${ci}`}
                  className={cn(
                    // Letra menor e entrelinha curta: "m(a)/250" numa casa estreita
                    // quebra em duas linhas sem passar da altura da linha de título.
                    borda, 'px-0.5 py-0 text-[6.5pt] font-medium leading-[1.05] [overflow-wrap:anywhere]',
                    // O resultado da análise se destaca das casas de cálculo.
                    ci === g.colunas.length - 1 ? 'bg-neutral-200' : 'bg-neutral-50',
                  )}
                >
                  {quebraNaBarra(c)}
                </th>
              )) : []))}
            </tr>
          )}
        </thead>
        <tbody>
          {Array.from({ length: f.linhas }, (_, i) => (
            <tr key={i} style={{ height: `${alturaLinha}mm` }}>
              {f.identificacao.map((c, ci) => (
                <td key={c} className={cn(borda, 'px-1 text-center text-[8pt] font-semibold')}>
                  {ci === 0 ? f.rotulosLinha?.[i] ?? '' : ''}
                </td>
              ))}
              {f.grupos.flatMap((g, gi) => g.colunas.map((c, ci) => (
                <td
                  key={`${gi}-${ci}`}
                  className={cn(
                    borda,
                    // Linha dupla entre uma análise e a próxima: a mão não troca de coluna.
                    ci === 0 && gi > 0 && 'border-l-2 border-l-neutral-700',
                  )}
                />
              )))}
            </tr>
          ))}
        </tbody>
      </table>

      {f.rodape.length > 0 && (
        <div className="rodape-planilha mt-[3mm] flex items-start gap-[2mm]">
          {f.rodape.map((t) => <TabelaDoRodape key={t.titulo} tabela={t} />)}
        </div>
      )}
    </div>
  );
}

/** "m(a)/250" quebra depois da barra, e não no meio do número. */
const quebraNaBarra = (texto: string) => texto.replace(/\//g, '/\u200b');

/** Rótulo e espaço para escrever. */
function Casa({ rotulo, className }: { rotulo: string; className?: string }) {
  return (
    <p className={cn('flex items-center gap-1 px-[2mm] font-semibold', className)}>
      {rotulo}:
    </p>
  );
}

function TabelaDoRodape({ tabela: t }: { tabela: TabelaRodape }) {
  const linhas = t.itens ?? Array.from({ length: t.linhas ?? 1 }, () => '');
  const borda = 'border border-neutral-500';
  return (
    <table className="table-fixed border-collapse text-[6.5pt]" style={{ flex: t.colunas.length }}>
      <thead>
        <tr style={{ height: `${ALTURA_LINHA_RODAPE}mm` }}>
          <th colSpan={t.colunas.length} className={cn(borda, 'bg-neutral-100 px-0.5 font-bold leading-tight')}>
            {t.titulo}
          </th>
        </tr>
        <tr style={{ height: `${ALTURA_LINHA_RODAPE}mm` }}>
          {t.colunas.map((c) => (
            <th key={c} className={cn(borda, 'px-0.5 font-semibold leading-tight')}>{c}</th>
          ))}
        </tr>
      </thead>
      <tbody>
        {linhas.map((item, i) => (
          <tr key={i} style={{ height: `${ALTURA_LINHA_RODAPE}mm` }}>
            {t.colunas.map((c, ci) => (
              <td key={c} className={cn(borda, 'px-0.5 text-center')}>{ci === 0 ? item : ''}</td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

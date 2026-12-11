/* ============================================================
   SAFRA LIMS — folha da planilha do setor

   Desenha um formulário de controle do laboratório em branco, do
   tamanho do papel: o número da amostra e as análises de cada linha
   são escritos à mão na bancada. Com padrão de referência, a folha
   traz no alto a faixa aceita de cada elemento e a linha do padrão.
   As medidas estão em milímetros porque o que importa aqui é a folha
   impressa, não a tela.
   ============================================================ */

import { cn } from '@/lib/utils';

import {
  ALTURA_CABECALHO, ALTURA_LINHA_PADRAO, ALTURA_LINHA_RODAPE, ALTURA_TITULO_COLUNA, AREA_UTIL,
  alturaDaLinha, textoDaFaixa,
} from '../../data/planilhasSetor';
import type { FormularioSetor, PlanilhaSetor, TabelaRodape } from '../../data/planilhasSetor';
import { faixaDoPadrao } from '../../data/catalogo';
import type { PadraoReferencia } from '../../data/catalogo';

const BORDA = 'border border-neutral-500';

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
  const borda = BORDA;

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
            <col key={c} style={{ width: larguraDaIdentificacao(f, i, compacto) }} />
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
                {g.unidade && <span className="ml-[0.8mm] text-[6.5pt] font-medium">{g.unidade}</span>}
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
          {f.padrao && <LinhasDoPadrao formulario={f} padrao={f.padrao} alturaLinha={alturaLinha} />}
          {Array.from({ length: f.linhas }, (_, i) => (
            <tr key={i} style={{ height: `${alturaLinha}mm` }}>
              {f.identificacao.map((c, ci) => (
                <td key={c} className={cn(borda, 'px-1 text-center text-[8pt] font-semibold')}>
                  {ci === 0 ? f.rotulosLinha?.[i] ?? '' : ''}
                </td>
              ))}
              {f.grupos.flatMap((g, gi) => g.colunas.map((c, ci) => (
                <td key={`${gi}-${ci}`} className={cn(borda, divisoria(f, gi, ci))} />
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

/**
 * No alto da folha, a faixa aceita do padrão sob cada elemento (na casa
 * do resultado, a última do grupo) e, embaixo, a linha em branco onde
 * vai o resultado do padrão. Quem confere bate uma com a outra antes
 * de passar às amostras.
 */
function LinhasDoPadrao({
  formulario: f, padrao, alturaLinha,
}: { formulario: FormularioSetor; padrao: PadraoReferencia; alturaLinha: number }) {
  return (
    <>
      <tr className="linha-faixa" style={{ height: `${ALTURA_LINHA_PADRAO}mm` }}>
        <td colSpan={f.identificacao.length} className={cn(BORDA, 'bg-neutral-100 px-1 text-center text-[7.5pt] font-bold')}>
          PADRÃO
        </td>
        {f.grupos.flatMap((g, gi) => g.colunas.map((c, ci) => {
          const faixa = ci === g.colunas.length - 1 ? faixaDoPadrao(padrao, g.codigo) : undefined;
          return (
            <td
              key={`${gi}-${ci}`}
              className={cn(
                BORDA, divisoria(f, gi, ci),
                'bg-neutral-50 px-0.5 py-0 text-center text-[6.5pt] font-semibold leading-[1.1]',
              )}
            >
              {faixa ? textoDaFaixa(faixa) : ''}
            </td>
          );
        }))}
      </tr>
      <tr className="linha-padrao" style={{ height: `${alturaLinha}mm` }}>
        <td colSpan={f.identificacao.length} className={cn(BORDA, 'px-1 py-0 text-center text-[7pt] font-bold leading-none')}>
          {padrao.nome}
        </td>
        {f.grupos.flatMap((g, gi) => g.colunas.map((c, ci) => (
          <td key={`${gi}-${ci}`} className={cn(BORDA, divisoria(f, gi, ci))} />
        )))}
      </tr>
    </>
  );
}

/**
 * "Nº" ao lado do nome é estreito; sozinho, o número da amostra pede
 * espaço. O formulário que traz a largura de cada coluna manda nela.
 */
function larguraDaIdentificacao(f: FormularioSetor, i: number, compacto: boolean): string {
  const propria = f.larguraIdentificacao?.[i];
  if (propria !== undefined) return `${propria}mm`;
  if (i === 0 && f.identificacao.length > 1) return '9mm';
  return compacto ? '26mm' : '30mm';
}

/** Linha dupla entre uma análise e a próxima: a mão não troca de coluna. */
const divisoria = (f: FormularioSetor, gi: number, ci: number) =>
  ci === 0 && gi > 0 && !f.linhaSimples && 'border-l-2 border-l-neutral-700';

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
  const borda = BORDA;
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

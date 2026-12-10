/* ============================================================
   SAFRA LIMS — planilha de trabalho

   A amostra etiquetada chega à bancada e ganha uma planilha: a
   corrida na ordem da bandeja, com uma casa em branco para cada
   leitura. O analista anota ali, e depois os mesmos números são
   digitados na grade de Resultados — a planilha é o registro
   primário que a auditoria pede para ver.

   Uma folha por pacote, em paisagem: a fertilidade completa tem
   dezenove colunas e em retrato não cabe. A versão de conferência
   traz os valores já lançados, para quem confere o que foi digitado
   contra o que foi lido.

   As regras de papel estão em bancada.css (.folha-planilha).
   ============================================================ */

import { useState } from 'react';
import { Printer } from 'lucide-react';

import { cn } from '@/lib/utils';
import { Button } from '@/components/ui/button';
import {
  Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle,
} from '@/components/ui/dialog';

import { useBancada } from '../../data/store';
import { dataHora, dataISOLocal, hora, numero } from '../../lib/format';
import { NOME_SISTEMA } from '../../marca';
import { Segmentos } from '../../components/primitivos';
import type { Amostra, Ensaio, Parametro, TipoAnalise } from '../../types';

export interface BlocoPlanilha {
  chave: string;
  pacote?: TipoAnalise;
  amostras: Amostra[];
  colunas: Parametro[];
}

type Versao = 'branco' | 'conferencia';

export function PlanilhaTrabalho({
  aberta, aoFechar, blocos, ensaioDe,
}: {
  aberta: boolean;
  aoFechar: () => void;
  blocos: BlocoPlanilha[];
  ensaioDe: (amostraId: string, parametroId: string) => Ensaio | undefined;
}) {
  const [versao, setVersao] = useState<Versao>('branco');

  return (
    <Dialog open={aberta} onOpenChange={(a) => { if (!a) aoFechar(); }}>
      <DialogContent className="max-h-[92vh] overflow-y-auto sm:max-w-6xl">
        <DialogHeader className="sem-impressao">
          <DialogTitle>Planilha de trabalho</DialogTitle>
          <DialogDescription>
            Vai para a bancada com as amostras: o analista anota as leituras e depois lança aqui em Resultados.
            Uma folha por pacote, em paisagem.
          </DialogDescription>
        </DialogHeader>

        <Folhas blocos={blocos} ensaioDe={ensaioDe} versao={versao} setVersao={setVersao} />
      </DialogContent>
    </Dialog>
  );
}

/**
 * Montado só com o diálogo aberto: a hora de emissão é a da abertura,
 * e não muda enquanto a pessoa escolhe a versão e imprime.
 */
function Folhas({
  blocos, ensaioDe, versao, setVersao,
}: {
  blocos: BlocoPlanilha[];
  ensaioDe: (amostraId: string, parametroId: string) => Ensaio | undefined;
  versao: Versao;
  setVersao: (v: Versao) => void;
}) {
  const { estado, unidade, usuario } = useBancada();
  const [emitidaEm] = useState(() => new Date());

  // PT-aaaammdd-hhmm, no fuso do laboratório: dá para achar a folha
  // arquivada pela data, e duas corridas no mesmo dia não se confundem.
  const base = `PT-${dataISOLocal(emitidaEm).replace(/-/g, '')}-${hora(emitidaEm).slice(0, 5).replace(':', '')}`;
  const numeroDa = (i: number) => (blocos.length > 1 ? `${base}-${i + 1}` : base);
  const conferencia = versao === 'conferencia';

  /* O que tem fórmula ativa sai da conta, não da bancada: SB, CTC, V%.
     Fórmula de grupo vale só para o grupo; a geral vale para todos. */
  const calculadosDo = (grupoId: string | undefined) => new Set(
    estado.formulas
      .filter((f) => f.ativa && (!f.grupoId || f.grupoId === grupoId))
      .map((f) => f.parametroId),
  );
  const total = blocos.reduce((s, b) => s + b.amostras.length, 0);

  const imprimir = () => {
    // O nome do PDF salvo é o título da página.
    const titulo = document.title;
    document.title = `Planilha de trabalho ${base}`;
    window.print();
    document.title = titulo;
  };

  return (
    <>
      <div className="sem-impressao flex flex-wrap items-center justify-between gap-3">
        <Segmentos
          valor={versao}
          aoMudar={setVersao}
          opcoes={[
            { valor: 'branco', rotulo: 'Em branco' },
            { valor: 'conferencia', rotulo: 'Com resultados lançados' },
          ]}
        />
        <div className="flex items-center gap-3">
          <span className="num text-xs text-muted-foreground">
            {total} {total === 1 ? 'amostra' : 'amostras'} · {blocos.length} {blocos.length === 1 ? 'folha' : 'folhas'}
          </span>
          <Button onClick={imprimir} className="gap-2">
            <Printer className="h-4 w-4" /> Imprimir planilha
          </Button>
        </div>
      </div>

      <div className="overflow-x-auto">
        <article className="folha-planilha min-w-[60rem] rounded-[var(--radius)] border border-[hsl(var(--border))] bg-white p-6 text-neutral-900">
          {blocos.map((bloco, i) => {
            const grupo = estado.grupos.find((g) => g.id === bloco.amostras[0]?.grupoId);
            const primeira = bloco.amostras[0]?.protocolo;
            const ultima = bloco.amostras[bloco.amostras.length - 1]?.protocolo;
            // Poucas colunas: largura fixa e a sobra vai para observações.
            // Muitas: elas dividem a folha, e a observação desce para o rodapé.
            const n = bloco.colunas.length;
            const larga = n <= 8;
            const comObs = n <= 12;
            const estreita = n > 12;
            const calculados = calculadosDo(bloco.amostras[0]?.grupoId);
            return (
              <section key={bloco.chave} className="pagina-planilha">
                <header className="flex items-start justify-between gap-6 border-b border-neutral-300 pb-3">
                  <div>
                    <p className="font-marca text-xl leading-tight">{unidade.nome}</p>
                    <p className="mt-0.5 text-[11px] text-neutral-600">
                      {unidade.municipio}/{unidade.uf}
                      {unidade.acreditacao && ` · ${unidade.acreditacao}`}
                    </p>
                  </div>
                  <div className="text-right">
                    <p className="text-[10px] font-semibold uppercase tracking-[0.14em] text-neutral-500">
                      Planilha de trabalho{conferencia && ' · conferência'}
                    </p>
                    <p className="num text-xl font-semibold leading-tight">{numeroDa(i)}</p>
                    <p className="text-[11px] text-neutral-600">
                      Emitida em {dataHora(emitidaEm)} por {usuario.nome}
                    </p>
                  </div>
                </header>

                <div className="grid grid-cols-3 gap-x-8 gap-y-1.5 border-b border-neutral-200 py-2.5 text-[11px]">
                  <Par rotulo="Análise" valor={grupo?.nome ?? '—'} />
                  <Par
                    rotulo="Pacote"
                    valor={bloco.pacote ? `${bloco.pacote.codigo} — ${bloco.pacote.nome}` : 'Ensaios avulsos'}
                  />
                  <Par
                    rotulo="Amostras"
                    valor={`${bloco.amostras.length} · ${primeira}${ultima && ultima !== primeira ? ` a ${ultima}` : ''}`}
                  />
                  <Par rotulo="Data da análise" />
                  <Par rotulo="Equipamento" />
                  <Par rotulo="Lote de reagente" />
                </div>

                <table className="mt-3 w-full table-fixed border-collapse text-[11px]">
                  <colgroup>
                    <col className={estreita ? 'w-[3.6rem]' : 'w-[4.2rem]'} />
                    <col className={estreita ? 'w-[5.2rem]' : 'w-[5.6rem]'} />
                    <col className={estreita ? 'w-[7.5rem]' : 'w-[9.5rem]'} />
                    {bloco.colunas.map((p) => <col key={p.id} className={larga ? 'w-[5.5rem]' : undefined} />)}
                    {comObs && <col className={larga ? undefined : 'w-[5rem]'} />}
                  </colgroup>
                  <thead>
                    <tr className="bg-neutral-100 text-[10px] text-neutral-600">
                      <th className="border border-neutral-400 px-1.5 py-1 text-left font-semibold">Pos.</th>
                      <th className="border border-neutral-400 px-1.5 py-1 text-left font-semibold">Nº da amostra</th>
                      <th className="border border-neutral-400 px-1.5 py-1 text-left font-semibold">Identificação</th>
                      {bloco.colunas.map((p) => (
                        <th
                          key={p.id}
                          title={p.nome}
                          className="border border-neutral-400 px-0.5 py-1 text-center align-top font-semibold leading-tight [overflow-wrap:anywhere]"
                        >
                          <span className={cn('block text-neutral-900', n > 20 && 'text-[8.5px]')}>{p.codigo}</span>
                          {p.unidade && <span className="block text-[9px] font-normal">{p.unidade}</span>}
                          {calculados.has(p.id) && <span className="block text-[9px] font-normal italic">calc.</span>}
                        </th>
                      ))}
                      {comObs && (
                        <th className="border border-neutral-400 px-1.5 py-1 text-left font-semibold">Obs.</th>
                      )}
                    </tr>
                  </thead>
                  <tbody>
                    {bloco.amostras.map((a, linha) => (
                      <tr key={a.id} className="h-8">
                        <td className="num border border-neutral-400 px-1.5 text-neutral-600">
                          {a.posicaoBandeja ?? linha + 1}
                        </td>
                        <td className="num border border-neutral-400 px-1.5 font-semibold">{a.protocolo}</td>
                        <td className="truncate border border-neutral-400 px-1.5">{a.identificacaoCampo}</td>
                        {bloco.colunas.map((p) => {
                          const ensaio = ensaioDe(a.id, p.id);
                          if (!ensaio) {
                            // Não foi pedido: a casa vem cinza para ninguém analisar à toa.
                            return (
                              <td key={p.id} className="celula-nao-pedida border border-neutral-400 bg-neutral-100 text-center text-neutral-400">—</td>
                            );
                          }
                          const valor = conferencia && ensaio.valor !== undefined
                            ? numero(ensaio.valor, p.casasDecimais)
                            : '';
                          return (
                            <td
                              key={p.id}
                              className={cn(
                                'num border border-neutral-400 px-0.5 text-center',
                                // O sistema calcula: a casa vem hachurada, ninguém preenche.
                                calculados.has(p.id) && 'celula-calculada text-neutral-500',
                              )}
                            >
                              {valor}
                            </td>
                          );
                        })}
                        {comObs && <td className="border border-neutral-400" />}
                      </tr>
                    ))}
                  </tbody>
                </table>

                <footer className="rodape-planilha mt-4 grid grid-cols-[minmax(0,1.4fr)_minmax(0,1fr)_minmax(0,1fr)] gap-8 text-[11px] text-neutral-600">
                  <div>
                    <p className="mb-1 font-semibold text-neutral-700">Observações</p>
                    <div className="border-b border-neutral-400 pb-5" />
                    <div className="border-b border-neutral-400 pb-5" />
                  </div>
                  <div className="self-end text-center">
                    <div className="mb-1 border-b border-neutral-400 pb-8" />
                    Analista — data
                  </div>
                  <div className="self-end text-center">
                    <div className="mb-1 border-b border-neutral-400 pb-8" />
                    Conferido por — data
                  </div>
                </footer>
                <p className="mt-3 flex flex-wrap items-center gap-x-4 gap-y-1 text-[10px] text-neutral-500">
                  <span className="inline-flex items-center gap-1.5">
                    <span className="celula-nao-pedida inline-block h-3 w-5 border border-neutral-400 bg-neutral-100" />
                    análise não solicitada para a amostra
                  </span>
                  {calculados.size > 0 && bloco.colunas.some((p) => calculados.has(p.id)) && (
                    <span className="inline-flex items-center gap-1.5">
                      <span className="celula-calculada inline-block h-3 w-5 border border-neutral-400" />
                      calculado pelo sistema — não preencher
                    </span>
                  )}
                  <span>Lance os valores em Resultados pelo número da amostra · Emitida pelo {NOME_SISTEMA}</span>
                </p>
              </section>
            );
          })}
        </article>
      </div>
    </>
  );
}

/** Rótulo e valor; sem valor, uma linha para preencher à mão. */
function Par({ rotulo, valor }: { rotulo: string; valor?: string }) {
  return (
    <p className="flex items-end gap-2">
      <span className="shrink-0 text-neutral-500">{rotulo}</span>
      {valor
        ? <span className="min-w-0 truncate font-medium">{valor}</span>
        : <span className="mb-0.5 flex-1 border-b border-neutral-400" />}
    </p>
  );
}

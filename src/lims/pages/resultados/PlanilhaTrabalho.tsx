/* ============================================================
   SAFRA LIMS — planilha de trabalho

   Duas folhas, porque há dois jeitos de trabalhar:

   · Do setor — a planilha que o laboratório imprime por setor, em
     branco. Cada amostra ganha um número; o responsável escreve o
     número à mão e marca na linha as análises que ela vai fazer.
     Para o setor que tem formulário próprio (os de controle dos
     fertilizantes, os do foliar), sai o formulário; para os outros,
     uma folha em branco por pacote, com as colunas do pacote.

   · Da corrida — as amostras pesquisadas já listadas, na ordem da
     bandeja, com uma casa em branco para cada leitura pedida. A
     versão de conferência traz os valores lançados, para quem confere
     o que foi digitado contra o que foi lido. No setor que corre um
     padrão de referência (o PIATV 4 do foliar), a folha abre com a
     faixa aceita de cada elemento e a linha do padrão.

   Uma folha por pacote ou formulário, em paisagem (o de enxofre e
   umidade vai em pé). As regras de papel estão em bancada.css
   (.folha-planilha).
   ============================================================ */

import { useMemo, useState } from 'react';
import { Printer } from 'lucide-react';

import { cn } from '@/lib/utils';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import {
  Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle,
} from '@/components/ui/dialog';

import { useBancada } from '../../data/store';
import { faixaDoPadrao, padraoDoGrupo } from '../../data/catalogo';
import { planilhasDoGrupo, textoDaFaixa } from '../../data/planilhasSetor';
import { formulaDeLeitura } from '../../lib/formula';
import { data as fData, dataHora, dataISOLocal, hora, numero } from '../../lib/format';
import { NOME_SISTEMA } from '../../marca';
import { Segmentos } from '../../components/primitivos';
import { SelecaoBusca } from '../../components/SelecaoBusca';
import type { Amostra, Ensaio, Formula, Parametro, TipoAnalise } from '../../types';
import { PaginaSetor } from './PlanilhaSetor';

export interface BlocoPlanilha {
  chave: string;
  pacote?: TipoAnalise;
  amostras: Amostra[];
  colunas: Parametro[];
}

export type AbaPlanilha = 'setor' | 'corrida';
type Versao = 'branco' | 'conferencia';

/** Linhas da folha em branco de pacote: as mesmas da planilha de controle. */
const LINHAS_EM_BRANCO = 22;

export function PlanilhaTrabalho({
  aberta, aoFechar, blocos, ensaioDe, abaInicial = 'setor', grupoInicial,
}: {
  aberta: boolean;
  aoFechar: () => void;
  blocos: BlocoPlanilha[];
  ensaioDe: (amostraId: string, parametroId: string) => Ensaio | undefined;
  abaInicial?: AbaPlanilha;
  /** a análise do filtro, para a planilha do setor já abrir nela */
  grupoInicial?: string;
}) {
  return (
    <Dialog open={aberta} onOpenChange={(a) => { if (!a) aoFechar(); }}>
      <DialogContent className="max-h-[92vh] overflow-y-auto sm:max-w-6xl">
        <DialogHeader className="sem-impressao">
          <DialogTitle>Planilha de trabalho</DialogTitle>
          <DialogDescription>
            Do setor: a folha em branco de cada setor, para escrever o número da amostra e marcar as análises à mão.
            Da corrida: as amostras pesquisadas já listadas.
          </DialogDescription>
        </DialogHeader>

        <Conteudo
          blocos={blocos} ensaioDe={ensaioDe}
          abaInicial={abaInicial} grupoInicial={grupoInicial}
        />
      </DialogContent>
    </Dialog>
  );
}

/**
 * Montado só com o diálogo aberto: a hora de emissão é a da abertura,
 * e não muda enquanto a pessoa escolhe a folha e imprime.
 */
function Conteudo({
  blocos, ensaioDe, abaInicial, grupoInicial,
}: {
  blocos: BlocoPlanilha[];
  ensaioDe: (amostraId: string, parametroId: string) => Ensaio | undefined;
  abaInicial: AbaPlanilha;
  grupoInicial?: string;
}) {
  const { estado } = useBancada();
  const [emitidaEm] = useState(() => new Date());
  const [aba, setAba] = useState<AbaPlanilha>(abaInicial);
  const [versao, setVersao] = useState<Versao>('branco');

  /* ---- do setor ---- */
  const grupos = useMemo(
    () => estado.grupos.filter((g) => g.ativo !== false && (planilhasDoGrupo(g.id).length > 0
      || estado.tiposAnalise.some((t) => t.ativo && t.grupoId === g.id))),
    [estado.grupos, estado.tiposAnalise],
  );
  const [grupoId, setGrupoId] = useState(() => (
    grupoInicial && grupos.some((g) => g.id === grupoInicial) ? grupoInicial
      : grupos.find((g) => planilhasDoGrupo(g.id).length > 0)?.id ?? grupos[0]?.id ?? ''
  ));

  /* O setor com formulário próprio imprime os formulários; o que não
     tem, uma folha em branco por pacote ativo da análise. Formulário
     de uma etapa só sai junto das folhas dos pacotes, a não ser que o
     setor tenha também o formulário das análises (o foliar: matéria
     seca e macro e micro). */
  const formularios = useMemo(() => planilhasDoGrupo(grupoId), [grupoId]);
  const soFormularios = formularios.some((f) => !f.complementar);
  const pacotes = useMemo(
    () => (soFormularios ? [] : estado.tiposAnalise.filter((t) => t.ativo && t.grupoId === grupoId)),
    [soFormularios, estado.tiposAnalise, grupoId],
  );
  const opcoes = [
    ...formularios.map((f) => ({ id: f.id, nome: f.nome })),
    ...pacotes.map((t) => ({ id: t.id, nome: t.codigo })),
  ];

  const [desmarcadas, setDesmarcadas] = useState<ReadonlySet<string>>(() => new Set());
  const escolhidas = opcoes.filter((o) => !desmarcadas.has(o.id));
  const alternar = (id: string) => setDesmarcadas((atual) => {
    const nova = new Set(atual);
    if (nova.has(id)) nova.delete(id); else nova.add(id);
    return nova;
  });

  /* ---- da corrida ---- */
  const totalCorrida = blocos.reduce((s, b) => s + b.amostras.length, 0);
  const base = `PT-${dataISOLocal(emitidaEm).replace(/-/g, '')}-${hora(emitidaEm).slice(0, 5).replace(':', '')}`;

  const folhas = aba === 'setor' ? escolhidas.length : blocos.length;
  const imprimir = () => {
    // O nome do PDF salvo é o título da página.
    const titulo = document.title;
    const grupo = estado.grupos.find((g) => g.id === grupoId)?.nome ?? '';
    document.title = aba === 'setor' ? `Planilha do setor ${grupo} ${dataISOLocal(emitidaEm)}` : `Planilha de trabalho ${base}`;
    window.print();
    document.title = titulo;
  };

  return (
    <>
      <div className="sem-impressao flex flex-wrap items-center justify-between gap-3">
        <Segmentos
          valor={aba}
          aoMudar={setAba}
          opcoes={[
            { valor: 'setor', rotulo: 'Do setor (em branco)' },
            { valor: 'corrida', rotulo: 'Da corrida', contagem: totalCorrida },
          ]}
        />
        <div className="flex items-center gap-3">
          <span className="num text-xs text-muted-foreground">
            {aba === 'corrida' && `${totalCorrida} ${totalCorrida === 1 ? 'amostra' : 'amostras'} · `}
            {folhas} {folhas === 1 ? 'folha' : 'folhas'}
          </span>
          <Button onClick={imprimir} className="gap-2" disabled={folhas === 0}>
            <Printer className="h-4 w-4" /> Imprimir {folhas === 1 ? 'a folha' : `${folhas} folhas`}
          </Button>
        </div>
      </div>

      {aba === 'setor' ? (
        <>
          <div className="sem-impressao space-y-3 rounded-[var(--radius)] border border-[hsl(var(--line-soft))] p-4">
            <div className="flex flex-wrap items-end gap-4">
              <div className="w-64">
                <p className="label-micro mb-2">Setor (análise)</p>
                <SelecaoBusca
                  id="planilha-setor"
                  valor={grupoId}
                  aoMudar={(v) => { setGrupoId(v); setDesmarcadas(new Set()); }}
                  opcoes={grupos.map((g) => ({ valor: g.id, rotulo: g.nome.toUpperCase(), codigo: g.abreviacao }))}
                  className="h-9"
                />
              </div>
              <p className="max-w-xl flex-1 text-xs leading-relaxed text-muted-foreground">
                {soFormularios
                  ? 'Os formulários de controle do setor, como o laboratório usa. Escreva o número da amostra na linha e marque as análises que ela vai fazer.'
                  : formularios.length > 0
                    ? 'O formulário do setor, como o laboratório usa, e uma folha em branco por pacote, com as colunas do pacote.'
                    : 'Este setor ainda não tem formulário próprio: sai uma folha em branco por pacote, com as colunas do pacote.'}
              </p>
            </div>
            {opcoes.length > 0 && (
              <div className="flex flex-wrap gap-2" role="group" aria-label="Folhas para imprimir">
                {opcoes.map((o) => {
                  const marcada = !desmarcadas.has(o.id);
                  return (
                    <label
                      key={o.id}
                      className={cn(
                        'flex cursor-pointer items-center gap-2 rounded-[var(--radius-sm)] border px-2.5 py-1.5 text-xs transition-colors',
                        marcada ? 'border-primary/50 bg-primary/5 text-foreground' : 'border-[hsl(var(--line-soft))] text-muted-foreground',
                      )}
                    >
                      <Checkbox checked={marcada} onCheckedChange={() => alternar(o.id)} />
                      {o.nome}
                    </label>
                  );
                })}
              </div>
            )}
          </div>

          {escolhidas.length === 0 ? (
            <p className="sem-impressao py-10 text-center text-sm text-muted-foreground">
              {opcoes.length === 0 ? 'Nenhum pacote ativo neste setor.' : 'Marque ao menos uma folha para imprimir.'}
            </p>
          ) : (
            <div className="overflow-x-auto">
              <article className="folha-planilha folha-setor space-y-6 rounded-[var(--radius)] border border-[hsl(var(--border))] bg-white p-6 text-neutral-900">
                {formularios.filter((f) => !desmarcadas.has(f.id)).map((f) => (
                  <PaginaSetor key={f.id} planilha={f} rodapeEmissao={rodapeEmissao(f.nome, emitidaEm)} />
                ))}
                {pacotes.filter((t) => !desmarcadas.has(t.id)).map((t) => (
                  <FolhaPacoteEmBranco key={t.id} pacote={t} emitidaEm={emitidaEm} />
                ))}
              </article>
            </div>
          )}
        </>
      ) : blocos.length === 0 ? (
        <p className="sem-impressao py-10 text-center text-sm text-muted-foreground">
          Nenhuma amostra na pesquisa. Defina a corrida em Resultados (faixa de amostras, análise) e abra a planilha de novo.
        </p>
      ) : (
        <Folhas blocos={blocos} ensaioDe={ensaioDe} versao={versao} setVersao={setVersao} emitidaEm={emitidaEm} base={base} />
      )}
    </>
  );
}

const rodapeEmissao = (nome: string, emitidaEm: Date) =>
  `Planilha do setor — ${nome} · impressa em ${fData(emitidaEm)} pelo ${NOME_SISTEMA}`;

/* ---------------- Folha em branco de um pacote ---------------- */

/**
 * O que a fórmula ativa calcula sai da conta, não da bancada (SB, CTC,
 * V%): a casa vem hachurada. A fórmula de grupo vale só para o grupo;
 * a geral vale para todos. A de leitura não conta: o elemento é lido.
 */
function calculadosDe(formulas: Formula[], grupoId: string | undefined): Set<string> {
  return new Set(
    formulas
      .filter((f) => f.ativa && !f.leitura && (!f.grupoId || f.grupoId === grupoId))
      .map((f) => f.parametroId),
  );
}

/** O que escrever sob o código: a leitura que a bancada anota, ou a unidade. */
function legendaDaColuna(formulas: Formula[], p: Parametro): string | undefined {
  return formulaDeLeitura(formulas, p.id, p.grupoId)?.leitura?.rotulo ?? (p.unidade || undefined);
}

function FolhaPacoteEmBranco({ pacote, emitidaEm }: { pacote: TipoAnalise; emitidaEm: Date }) {
  const { estado, unidade } = useBancada();
  const grupo = estado.grupos.find((g) => g.id === pacote.grupoId);
  const colunas = pacote.parametroIds
    .map((id) => estado.parametros.find((p) => p.id === id))
    .filter((p): p is Parametro => Boolean(p));
  const calculados = calculadosDe(estado.formulas, pacote.grupoId);
  const n = colunas.length;

  return (
    <section className="pagina-planilha">
      <header className="flex items-start justify-between gap-6 border-b border-neutral-300 pb-3">
        <div>
          <p className="font-marca text-xl leading-tight">{unidade.nome}</p>
          <p className="mt-0.5 text-[11px] text-neutral-600">
            {grupo?.nome} · {pacote.codigo} — {pacote.nome}
          </p>
        </div>
        <p className="text-right text-[10px] font-semibold uppercase tracking-[0.14em] text-neutral-500">
          Planilha do setor · em branco
        </p>
      </header>
      <div className="grid grid-cols-3 gap-x-8 gap-y-1.5 border-b border-neutral-200 py-2.5 text-[11px]">
        <Par rotulo="Pedido" />
        <Par rotulo="Analista" />
        <Par rotulo="Data" />
      </div>
      <table className="mt-3 w-full table-fixed border-collapse text-[11px]">
        <colgroup>
          <col className="w-[5.6rem]" />
          <col className="w-[8rem]" />
          {colunas.map((p) => <col key={p.id} />)}
        </colgroup>
        <thead>
          <tr className="bg-neutral-100 text-[10px] text-neutral-600">
            <th className="border border-neutral-400 px-1.5 py-1 text-left font-semibold">Nº da amostra</th>
            <th className="border border-neutral-400 px-1.5 py-1 text-left font-semibold">Identificação</th>
            {colunas.map((p) => (
              <th key={p.id} title={p.nome} className="border border-neutral-400 px-0.5 py-1 text-center align-top font-semibold leading-tight [overflow-wrap:anywhere]">
                <span className={cn('block text-neutral-900', n > 20 && 'text-[8.5px]')}>{p.codigo}</span>
                {legendaDaColuna(estado.formulas, p) && (
                  <span className="block text-[9px] font-normal">{legendaDaColuna(estado.formulas, p)}</span>
                )}
                {calculados.has(p.id) && <span className="block text-[9px] font-normal italic">calc.</span>}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {Array.from({ length: LINHAS_EM_BRANCO }, (_, i) => (
            <tr key={i} className="h-7">
              <td className="border border-neutral-400" />
              <td className="border border-neutral-400" />
              {colunas.map((p) => (
                <td key={p.id} className={cn('border border-neutral-400', calculados.has(p.id) && 'celula-calculada')} />
              ))}
            </tr>
          ))}
        </tbody>
      </table>
      <p className="mt-3 flex flex-wrap items-center gap-x-4 gap-y-1 text-[10px] text-neutral-500">
        {colunas.some((p) => calculados.has(p.id)) && (
          <span className="inline-flex items-center gap-1.5">
            <span className="celula-calculada inline-block h-3 w-5 border border-neutral-400" />
            calculado pelo sistema — não preencher
          </span>
        )}
        <span>Marque na linha as análises de cada amostra · {rodapeEmissao(pacote.codigo, emitidaEm)}</span>
      </p>
    </section>
  );
}

/* ---------------- Planilha da corrida ---------------- */

function Folhas({
  blocos, ensaioDe, versao, setVersao, emitidaEm, base,
}: {
  blocos: BlocoPlanilha[];
  ensaioDe: (amostraId: string, parametroId: string) => Ensaio | undefined;
  versao: Versao;
  setVersao: (v: Versao) => void;
  emitidaEm: Date;
  base: string;
}) {
  const { estado, unidade, usuario } = useBancada();

  // PT-aaaammdd-hhmm, no fuso do laboratório: dá para achar a folha
  // arquivada pela data, e duas corridas no mesmo dia não se confundem.
  const numeroDa = (i: number) => (blocos.length > 1 ? `${base}-${i + 1}` : base);
  const conferencia = versao === 'conferencia';

  return (
    <>
      <div className="sem-impressao">
        <Segmentos
          valor={versao}
          aoMudar={setVersao}
          opcoes={[
            { valor: 'branco', rotulo: 'Em branco' },
            { valor: 'conferencia', rotulo: 'Com resultados lançados' },
          ]}
        />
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
            const calculados = calculadosDe(estado.formulas, bloco.amostras[0]?.grupoId);
            const lidas = new Set(bloco.colunas
              .filter((p) => formulaDeLeitura(estado.formulas, p.id, bloco.amostras[0]?.grupoId))
              .map((p) => p.id));
            const semLeitura = conferencia && bloco.amostras.some((a) => [...lidas].some((id) => {
              const e = ensaioDe(a.id, id);
              return e !== undefined && e.leitura === undefined && e.valor !== undefined;
            }));
            // O padrão da corrida abre a folha quando ela tem algum elemento dele.
            const padraoGrupo = padraoDoGrupo(bloco.amostras[0]?.grupoId);
            const padrao = padraoGrupo && bloco.colunas.some((p) => faixaDoPadrao(padraoGrupo, p.codigo)) ? padraoGrupo : undefined;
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
                      {bloco.colunas.map((p) => {
                        const legenda = legendaDaColuna(estado.formulas, p);
                        return (
                          <th
                            key={p.id}
                            title={p.nome}
                            className="border border-neutral-400 px-0.5 py-1 text-center align-top font-semibold leading-tight [overflow-wrap:anywhere]"
                          >
                            <span className={cn('block text-neutral-900', n > 20 && 'text-[8.5px]')}>{p.codigo}</span>
                            {legenda && <span className="block text-[9px] font-normal">{legenda}</span>}
                            {calculados.has(p.id) && <span className="block text-[9px] font-normal italic">calc.</span>}
                          </th>
                        );
                      })}
                      {comObs && (
                        <th className="border border-neutral-400 px-1.5 py-1 text-left font-semibold">Obs.</th>
                      )}
                    </tr>
                  </thead>
                  <tbody>
                    {padrao && (
                      <>
                        <tr className="linha-faixa bg-neutral-50 text-[10px]">
                          <td colSpan={3} className="border border-neutral-400 px-1.5 py-1 font-semibold">
                            Faixa do padrão {padrao.nome}
                          </td>
                          {bloco.colunas.map((p) => {
                            const faixa = faixaDoPadrao(padrao, p.codigo);
                            return (
                              <td key={p.id} className="num border border-neutral-400 px-0.5 py-1 text-center font-semibold leading-tight">
                                {faixa ? textoDaFaixa(faixa) : ''}
                              </td>
                            );
                          })}
                          {comObs && <td className="border border-neutral-400" />}
                        </tr>
                        <tr className="linha-padrao h-8">
                          <td className="border border-neutral-400" />
                          <td className="border border-neutral-400 px-1.5 font-semibold">{padrao.nome}</td>
                          <td className="border border-neutral-400 px-1.5 text-neutral-600">padrão da corrida</td>
                          {bloco.colunas.map((p) => (
                            <td key={p.id} className={cn('border border-neutral-400', calculados.has(p.id) && 'celula-calculada')} />
                          ))}
                          {comObs && <td className="border border-neutral-400" />}
                        </tr>
                      </>
                    )}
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
                          // Na coluna de leitura confere-se o que foi lido (T, volume);
                          // o resultado lançado direto, sem leitura, sai em itálico.
                          const direto = conferencia && lidas.has(p.id) && ensaio.leitura === undefined && ensaio.valor !== undefined;
                          const valor = !conferencia ? ''
                            : lidas.has(p.id) && ensaio.leitura !== undefined
                              ? String(Number(ensaio.leitura.toFixed(3))).replace('.', ',')
                              : ensaio.valor !== undefined ? numero(ensaio.valor, p.casasDecimais) : '';
                          return (
                            <td
                              key={p.id}
                              className={cn(
                                'num border border-neutral-400 px-0.5 text-center',
                                // O sistema calcula: a casa vem hachurada, ninguém preenche.
                                calculados.has(p.id) && 'celula-calculada text-neutral-500',
                                direto && 'italic text-neutral-500',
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
                  {semLeitura && <span className="italic">em itálico: resultado lançado sem a leitura</span>}
                  {padrao && <span>Confira o {padrao.nome} com a faixa antes de passar às amostras</span>}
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

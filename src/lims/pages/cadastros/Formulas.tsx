/* ============================================================
   BANCADA — fórmulas dos calculados

   A tela existe porque a conta muda de laboratório para laboratório.
   O editor confere a expressão enquanto se digita e mostra o
   resultado sobre uma amostra de teste, para quem está mexendo ver
   o efeito antes de salvar — e não no laudo do cliente.

   Dois tipos de conta:
   · sobre outros resultados da amostra — SB = CA + MG + K / 391;
   · pela leitura da bancada — o P sai da transmitância (T) lida no
     espectro, o Al do volume gasto na bureta. Na grade de Resultados
     a coluna passa a receber a leitura, e o resultado sai da conta.
   A tabela de consulta (o H+Al pelo pH SMP) é colada do Excel.
   ============================================================ */

import { useMemo, useState } from 'react';
import { Calculator, CircleCheck, ClipboardPaste, TriangleAlert } from 'lucide-react';

import { cn } from '@/lib/utils';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';

import { useAcoes, useBancada } from '../../data/store';
import {
  FUNCAO_TABELA, FUNCOES, calcular, calcularPelaLeitura, lerTabelaColada, validarFormula,
} from '../../lib/formula';
import { PainelRegistro, novoId } from '../../components/editor';
import { Pilula, Segmentos } from '../../components/primitivos';
import { numero } from '../../lib/format';
import type { Formula, GrupoAnaliseId } from '../../types';

const QUALQUER = 'qualquer';

/** A variável da leitura é uma palavra só: T, VG, ABS. */
const NOME_LEITURA = /^[A-Za-z_][A-Za-z0-9_]*$/;

const LEITURA_PADRAO = { variavel: 'T', rotulo: 'T (%)' };

export function Formulas() {
  const { estado } = useBancada();
  const { salvarCadastro } = useAcoes();

  const parametroPorId = useMemo(
    () => new Map(estado.parametros.map((p) => [p.id, p])),
    [estado.parametros],
  );

  /* Primeiro os sem preço, que só existem como conta (SB, CTC, V%);
     depois os medidos, que entram pela leitura (o P pelo T) ou pela
     tabela (o H+Al pelo pH SMP). */
  const alvos = useMemo(() => {
    const ativos = estado.parametros.filter((p) => p.ativo);
    const grupo = (id: string) => estado.grupos.find((g) => g.id === id)?.abreviacao ?? '';
    return [
      ...ativos.filter((p) => p.preco === 0)
        .map((p) => ({ valor: p.id, rotulo: `${p.codigo} — ${p.nome}`, detalhe: `${grupo(p.grupoId)} · calculado` })),
      ...ativos.filter((p) => p.preco !== 0)
        .map((p) => ({ valor: p.id, rotulo: `${p.codigo} — ${p.nome}`, detalhe: `${grupo(p.grupoId)} · medido na bancada` })),
    ];
  }, [estado.parametros, estado.grupos]);

  return (
    <PainelRegistro
      titulo="Fórmulas dos calculados"
      descricao="SB, CTC, V%, m%, H+Al pelo SMP, o P pela transmitância: a equação muda de laboratório para laboratório, então ela é cadastro."
      itens={estado.formulas}
      larguraDialogo="sm:max-w-2xl"
      colunas={[
        {
          chave: 'alvo', titulo: 'Resultado',
          valor: (f: Formula) => parametroPorId.get(f.parametroId)?.codigo ?? '',
          render: (f) => (
            <span className="num text-xs font-medium">
              {parametroPorId.get(f.parametroId)?.codigo ?? '—'}
            </span>
          ),
        },
        {
          chave: 'expressao', titulo: 'Equação', valor: (f) => f.expressao,
          render: (f) => (
            <span className="flex flex-wrap items-center gap-1.5">
              <span className="num text-xs text-foreground">{f.expressao}</span>
              {f.leitura && (
                <Pilula tom="primario" className="px-1.5 py-0 text-[0.6rem]">lê {f.leitura.rotulo}</Pilula>
              )}
              {f.tabela && (
                <Pilula tom="neutro" className="px-1.5 py-0 text-[0.6rem]">tabela · {f.tabela.length} pares</Pilula>
              )}
            </span>
          ),
        },
        {
          chave: 'grupo', titulo: 'Análise', secundaria: true,
          render: (f) => (
            <span className="text-xs text-muted-foreground">
              {f.grupoId && (f.grupoId as string) !== QUALQUER
                ? estado.grupos.find((g) => g.id === f.grupoId)?.nome
                : 'qualquer'}
            </span>
          ),
        },
        {
          chave: 'fonte', titulo: 'Referência', secundaria: true,
          render: (f) => <span className="truncate text-xs text-muted-foreground">{f.fonte ?? '—'}</span>,
        },
        {
          chave: 'ativa', titulo: '', alinhamento: 'direita',
          render: (f) => !f.ativa && (
            <Pilula tom="neutro" className="px-1.5 py-0 text-[0.62rem]">inativa</Pilula>
          ),
        },
      ]}
      campos={[
        {
          tipo: 'selecao', chave: 'parametroId', rotulo: 'Resultado', largura: 2,
          opcoes: alvos,
        },
        {
          tipo: 'selecao', chave: 'grupoId', rotulo: 'Vale para a análise',
          opcoes: [
            { valor: QUALQUER, rotulo: 'Qualquer análise' },
            ...estado.grupos.map((g) => ({ valor: g.id, rotulo: g.nome })),
          ],
        },
        { tipo: 'texto', chave: 'fonte', rotulo: 'Referência da equação' },
        { tipo: 'area', chave: 'observacao', rotulo: 'Observação' },
        { tipo: 'booleano', chave: 'ativa', rotulo: 'Ativa' },
      ]}
      extraFormulario={(rascunho, aoMudar) => (
        <EditorExpressao formula={rascunho} aoMudar={aoMudar} />
      )}
      validar={(f) => {
        if (!f.parametroId) return 'Escolha o resultado que esta fórmula calcula.';
        if (!f.expressao.trim()) return 'Escreva a equação.';
        const alvo = parametroPorId.get(f.parametroId);

        /* Um resultado, uma conta por análise: com duas, qual vale? (O
           banco também recusa.) */
        const grupoId = (f.grupoId as string) === QUALQUER ? undefined : f.grupoId;
        const outra = estado.formulas.find(
          (o) => o.id !== f.id && o.parametroId === f.parametroId && (o.grupoId ?? undefined) === grupoId,
        );
        if (outra) {
          return `${alvo?.codigo ?? 'Este resultado'} já tem fórmula para esta análise (${outra.expressao}). Edite a que existe.`;
        }

        if (f.leitura) {
          const variavel = f.leitura.variavel.trim();
          if (!NOME_LEITURA.test(variavel) || variavel.toLowerCase() in FUNCOES || variavel.toLowerCase() === FUNCAO_TABELA) {
            return 'A variável da leitura é uma palavra só, sem espaço nem sinal, e não pode ser nome de função: T, VG, ABS.';
          }
          if (!f.leitura.rotulo.trim()) return 'Diga como a leitura aparece na grade: T (%), Vol. gasto (mL).';
          const r = validarFormula(f.expressao, [variavel], f.tabela);
          if (!r.ok) {
            return r.desconhecidas.length > 0
              ? `A fórmula de leitura só conhece ${variavel}; ${r.desconhecidas.join(', ')} não entra nesta conta.`
              : r.erro;
          }
          if (!r.variaveis.includes(variavel.toUpperCase())) return `A equação precisa usar a leitura (${variavel}).`;
          return undefined;
        }

        const grupo = grupoId ?? alvo?.grupoId;
        const codigos = estado.parametros
          .filter((p) => !grupo || p.grupoId === grupo)
          .map((p) => p.codigo);
        const r = validarFormula(f.expressao, codigos, f.tabela);
        if (!r.ok) return r.erro;
        /* Fórmula que se usa calcula para sempre: a conta pediria o
           próprio resultado que ainda não existe. */
        if (alvo && r.variaveis.includes(alvo.codigo.toUpperCase())) {
          return `A fórmula de ${alvo.codigo} não pode usar ${alvo.codigo}.`;
        }
        return undefined;
      }}
      criar={() => ({
        id: novoId('frm'),
        parametroId: alvos[0]?.valor ?? '',
        expressao: '',
        grupoId: QUALQUER as Formula['grupoId'],
        ativa: true,
      })}
      aoSalvar={(f) => salvarCadastro('formulas', {
        ...f,
        grupoId: (f.grupoId as string) === QUALQUER ? undefined : f.grupoId,
        leitura: f.leitura
          ? { variavel: f.leitura.variavel.trim().toUpperCase(), rotulo: f.leitura.rotulo.trim() }
          : undefined,
      }, parametroPorId.get(f.parametroId)?.codigo ?? f.expressao)}
      ativoDe={(f) => f.ativa}
      alternarAtivo={(f) => ({ ...f, ativa: !f.ativa })}
      rotuloDe={(f) => parametroPorId.get(f.parametroId)?.codigo ?? 'fórmula'}
      camposBusca={(f) => [f.expressao, f.fonte, parametroPorId.get(f.parametroId)?.codigo, f.leitura?.rotulo]}
    />
  );
}

/* ---------------- Editor com conferência ao vivo ---------------- */

function EditorExpressao({
  formula, aoMudar,
}: { formula: Formula; aoMudar: (f: Formula) => void }) {
  const { estado } = useBancada();

  const alvo = estado.parametros.find((p) => p.id === formula.parametroId);
  const grupo = ((formula.grupoId as string) !== QUALQUER && formula.grupoId
    ? formula.grupoId
    : alvo?.grupoId) as GrupoAnaliseId | undefined;
  const leitura = formula.leitura;

  /* As variáveis que a fórmula pode usar são os elementos da mesma
     análise — não faz sentido somar argila com proteína bruta. Na
     fórmula de leitura, só a leitura. */
  const disponiveis = useMemo(
    () => estado.parametros.filter((p) => p.ativo && (!grupo || p.grupoId === grupo)),
    [estado.parametros, grupo],
  );
  const codigos = useMemo(
    () => (leitura ? [leitura.variavel.trim() || '?'] : disponiveis.map((p) => p.codigo)),
    [leitura, disponiveis],
  );

  const conferencia = useMemo(
    () => validarFormula(formula.expressao, codigos, formula.tabela),
    [formula.expressao, codigos, formula.tabela],
  );

  /* Valores de ensaio para a simulação: o usuário mexe neles e vê a
     conta rodar, em vez de descobrir o erro num laudo. */
  const [teste, setTeste] = useState<Record<string, string>>({});

  const simulacao = useMemo(() => {
    if (!conferencia.ok) return undefined;
    const vars: Record<string, number | undefined> = {};
    for (const v of conferencia.variaveis) {
      const bruto = (teste[v] ?? '').replace(',', '.');
      vars[v] = bruto.trim() === '' ? undefined : Number(bruto);
    }
    try {
      if (leitura) {
        const lido = vars[leitura.variavel.trim().toUpperCase()];
        if (lido === undefined) return { valor: Number.NaN, faltando: [leitura.rotulo] };
        return { ...calcularPelaLeitura(formula, lido), faltando: [] as string[] };
      }
      return calcular(formula.expressao, vars, formula.tabela);
    } catch {
      return undefined;
    }
  }, [conferencia, formula, leitura, teste]);

  const usaTabela = /\btabela\s*\(/i.test(formula.expressao) || (formula.tabela?.length ?? 0) > 0;

  return (
    // O editor desenha os campos em duas colunas; a equação ocupa a linha toda.
    <div className="space-y-4 sm:col-span-2">
      {/* --- Tipo de conta --- */}
      <div>
        <p className="label-micro mb-2">A conta parte de</p>
        <Segmentos
          valor={leitura ? 'leitura' : 'resultados'}
          aoMudar={(v) => aoMudar({ ...formula, leitura: v === 'leitura' ? { ...LEITURA_PADRAO } : undefined })}
          opcoes={[
            { valor: 'resultados', rotulo: 'Outros resultados da amostra' },
            { valor: 'leitura', rotulo: 'Leitura da bancada' },
          ]}
        />
        {leitura && (
          <div className="mt-3 grid gap-3 sm:grid-cols-2">
            <div>
              <Label className="label-micro mb-1.5 block" htmlFor="frm-leitura-var">Variável da leitura</Label>
              <Input
                id="frm-leitura-var"
                value={leitura.variavel}
                onChange={(e) => aoMudar({ ...formula, leitura: { ...leitura, variavel: e.target.value } })}
                placeholder="T" className="num h-9"
              />
            </div>
            <div>
              <Label className="label-micro mb-1.5 block" htmlFor="frm-leitura-rotulo">Como aparece na grade</Label>
              <Input
                id="frm-leitura-rotulo"
                value={leitura.rotulo}
                onChange={(e) => aoMudar({ ...formula, leitura: { ...leitura, rotulo: e.target.value } })}
                placeholder="T (%)" className="h-9"
              />
            </div>
            <p className="text-[0.68rem] leading-relaxed text-muted-foreground sm:col-span-2">
              Em Resultados, a coluna de {alvo?.codigo ?? 'este elemento'} passa a receber a leitura, e o resultado
              {alvo?.unidade ? ` em ${alvo.unidade}` : ''} sai desta conta. A leitura fica gravada no ensaio, junto com o resultado.
            </p>
          </div>
        )}
      </div>

      <div>
        <Label className="label-micro mb-2 block" htmlFor="frm-expr">Equação</Label>
        <Input
          id="frm-expr"
          value={formula.expressao}
          onChange={(e) => aoMudar({ ...formula, expressao: e.target.value })}
          placeholder={leitura ? `(2 - log(${leitura.variavel || 'T'})) / 0,0048` : 'CA + MG + K / 391 + NA'}
          className={cn(
            'num h-10',
            formula.expressao.trim() && !conferencia.ok && 'border-[hsl(var(--danger))]',
          )}
        />

        {formula.expressao.trim() !== '' && (
          <p className={cn(
            'mt-2 flex items-start gap-1.5 text-[0.7rem] leading-relaxed',
            conferencia.ok ? 'text-[hsl(var(--success))]' : 'text-[hsl(var(--danger))]',
          )}>
            {conferencia.ok
              ? <CircleCheck className="mt-0.5 h-3.5 w-3.5 shrink-0" />
              : <TriangleAlert className="mt-0.5 h-3.5 w-3.5 shrink-0" />}
            <span>
              {conferencia.ok
                ? `Equação válida sobre ${conferencia.variaveis.join(', ') || 'constantes'}.`
                : leitura && conferencia.desconhecidas.length > 0
                  ? `A fórmula de leitura só usa a leitura (${leitura.variavel.trim() || '?'}); ${conferencia.desconhecidas.join(', ')} não entra nesta conta.`
                  : conferencia.erro}
            </span>
          </p>
        )}
      </div>

      {usaTabela && (
        <EditorTabela tabela={formula.tabela} aoMudar={(tabela) => aoMudar({ ...formula, tabela })} />
      )}

      {/* --- Simulação --- */}
      {conferencia.ok && conferencia.variaveis.length > 0 && (
        <div className="panel-sunken p-3.5">
          <p className="label-micro mb-2.5 flex items-center gap-1.5">
            <Calculator className="h-3 w-3" /> Testar com valores
          </p>
          <div className="grid gap-2 sm:grid-cols-3">
            {conferencia.variaveis.map((v) => (
              <div key={v}>
                <Label className="label-micro mb-1 block" htmlFor={`t-${v}`}>
                  {leitura && v === leitura.variavel.trim().toUpperCase() ? leitura.rotulo : v}
                </Label>
                <Input
                  id={`t-${v}`} value={teste[v] ?? ''}
                  onChange={(e) => setTeste((t) => ({ ...t, [v]: e.target.value }))}
                  className="num h-8 text-xs" placeholder="—"
                />
              </div>
            ))}
          </div>

          {simulacao && (
            <p className="mt-3 border-t border-[hsl(var(--line-soft))] pt-2.5 text-xs">
              {simulacao.faltando.length > 0 ? (
                <span className="text-muted-foreground">
                  Preencha {simulacao.faltando.join(', ')} para ver o resultado.
                </span>
              ) : (
                <span className="text-muted-foreground">
                  Resultado{alvo ? ` (${alvo.codigo})` : ''}:{' '}
                  <span className="num text-base font-semibold text-foreground">
                    {Number.isFinite(simulacao.valor) ? numero(simulacao.valor, 4) : '—'}
                  </span>
                  {alvo?.unidade && <span className="num ml-1">{alvo.unidade}</span>}
                  {!Number.isFinite(simulacao.valor) && usaTabela && (
                    <span className="ml-2">fora da faixa da tabela</span>
                  )}
                </span>
              )}
            </p>
          )}
        </div>
      )}

      {/* --- Ajuda --- */}
      <div className="text-[0.68rem] leading-relaxed text-muted-foreground">
        <p className="mb-1.5">
          {leitura
            ? <>Use a leitura ({leitura.variavel || 'T'}) como variável, com espaço em volta dos sinais: <span className="num text-foreground">(2 - log(T)) / 0,0048</span>. Decimal com vírgula.</>
            : <>Use os códigos dos elementos desta análise como variáveis, com espaço em volta dos sinais: <span className="num text-foreground">CA + MG</span>. Decimal com vírgula.</>}
        </p>
        <div className="flex flex-wrap gap-1">
          {Object.keys(FUNCOES).map((f) => (
            <Pilula key={f} className="px-1.5 py-0 text-[0.6rem]">{f}()</Pilula>
          ))}
          <span title="Procura o valor na tabela colada abaixo da equação; entre dois valores, interpola.">
            <Pilula className="px-1.5 py-0 text-[0.6rem]">{FUNCAO_TABELA}()</Pilula>
          </span>
        </div>
        {!leitura && disponiveis.length > 0 && (
          <p className="mt-2">
            Disponíveis:{' '}
            <span className="num text-foreground">
              {disponiveis.slice(0, 18).map((p) => p.codigo).join(', ')}
              {disponiveis.length > 18 && '…'}
            </span>
          </p>
        )}
      </div>
    </div>
  );
}

/* ---------------- Tabela de consulta ---------------- */

/**
 * A tabela do laboratório (o H+Al pelo pH SMP) vem do Excel: duas
 * colunas selecionadas, Ctrl+C, colar aqui. A ordem é a da planilha;
 * para o mesmo valor repetido vale o primeiro, como no PROCV.
 */
function EditorTabela({
  tabela, aoMudar,
}: {
  tabela: Array<[number, number]> | undefined;
  aoMudar: (t: Array<[number, number]> | undefined) => void;
}) {
  const [colando, setColando] = useState(false);
  const [texto, setTexto] = useState('');
  const lida = useMemo(() => lerTabelaColada(texto), [texto]);

  const xs = (tabela ?? []).map(([x]) => x);
  const faixa = xs.length > 0 ? `${numero(Math.min(...xs), 2)} a ${numero(Math.max(...xs), 2)}` : '';

  return (
    <div className="rounded-[var(--radius)] border border-[hsl(var(--line-soft))] p-3.5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-xs">
          <span className="label-micro mr-2">Tabela de consulta</span>
          {tabela && tabela.length > 0
            ? <span className="num text-foreground">{tabela.length} pares · de {faixa}</span>
            : <span className="text-[hsl(var(--danger))]">nenhuma — a equação usa {FUNCAO_TABELA}()</span>}
        </p>
        <div className="flex gap-1.5">
          <Button type="button" variant="outline" size="sm" className="h-7 gap-1.5 text-xs" onClick={() => setColando((c) => !c)}>
            <ClipboardPaste className="h-3.5 w-3.5" /> {tabela?.length ? 'Trocar' : 'Colar do Excel'}
          </Button>
          {tabela && tabela.length > 0 && (
            <Button type="button" variant="ghost" size="sm" className="h-7 text-xs" onClick={() => aoMudar(undefined)}>
              remover
            </Button>
          )}
        </div>
      </div>

      {tabela && tabela.length > 0 && !colando && (
        <p className="num mt-2 truncate text-[0.68rem] text-muted-foreground">
          {tabela.slice(0, 4).map(([x, y]) => `${numero(x, 2)} → ${numero(y, 2)}`).join(' · ')}
          {tabela.length > 4 && ' · …'}
        </p>
      )}

      {colando && (
        <div className="mt-3 space-y-2">
          <Textarea
            value={texto}
            onChange={(e) => setTexto(e.target.value)}
            rows={5}
            placeholder={'pH SMP\tH+Al\n7,72\t5\n7,21\t6\n…'}
            className="num text-xs"
            aria-label="Tabela colada do Excel"
          />
          <div className="flex flex-wrap items-center justify-between gap-2 text-[0.68rem] text-muted-foreground">
            <span>
              Duas colunas, uma linha por par.
              {texto.trim() && ` ${lida.pares.length} pares lidos${lida.ignoradas > 0 ? `, ${lida.ignoradas} linha(s) ignorada(s)` : ''}.`}
            </span>
            <Button
              type="button" size="sm" className="h-7 text-xs" disabled={lida.pares.length < 2}
              onClick={() => { aoMudar(lida.pares); setColando(false); setTexto(''); }}
            >
              Usar {lida.pares.length} pares
            </Button>
          </div>
        </div>
      )}
    </div>
  );
}

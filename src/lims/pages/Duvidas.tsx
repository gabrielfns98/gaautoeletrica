/* ============================================================
   SAFRA LIMS — Tire suas dúvidas

   Página pública, fora do sistema: vai no link que a DSM manda ao
   laboratório depois da apresentação, então abre sem login, sem
   menu e sem carregar a demonstração. Funciona no celular, porque é
   no celular que o link do WhatsApp é aberto.
   ============================================================ */

import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowUpRight, MessageCircleQuestion, Search, X } from 'lucide-react';

import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Accordion, AccordionContent, AccordionItem, AccordionTrigger } from '@/components/ui/accordion';

import { MarcaSistema } from '../components/MarcaSistema';
import { casaBusca } from '../lib/format';
import { EMPRESA, NOME_SISTEMA } from '../marca';
import { rota } from '../base';
import { PERGUNTAS } from './duvidas/perguntas';
import type { Pergunta } from './duvidas/perguntas';

interface Encontrada extends Pergunta {
  chave: string;
  secao: string;
}

const TODAS: Encontrada[] = PERGUNTAS.flatMap((s) => s.perguntas.map((p) => ({
  ...p, chave: `${s.id}-${p.id}`, secao: s.titulo,
})));

function Item({ p, comSecao = false }: { p: Encontrada; comSecao?: boolean }) {
  return (
    <AccordionItem value={p.chave} className="border-[hsl(var(--line-soft))] last:border-b-0">
      <AccordionTrigger className="gap-4 py-3.5 text-left text-[0.95rem] font-semibold leading-snug text-foreground hover:no-underline hover:text-[hsl(var(--primary))]">
        <span>
          {comSecao && (
            <span className="mb-0.5 block text-[0.7rem] font-semibold uppercase tracking-[0.08em] text-[hsl(var(--primary))]">
              {p.secao}
            </span>
          )}
          {p.pergunta}
        </span>
      </AccordionTrigger>
      <AccordionContent className="pr-8 text-[0.93rem] leading-relaxed text-muted-foreground">
        {p.resposta}
      </AccordionContent>
    </AccordionItem>
  );
}

export default function Duvidas() {
  const [busca, setBusca] = useState('');

  useEffect(() => {
    const anterior = document.title;
    document.title = `Tire suas dúvidas · ${NOME_SISTEMA}`;
    return () => { document.title = anterior; };
  }, []);

  const termo = busca.trim();
  const encontradas = useMemo(
    () => (termo ? TODAS.filter((p) => casaBusca([p.pergunta, p.resposta, p.secao], termo)) : []),
    [termo],
  );

  const irPara = (id: string) => {
    document.getElementById(`secao-${id}`)?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  };

  return (
    <div className="bancada min-h-screen bg-background text-foreground" data-theme="light">
      <header className="border-b border-[hsl(var(--border))] bg-[hsl(var(--card))]">
        <div className="mx-auto flex max-w-3xl items-center justify-between gap-4 px-5 py-4">
          <MarcaSistema />
          <Button asChild variant="outline" size="sm" className="gap-1.5">
            <Link to={rota()}>
              <span className="hidden sm:inline">Abrir a demonstração</span>
              <span className="sm:hidden">Demonstração</span>
              <ArrowUpRight className="h-4 w-4" />
            </Link>
          </Button>
        </div>
      </header>

      <main className="mx-auto max-w-3xl px-5 pb-16 pt-10">
        <p className="mb-1.5 text-[0.8rem] font-semibold text-[hsl(var(--primary))]">Perguntas frequentes</p>
        <h1 className="font-display text-[2rem] leading-tight sm:text-[2.4rem]">Tire suas dúvidas</h1>
        <p className="mt-2 max-w-2xl text-[0.95rem] leading-relaxed text-muted-foreground">
          As perguntas que os laboratórios mais fazem sobre o {NOME_SISTEMA}, com as respostas conferidas no próprio sistema.
        </p>

        <div className="relative mt-6">
          <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            value={busca}
            onChange={(e) => setBusca(e.target.value)}
            placeholder="Buscar: etiqueta, fórmula, laudo…"
            aria-label="Buscar uma pergunta"
            className="h-12 bg-[hsl(var(--card))] pl-10 pr-10 text-[0.95rem]"
          />
          {busca && (
            <button
              type="button"
              onClick={() => setBusca('')}
              aria-label="Limpar a busca"
              className="absolute right-2 top-1/2 flex h-8 w-8 -translate-y-1/2 items-center justify-center rounded-md text-muted-foreground hover:bg-accent hover:text-foreground"
            >
              <X className="h-4 w-4" />
            </button>
          )}
        </div>

        {termo ? (
          <section className="mt-6" aria-live="polite">
            <p className="mb-3 text-sm text-muted-foreground">
              {encontradas.length === 0
                ? `Nenhuma pergunta com “${termo}”.`
                : `${encontradas.length} ${encontradas.length === 1 ? 'pergunta encontrada' : 'perguntas encontradas'}`}
            </p>
            {encontradas.length > 0 && (
              <div className="rounded-[var(--radius)] border border-[hsl(var(--border))] bg-[hsl(var(--card))] px-5 shadow-[var(--shadow-sm)]">
                {/* Na busca, as respostas já vêm abertas: quem procurou quer ler. */}
                <Accordion key={termo} type="multiple" defaultValue={encontradas.map((p) => p.chave)}>
                  {encontradas.map((p) => <Item key={p.chave} p={p} comSecao />)}
                </Accordion>
              </div>
            )}
          </section>
        ) : (
          <>
            <nav aria-label="Assuntos" className="mt-5 flex flex-wrap gap-2">
              {PERGUNTAS.map((s) => (
                <button
                  key={s.id}
                  type="button"
                  onClick={() => irPara(s.id)}
                  className="rounded-full border border-[hsl(var(--border))] bg-[hsl(var(--card))] px-3.5 py-1.5 text-[0.8rem] font-medium text-foreground transition-colors hover:border-[hsl(var(--primary)/0.5)] hover:text-[hsl(var(--primary))]"
                >
                  {s.titulo}
                </button>
              ))}
            </nav>

            {PERGUNTAS.map((s) => (
              <section key={s.id} id={`secao-${s.id}`} className="mt-8 scroll-mt-6">
                <h2 className="mb-2 font-display text-[1.15rem]">{s.titulo}</h2>
                <div className="rounded-[var(--radius)] border border-[hsl(var(--border))] bg-[hsl(var(--card))] px-5 shadow-[var(--shadow-sm)]">
                  <Accordion type="multiple">
                    {TODAS.filter((p) => p.chave.startsWith(`${s.id}-`)).map((p) => <Item key={p.chave} p={p} />)}
                  </Accordion>
                </div>
              </section>
            ))}
          </>
        )}

        <section className="mt-10 flex flex-col gap-4 rounded-[var(--radius)] bg-[hsl(var(--primary)/0.08)] p-6 sm:flex-row sm:items-center">
          <span className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-[hsl(var(--primary))] text-[hsl(var(--primary-foreground))]">
            <MessageCircleQuestion className="h-5 w-5" />
          </span>
          <div className="flex-1">
            <h2 className="font-display text-[1.05rem]">Não achou a sua pergunta?</h2>
            <p className="mt-1 text-[0.9rem] leading-relaxed text-muted-foreground">
              Fale com a equipe da {EMPRESA} que enviou este link: ela responde e, se for o caso, mostra no sistema.
            </p>
          </div>
          <Button asChild className="gap-1.5 self-start sm:self-center">
            <Link to={rota()}>
              Abrir a demonstração <ArrowUpRight className="h-4 w-4" />
            </Link>
          </Button>
        </section>

        <p className="mt-10 text-center text-xs text-muted-foreground">{NOME_SISTEMA} · {EMPRESA}</p>
      </main>
    </div>
  );
}

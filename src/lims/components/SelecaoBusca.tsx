/* ============================================================
   BANCADA — lista de escolha com busca
   ------------------------------------------------------------
   Substitui o Select quando a lista é longa (clientes, grupos,
   lotes, parâmetros): a pessoa digita na lupa e a lista encolhe.
   A busca ignora acento e maiúscula, e cada palavra digitada
   precisa aparecer em algum texto da opção — "vale rio" acha
   "Agropecuária Vale do Rio Grande", e o CNPJ também acha.
   ============================================================ */

import { useMemo, useState, type ReactNode } from 'react';
import { Check, ChevronDown } from 'lucide-react';

import { cn } from '@/lib/utils';
import { Command, CommandEmpty, CommandGroup, CommandInput, CommandItem, CommandList } from '@/components/ui/command';
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/popover';

import { casaBusca } from '../lib/format';

export interface OpcaoBusca {
  valor: string;
  rotulo: string;
  /** Código curto, antes do nome (C1040, SOL). */
  codigo?: string;
  /** Linha miúda abaixo do nome. */
  detalhe?: string;
  /** Outros textos que a busca também acha (CNPJ, município…). */
  palavras?: Array<string | undefined>;
  /** Aparece na busca, mas não pode ser escolhida (ex.: cliente inativo). */
  desabilitada?: boolean;
  /** Selo à direita do nome. */
  marca?: ReactNode;
}

/* Acima disso a lista pesa e ninguém rola até o fim: pede para refinar. */
const MAXIMO_VISIVEL = 120;

interface Props {
  valor: string;
  aoMudar: (valor: string) => void;
  opcoes: OpcaoBusca[];
  /** Texto do campo quando nada foi escolhido. */
  placeholder?: string;
  /** Texto dentro da lupa. */
  placeholderBusca?: string;
  /** O que mostrar quando a busca não acha nada. */
  vazio?: (busca: string) => ReactNode;
  /** Ação no pé da lista (ex.: cadastrar cliente), sempre visível. */
  rodape?: (busca: string, fechar: () => void) => ReactNode;
  className?: string;
  id?: string;
  'aria-label'?: string;
  disabled?: boolean;
}

export function SelecaoBusca({
  valor, aoMudar, opcoes, placeholder = 'Escolher…', placeholderBusca = 'Digite para buscar…',
  vazio, rodape, className, id, 'aria-label': rotuloAcessivel, disabled,
}: Props) {
  const [aberto, setAberto] = useState(false);
  const [busca, setBusca] = useState('');

  const escolhida = opcoes.find((o) => o.valor === valor);
  const achadas = useMemo(
    () => opcoes.filter((o) => casaBusca([o.rotulo, o.codigo, o.detalhe, ...(o.palavras ?? [])], busca)),
    [opcoes, busca],
  );
  const visiveis = achadas.slice(0, MAXIMO_VISIVEL);

  const abrirOuFechar = (a: boolean) => {
    setAberto(a);
    if (!a) setBusca('');
  };
  const fechar = () => abrirOuFechar(false);

  return (
    /* modal: dentro de um diálogo, sem isso a roda do mouse não rola a lista */
    <Popover open={aberto} onOpenChange={abrirOuFechar} modal>
      <PopoverTrigger asChild>
        <button
          type="button"
          id={id}
          role="combobox"
          aria-expanded={aberto}
          aria-haspopup="listbox"
          aria-label={rotuloAcessivel}
          disabled={disabled}
          className={cn(
            'flex h-10 w-full items-center justify-between gap-2 rounded-md border border-input bg-background px-3 py-2 text-left text-sm ring-offset-background focus:outline-none focus:ring-2 focus:ring-ring focus:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-50',
            className,
          )}
        >
          <span className="flex min-w-0 items-center gap-2">
            {escolhida ? (
              <>
                {escolhida.codigo && <span className="num shrink-0 text-[0.66rem] text-muted-foreground">{escolhida.codigo}</span>}
                <span className="truncate">{escolhida.rotulo}</span>
              </>
            ) : (
              <span className="truncate text-muted-foreground">{placeholder}</span>
            )}
          </span>
          <ChevronDown className="h-4 w-4 shrink-0 opacity-50" />
        </button>
      </PopoverTrigger>
      <PopoverContent align="start" className="w-[var(--radix-popover-trigger-width)] min-w-[17rem] p-0">
        <Command shouldFilter={false}>
          <CommandInput
            value={busca} onValueChange={setBusca} placeholder={placeholderBusca}
            className="focus-visible:!outline-none"
          />
          <CommandList className="max-h-72">
            <CommandEmpty className="px-3 py-4 text-xs text-muted-foreground">
              {vazio ? vazio(busca) : 'Nada encontrado com esse texto.'}
            </CommandEmpty>
            {visiveis.length > 0 && (
              <CommandGroup>
                {visiveis.map((o) => (
                  <CommandItem
                    key={o.valor}
                    value={o.valor}
                    disabled={o.desabilitada}
                    onSelect={() => { aoMudar(o.valor); fechar(); }}
                    className="gap-2"
                  >
                    <Check className={cn('h-3.5 w-3.5 shrink-0', o.valor === valor ? 'opacity-100' : 'opacity-0')} />
                    {o.codigo && <span className="num w-12 shrink-0 text-[0.66rem] text-muted-foreground">{o.codigo}</span>}
                    <span className="min-w-0 flex-1">
                      <span className="block truncate">{o.rotulo}</span>
                      {o.detalhe && <span className="block truncate text-[0.66rem] text-muted-foreground">{o.detalhe}</span>}
                    </span>
                    {o.marca}
                  </CommandItem>
                ))}
              </CommandGroup>
            )}
            {achadas.length > visiveis.length && (
              <p className="px-3 py-2 text-[0.66rem] text-muted-foreground">
                Mostrando {visiveis.length} de {achadas.length}. Digite mais para refinar.
              </p>
            )}
          </CommandList>
          {rodape && <div className="border-t border-border p-1">{rodape(busca, fechar)}</div>}
        </Command>
      </PopoverContent>
    </Popover>
  );
}

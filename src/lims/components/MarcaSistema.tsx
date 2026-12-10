/* A marca do sistema: o símbolo e "Safra LIMS". "Safra" vai na
   serifa da marca, "LIMS" pequeno em verde-água, como sufixo. */

import { Wheat } from 'lucide-react';

import { cn } from '@/lib/utils';

export function MarcaSistema({ tamanho = 'normal', className }: { tamanho?: 'normal' | 'grande'; className?: string }) {
  const grande = tamanho === 'grande';
  return (
    <div className={cn('flex items-center gap-3', className)}>
      <span
        className={cn(
          'flex shrink-0 items-center justify-center rounded-[10px] bg-[hsl(var(--primary))] text-[hsl(var(--primary-foreground))] shadow-[0_4px_12px_-4px_hsl(var(--primary)/0.6)]',
          grande ? 'h-11 w-11' : 'h-9 w-9',
        )}
      >
        <Wheat className={grande ? 'h-6 w-6' : 'h-5 w-5'} />
      </span>
      <div className="min-w-0">
        <p className="flex items-baseline gap-1.5 leading-none text-foreground">
          <span className={cn('font-marca', grande ? 'text-[1.9rem]' : 'text-[1.6rem]')}>Safra</span>
          <span className={cn('font-semibold tracking-[0.14em] text-[hsl(var(--primary))]', grande ? 'text-[0.8rem]' : 'text-[0.7rem]')}>
            LIMS
          </span>
        </p>
        <p className="mt-1 text-[0.68rem] font-medium leading-none text-muted-foreground">Gestão laboratorial</p>
      </div>
    </div>
  );
}

/* ============================================================
   Selo da conferência dos dados brutos (FOR-SOL-001)
   O mesmo aviso na grade de lançamento e na revisão: vermelho quando
   a rotina manda repetir, âmbar quando pede para conferir.
   ============================================================ */

import { RotateCcw, TriangleAlert } from 'lucide-react';

import { cn } from '@/lib/utils';

import { gravidadeMaior, nomeCurto, textoDosAlertas } from '../lib/conferencia';
import type { AlertaConferencia } from '../lib/conferencia';

export function SeloConferencia({
  alertas, className,
}: { alertas: AlertaConferencia[]; className?: string }) {
  const gravidade = gravidadeMaior(alertas);
  if (!gravidade) return null;
  const repetir = gravidade === 'repetir';
  const rotulo = repetir
    ? `repetir ${[...new Set(alertas.filter((a) => a.gravidade === 'repetir').flatMap((a) => a.codigos))].map(nomeCurto).join(', ')}`
    : `conferir${alertas.length > 1 ? ` · ${alertas.length}` : ''}`;
  const Icone = repetir ? RotateCcw : TriangleAlert;
  const texto = textoDosAlertas(alertas);
  return (
    <span
      role="note"
      title={texto}
      aria-label={texto}
      className={cn(
        'inline-flex max-w-full items-center gap-1 whitespace-nowrap rounded-full px-1.5 py-px text-[0.6rem] font-medium leading-tight',
        repetir
          ? 'bg-destructive/10 text-destructive'
          : 'bg-[hsl(var(--warning)/0.14)] text-[hsl(var(--warning))]',
        className,
      )}
    >
      <Icone className="h-2.5 w-2.5 shrink-0" aria-hidden />
      <span className="truncate">{rotulo}</span>
    </span>
  );
}

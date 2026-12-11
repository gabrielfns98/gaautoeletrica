-- ============================================================
-- BANCADA — etiquetas impressas
-- A recepção imprime as etiquetas depois de protocolar e precisa
-- ver, dia a dia, o que já saiu na impressora e o que falta.
-- Guarda a última impressão de cada amostra.
-- ============================================================

alter table public.lab_amostras
  add column if not exists etiqueta_impressa_em timestamptz;

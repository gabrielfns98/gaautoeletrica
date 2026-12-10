-- ============================================================
-- BANCADA — arquivo de amostras
-- Depois de analisada, a amostra vai para o arquivo com a etiqueta
-- e fica guardada pelo prazo do laboratório: é a contraprova se o
-- cliente contestar o laudo. O arquivo é acompanhado em ordem
-- cronológica, da entrada ao descarte.
-- ============================================================

alter table public.lab_amostras
  add column if not exists arquivada_em timestamptz,
  add column if not exists descartada_em timestamptz;

-- O arquivo é lido sempre por data de entrada, dentro da unidade.
create index if not exists lab_amostras_arquivo_idx
  on public.lab_amostras (unidade_id, arquivada_em)
  where arquivada_em is not null;

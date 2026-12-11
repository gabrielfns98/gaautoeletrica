-- ============================================================
-- BANCADA — fórmula de leitura e tabela de consulta
--
-- A planilha de solos do laboratório calcula o resultado a partir do
-- que a bancada lê — a transmitância do fósforo, o volume gasto na
-- titulação do alumínio — e tira o H+Al de uma tabela pelo pH SMP.
-- As duas coisas passam a ser cadastro da fórmula:
--
-- leitura: {"variavel": "T", "rotulo": "T (%)"} quando a conta parte
--          da leitura do próprio elemento, e não dos outros resultados;
-- tabela:  [[7.72, 5], [7.21, 6], ...] em pares, na ordem em que o
--          laboratório mantém a tabela, para `tabela(PH-SMP)`.
-- ============================================================

alter table public.lab_formulas
  add column if not exists leitura jsonb,
  add column if not exists tabela jsonb;

-- O ensaio guarda a leitura que originou o resultado: o resultado é
-- conta, a leitura é o que o analista viu, e a auditoria pede as duas.
alter table public.lab_ensaios
  add column if not exists leitura numeric;

/* ============================================================
   BANCADA — modelo de domínio
   Laboratório de análises agroindustriais (solo, foliar, água,
   fertilizantes, sementes...) com módulo central de pH.
   ============================================================ */

export type UUID = string;
export type ISODate = string;

/* ---------------- Organização / multiempresa ---------------- */

export interface Unidade {
  id: UUID;
  codigo: string;            // "13"
  sigla: string;             // "LEM/BA"
  nome: string;              // "LABORATÓRIO SOLOS & PLANTAS"
  cnpj: string;
  municipio: string;
  uf: string;
  responsavelTecnico: string;
  crq: string;               // registro do conselho de química
  acreditacao?: string;      // ISO/IEC 17025, RBLE/MAPA...
}

/* ---------------- Permissões ---------------- */

export const MODULOS = [
  'dashboard', 'recepcao', 'amostras', 'ph', 'analises', 'laudos',
  'crm', 'financeiro', 'fiscal', 'estoque', 'equipamentos',
  'usuarios', 'configuracoes', 'auditoria',
] as const;
export type Modulo = (typeof MODULOS)[number];

export const ACOES = ['ver', 'criar', 'editar', 'excluir', 'aprovar', 'exportar'] as const;
export type Acao = (typeof ACOES)[number];

export type Permissao = `${Modulo}:${Acao}`;

export interface Papel {
  id: UUID;
  nome: string;
  descricao: string;
  sistema: boolean;             // papéis de sistema não podem ser excluídos
  permissoes: Permissao[];
  cor: string;                  // token hsl
}

export interface Usuario {
  id: UUID;
  nome: string;
  email: string;
  cargo: string;
  papelId: UUID;
  unidadeIds: UUID[];
  ativo: boolean;
  ultimoAcesso?: ISODate;
  iniciais: string;
  /** registro no conselho de química — quem assina laudo precisa do seu */
  crq?: string;
  /** Analista habilitado a assinar resultados destes grupos */
  habilitacoes: GrupoAnaliseId[];
  mfa: boolean;
}

/* ---------------- Grupos de análise (conforme sistema atual) ---------------- */

export type GrupoAnaliseId =
  | 'agua-efluentes' | 'bromatologia' | 'compostos-organicos'
  | 'corretivos-agricolas' | 'cromatografia' | 'derivados-cana'
  | 'fertilizantes' | 'foliar' | 'gesso' | 'nematoides'
  | 'patologia' | 'produtos-biologicos' | 'seiva' | 'sementes'
  | 'solo' | 'terceirizadas';

export interface GrupoAnalise {
  id: GrupoAnaliseId;
  nome: string;
  abreviacao: string;
  descricao: string;
  prazoPadraoDias: number;
  temPh: boolean;
  ativo: boolean;
}

/* ---------------- Parâmetros / métodos ---------------- */

export type TipoResultado = 'numerico' | 'texto' | 'opcao' | 'booleano';

export interface Parametro {
  id: UUID;
  codigo: string;              // "PH-H2O"
  nome: string;                // "pH em água"
  grupoId: GrupoAnaliseId;
  unidade: string;             // "", "cmolc/dm³", "mg/dm³"
  tipo: TipoResultado;
  metodo: string;              // "Embrapa 2017 — potenciometria 1:2,5"
  casasDecimais: number;
  /** faixa analítica aceitável do método */
  limiteInferior?: number;
  limiteSuperior?: number;
  /** incerteza expandida do método */
  incerteza?: number;
  /**
   * Limite de quantificação do método. Abaixo dele o laudo imprime
   * "< LQ": o laboratório não mediu zero, mediu menos do que o método
   * consegue afirmar, e num laudo de fertilizante essa diferença é a
   * que aprova ou reprova um lote.
   */
  lq?: number;
  /**
   * Relação entre elementos (C/N, N/P, Ca/Mg). É adimensional, então
   * o laudo não imprime unidade — os laudos atuais trazem "%" na C/N,
   * sugerindo uma porcentagem que não existe.
   */
  ehRelacao?: boolean;
  /** método do cadastro de metodologias, para o código sair sempre igual */
  metodologiaId?: UUID;
  preco: number;
  ativo: boolean;
  /** marca os parâmetros resolvidos pela estação de pH */
  ehPh?: boolean;
  /** meio de extração usado na leitura potenciométrica */
  extrator?: 'H2O' | 'CaCl2' | 'KCl' | 'SMP' | 'direto';
  proporcao?: string;          // "1:2,5"
}

/**
 * Pacote de ensaios vendido como unidade — o "Tipo de Análise" do
 * laboratório. O cliente não pede "pH em água"; pede o pacote
 * "SOL GP FERTILIDADE", que carrega os elementos dentro.
 *
 * Hierarquia: Análise (grupo) → Tipo de Análise (pacote) → Elemento (analito).
 */
export interface TipoAnalise {
  id: UUID;
  codigo: string;              // "SOL GP FERTILIDADE"
  nome: string;
  grupoId: GrupoAnaliseId;     // a Análise a que pertence
  parametroIds: UUID[];        // os Elementos que compõem o pacote
  prazoDias: number;
  /** preço do pacote; vazio soma o preço dos elementos */
  preco?: number;
  ativo: boolean;
}

/* ---------------- Clientes / CRM ---------------- */

export type TipoPessoa = 'PJ' | 'PF';
export type EstagioFunil = 'lead' | 'contato' | 'proposta' | 'negociacao' | 'ganho' | 'perdido';

export interface Cliente {
  id: UUID;
  codigo: string;
  nome: string;
  nomeFantasia?: string;
  tipo: TipoPessoa;
  documento: string;           // CNPJ/CPF
  inscricaoEstadual?: string;
  email: string;
  telefone: string;
  municipio: string;
  uf: string;
  cep: string;
  logradouro: string;
  segmento: string;            // "Usina", "Produtor rural", "Cooperativa"
  consultorId?: UUID;          // responsável comercial
  tabelaPrecoId: UUID;
  limiteCredito: number;
  condicaoPagamento: string;   // "28 DDL"
  ativo: boolean;
  criadoEm: ISODate;
  observacoes?: string;
}

export interface Contato {
  id: UUID;
  clienteId: UUID;
  nome: string;
  cargo: string;
  email: string;
  telefone: string;
  principal: boolean;
}

export interface Oportunidade {
  id: UUID;
  titulo: string;
  clienteId: UUID;
  estagio: EstagioFunil;
  valor: number;
  probabilidade: number;
  previsaoFechamento: ISODate;
  responsavelId: UUID;
  criadaEm: ISODate;
  ultimaInteracao: ISODate;
  origem: string;
  notas?: string;
}

export interface Interacao {
  id: UUID;
  clienteId: UUID;
  oportunidadeId?: UUID;
  tipo: 'ligacao' | 'email' | 'visita' | 'whatsapp' | 'reuniao';
  resumo: string;
  data: ISODate;
  autorId: UUID;
}

/* ---------------- Amostras ---------------- */

export type StatusAmostra =
  | 'recebida' | 'preparo' | 'em-analise' | 'aguardando-revisao'
  | 'liberada' | 'cancelada';

export type Prioridade = 'normal' | 'urgente' | 'emergencial';

export interface Amostra {
  id: UUID;
  protocolo: string;            // "25.014532"
  loteRecepcaoId: UUID;
  clienteId: UUID;
  grupoId: GrupoAnaliseId;
  unidadeId: UUID;
  identificacaoCampo: string;   // identificação dada pelo cliente
  /** pacote contratado para esta amostra */
  tipoAnaliseId?: UUID;
  /* ---- Campos do laudo analítico de fertilizante ---- */
  /** fabricação, validade e lote do produto amostrado */
  dataFabricacao?: ISODate;
  dataValidade?: ISODate;
  lote?: string;
  fornecedor?: string;
  /** quantidade representada pela amostra: "30.000,000 MTS" */
  quantidade?: string;
  /** sólido, granulado, líquido, farelado */
  naturezaFisica?: string;
  fazenda?: string;             // "Propriedade", no vocabulário do laboratório
  talhao?: string;
  profundidade?: string;        // "0-20 cm"
  cultura?: string;
  /**
   * Produtividade esperada do talhão, na unidade da cultura (sc/ha,
   * t/ha). Não é dado analítico: é o que o cliente planeja colher, e
   * é o que escala as doses de P e K na recomendação — a mesma
   * análise para 60 ou para 90 sacas pede adubação diferente.
   */
  produtividadeEsperada?: number;
  dataColeta: ISODate;
  dataRecepcao: ISODate;
  prazoEntrega: ISODate;
  status: StatusAmostra;
  prioridade: Prioridade;
  massaRecebida?: number;       // g
  temperaturaRecebimento?: number;
  conformeNoRecebimento: boolean;
  naoConformidade?: string;
  posicaoBandeja?: string;      // "B12-07"
  observacoes?: string;
  /* ---- Arquivo: depois da análise a amostra é guardada com a etiqueta ---- */
  /** quando entrou no arquivo (a liberação, quando o sistema registra) */
  arquivadaEm?: ISODate;
  /** quando saiu do arquivo, ao fim do prazo de guarda */
  descartadaEm?: ISODate;
  /** última impressão das etiquetas: a recepção vê o que ainda falta imprimir */
  etiquetaImpressaEm?: ISODate;
}

export interface LoteRecepcao {
  id: UUID;
  numero: string;               // "REC-2025-0841"
  clienteId: UUID;
  dataRecepcao: ISODate;
  recebidoPorId: UUID;
  quantidadeAmostras: number;
  notaFiscalRemessa?: string;
  transportadora?: string;
  observacoes?: string;
}

/* ---------------- Ensaios ---------------- */

export type StatusEnsaio =
  | 'pendente' | 'em-bancada' | 'lido' | 'revisado' | 'aprovado' | 'repetir';

export interface Ensaio {
  id: UUID;
  amostraId: UUID;
  parametroId: UUID;
  status: StatusEnsaio;
  valor?: number;
  valorTexto?: string;
  unidade: string;
  analistaId?: UUID;
  revisorId?: UUID;
  dataLeitura?: ISODate;
  dataAprovacao?: ISODate;
  /** leitura potenciométrica que originou o resultado */
  leituraPhId?: UUID;
  /**
   * Leitura bruta que a bancada anotou, quando o resultado saiu de uma
   * fórmula de leitura (T% do espectro, volume gasto na bureta). É o
   * registro primário: o resultado é conta, a leitura é o que se viu.
   */
  leitura?: number;
  observacao?: string;
  foraDeFaixa?: boolean;
  /**
   * Garantia declarada pelo fabricante, no laudo de fertilizante:
   * "95,00 Mín.", "40,00 Máx." ou um número cheio. É do lote, não do
   * método, por isso mora no ensaio e não no parâmetro — o mesmo
   * N total tem garantia diferente a cada produto analisado.
   */
  garantia?: string;
}

/** Um resultado lançado: o valor e, quando saiu da conta, a leitura que o originou. */
export interface EntradaResultado {
  ensaioId: UUID;
  valor: number;
  leitura?: number;
}

/* ---------------- Núcleo: potenciometria / pH ---------------- */

export type OrigemLeitura = 'instrumento' | 'manual' | 'importacao';

/**
 * Como se verifica que o aparelho ainda mede certo. Cada família tem
 * o seu rito: o potenciômetro calibra em vários tampões, a balança
 * confere contra massa padrão, a estufa contra termômetro aferido, e
 * o espectro roda a curva e olha o R².
 */
export type FormaVerificacao =
  | 'calibracao-multiponto'
  | 'curva-analitica'
  | 'massa-padrao'
  | 'padrao-de-verificacao'
  | 'temperatura'
  | 'nenhuma';

/**
 * Tipo de equipamento, como cadastro e não como união no código.
 *
 * O laboratório compra um ICP, um analisador elementar ou um
 * destilador de nitrogênio sem avisar o programador, e precisa que o
 * aparelho novo entre com o mesmo controle metrológico dos outros.
 */
export interface TipoEquipamento {
  id: UUID;                     // 'phmetro', 'espectrofotometro', ...
  codigo: string;               // "PHM"
  nome: string;
  /** a grandeza que o aparelho entrega em bruto: "absorbância", "mV" */
  grandeza: string;
  /** o resultado só existe passando por curva de calibração */
  exigeCurva: boolean;
  verificacao: FormaVerificacao;
  /** de quantos em quantos dias a verificação tem de ser refeita */
  periodicidadeDias: number;
  /** leitura bloqueada enquanto a verificação estiver vencida */
  bloqueiaVencido: boolean;
  /** protocolos de comunicação que o laboratório usa com esta família */
  protocolos: string[];
  ativo: boolean;
}

/**
 * Um registro de verificação metrológica, para qualquer família de
 * aparelho. É o que dá ao espectro e à balança o mesmo controle que
 * hoje só o potenciômetro tem.
 */
export interface VerificacaoEquipamento {
  id: UUID;
  equipamentoId: UUID;
  forma: FormaVerificacao;
  data: ISODate;
  analistaId: UUID;
  /** o que o padrão vale e o que o aparelho leu */
  valorNominal?: number;
  valorMedido?: number;
  /** erro relativo em %, calculado na entrada */
  erroPercentual?: number;
  /** R² da curva, quando a forma é curva analítica */
  r2?: number;
  resultado: 'aprovada' | 'alerta' | 'reprovada';
  validaAte: ISODate;
  observacao?: string;
}

export interface Equipamento {
  id: UUID;
  tag: string;                  // "PHM-02"
  nome: string;                 // "Potenciômetro de bancada"
  fabricante: string;
  modelo: string;
  numeroSerie: string;
  /** aponta para o cadastro de TipoEquipamento */
  tipo: string;
  unidadeId: UUID;
  setor: string;
  /** integração serial: baud rate e protocolo do fabricante */
  protocolo?: string;
  baudRate?: number;
  ativo: boolean;
  dataAquisicao: ISODate;
  proximaManutencao: ISODate;
  /** eletrodo acoplado, quando pHmetro */
  eletrodo?: Eletrodo;
}

export interface Eletrodo {
  id: UUID;
  modelo: string;
  numeroSerie: string;
  dataInstalacao: ISODate;
  /** vida útil estimada em meses */
  vidaUtilMeses: number;
}

export interface PontoCalibracao {
  /** valor nominal do tampão a 25 °C */
  tampao: number;               // 4.00 | 7.00 | 10.01
  /** potencial medido em mV */
  mV: number;
  temperatura: number;          // °C
  lote?: string;                // lote do tampão certificado
}

export type StatusCalibracao = 'valida' | 'vencida' | 'reprovada';

export interface Calibracao {
  id: UUID;
  equipamentoId: UUID;
  analistaId: UUID;
  data: ISODate;
  pontos: PontoCalibracao[];
  /** % em relação ao slope teórico de Nernst (59,16 mV/pH a 25 °C) */
  slopePercentual: number;
  /** mV medidos no ponto isopotencial (pH 7) */
  offsetMv: number;
  slopeMvPorPh: number;
  r2: number;
  status: StatusCalibracao;
  validaAte: ISODate;
  observacao?: string;
}

/** Amostragem bruta do instrumento durante a estabilização */
export interface PontoTrace {
  t: number;                    // segundos desde o início
  mV: number;
  ph: number;
  temperatura: number;
}

export interface LeituraPh {
  id: UUID;
  ensaioId: UUID;
  amostraId: UUID;
  parametroId: UUID;
  equipamentoId: UUID;
  calibracaoId: UUID;
  analistaId: UUID;
  origem: OrigemLeitura;
  /** leitura bruta do eletrodo */
  mV: number;
  temperatura: number;
  /** pH calculado a partir de mV + calibração */
  phBruto: number;
  /** pH após compensação automática de temperatura para 25 °C */
  phCorrigido: number;
  /** desvio em mV/min no momento da captura */
  derivaMvPorMin: number;
  estavel: boolean;
  /** segundos até estabilizar */
  tempoEstabilizacaoS: number;
  extrator: 'H2O' | 'CaCl2' | 'KCl' | 'SMP' | 'direto';
  proporcao: string;
  dataHora: ISODate;
  trace?: PontoTrace[];
  /** réplicas da mesma amostra, para cálculo de RSD */
  replicaDe?: UUID;
  observacao?: string;
}

/* ---------------- Controle de qualidade ---------------- */

export type ResultadoCQ = 'aprovado' | 'alerta' | 'reprovado';

export interface AmostraControle {
  id: UUID;
  nome: string;                 // "MRC Solo pH 5,52"
  tipo: 'mrc' | 'controle-interno' | 'branco' | 'duplicata';
  valorAlvo: number;
  desvioPadrao: number;
  lote: string;
  validade: ISODate;
  grupoId: GrupoAnaliseId;
}

export interface RegistroCQ {
  id: UUID;
  controleId: UUID;
  equipamentoId: UUID;
  analistaId: UUID;
  data: ISODate;
  valorMedido: number;
  /** desvio em unidades de sigma (eixo da carta de Levey-Jennings) */
  zScore: number;
  resultado: ResultadoCQ;
  regraViolada?: string;        // "1-3s", "2-2s", "R-4s", "10x"
}

/* ---------------- Laudos ---------------- */

export type StatusLaudo = 'rascunho' | 'aguardando-assinatura' | 'emitido' | 'cancelado';

export interface Laudo {
  id: UUID;
  numero: string;               // "LA-2025-03188"
  clienteId: UUID;
  amostraIds: UUID[];
  grupoId: GrupoAnaliseId;
  status: StatusLaudo;
  emitidoEm?: ISODate;
  assinadoPorId?: UUID;
  versao: number;
  hashDocumento?: string;       // integridade / verificação pública
  enviadoEmail: boolean;
  observacoes?: string;
}

/* ---------------- Comercial / financeiro ---------------- */

export interface TabelaPreco {
  id: UUID;
  nome: string;
  desconto: number;             // % sobre a tabela cheia
  ativa: boolean;
}

export type StatusOrcamento = 'rascunho' | 'enviado' | 'aprovado' | 'recusado' | 'expirado';

export interface Orcamento {
  id: UUID;
  numero: string;
  clienteId: UUID;
  oportunidadeId?: UUID;
  status: StatusOrcamento;
  emitidoEm: ISODate;
  validoAte: ISODate;
  itens: ItemOrcamento[];
  desconto: number;
  total: number;
  responsavelId: UUID;
}

export interface ItemOrcamento {
  parametroId?: UUID;
  grupoId?: GrupoAnaliseId;
  descricao: string;
  quantidade: number;
  valorUnitario: number;
}

export type StatusTitulo = 'aberto' | 'pago' | 'vencido' | 'cancelado' | 'parcial';
export type TipoTitulo = 'receber' | 'pagar';

export interface Titulo {
  id: UUID;
  tipo: TipoTitulo;
  numero: string;
  clienteId?: UUID;
  fornecedor?: string;
  descricao: string;
  categoria: string;            // centro de custo / plano de contas
  emissao: ISODate;
  vencimento: ISODate;
  pagamento?: ISODate;
  valor: number;
  valorPago: number;
  status: StatusTitulo;
  formaPagamento?: 'boleto' | 'pix' | 'transferencia' | 'cartao' | 'dinheiro';
  notaFiscalId?: UUID;
}

/* ---------------- Fiscal ---------------- */

export type StatusNota =
  | 'rascunho' | 'em-processamento' | 'autorizada' | 'rejeitada' | 'cancelada';

export interface NotaFiscal {
  id: UUID;
  /** laboratório presta serviço → NFS-e municipal; venda de insumo → NF-e */
  modelo: 'NFS-e' | 'NF-e';
  numero: string;
  serie: string;
  clienteId: UUID;
  emissao: ISODate;
  competencia: string;          // "2025-09"
  status: StatusNota;
  /** código do serviço na lista da LC 116/03 — 17.01 / 21.01 p/ laboratório */
  codigoServico: string;
  discriminacao: string;
  valorServicos: number;
  deducoes: number;
  baseCalculo: number;
  aliquotaIss: number;
  valorIss: number;
  issRetido: boolean;
  valorIr: number;
  valorPis: number;
  valorCofins: number;
  valorCsll: number;
  valorInss: number;
  valorLiquido: number;
  chaveAcesso?: string;
  protocoloAutorizacao?: string;
  motivoRejeicao?: string;
  laudoIds: UUID[];
}

/* ---------------- Estoque de reagentes ---------------- */

export type ClasseReagente = 'padrao' | 'tampao' | 'solvente' | 'acido' | 'base' | 'vidraria' | 'consumivel';

export interface ItemEstoque {
  id: UUID;
  codigo: string;
  nome: string;
  classe: ClasseReagente;
  fabricante: string;
  unidadeMedida: string;        // "L", "kg", "un"
  saldo: number;
  estoqueMinimo: number;
  localizacao: string;
  custoUnitario: number;
  /** controle da Polícia Federal / Exército para produtos controlados */
  controlado: boolean;
}

export interface LoteReagente {
  id: UUID;
  itemId: UUID;
  lote: string;
  validade: ISODate;
  quantidade: number;
  certificadoUrl?: string;
  aberto: boolean;
  abertoEm?: ISODate;
}

export interface MovimentoEstoque {
  id: UUID;
  itemId: UUID;
  loteId?: UUID;
  tipo: 'entrada' | 'saida' | 'ajuste' | 'descarte';
  quantidade: number;
  data: ISODate;
  usuarioId: UUID;
  motivo: string;
}

/* ---------------- Auditoria ---------------- */

/* ---------------- Importação de planilha ---------------- */

/**
 * Registro de um arquivo importado. Guarda o resumo (quem, quando, quantas
 * linhas) e, item a item, qual ensaio recebeu qual valor — é o que responde,
 * numa auditoria, de onde veio um resultado. O hash do conteúdo é o que
 * permite reconhecer o mesmo arquivo subindo duas vezes.
 */
export interface Importacao {
  id: UUID;
  arquivo: string;
  /** SHA-256 do conteúdo lido, em hexadecimal */
  hash: string;
  fluxo: 'amostras' | 'resultados';
  linhas: number;
  gravados: number;
  usuarioId: UUID;
  unidadeId: UUID;
  data: ISODate;
  /** o operador foi avisado de que o arquivo já havia entrado e seguiu assim mesmo */
  reimportacao: boolean;
  itens: Array<{ ensaioId: UUID; valor: number }>;
}

/**
 * Modelo do laudo.
 *
 * O laudo é o único artefato que sai do laboratório e vira documento
 * do cliente, e cada laboratório quer o seu: logotipo, cabeçalho,
 * ordem e agrupamento dos ensaios, quais observações entram e como a
 * assinatura aparece. Nada disso pode depender de quem escreve a tela.
 */
export interface ModeloLaudo {
  id: UUID;
  nome: string;
  /** vale só para esta unidade, quando o grupo tem mais de um CNPJ */
  unidadeId?: UUID;
  /** vale só para esta análise, quando o laudo de solo difere do de água */
  grupoId?: GrupoAnaliseId;
  /** imagem do timbre; vazio usa só o nome da unidade */
  logoUrl?: string;
  /** linhas extras do cabeçalho, uma por linha */
  cabecalho?: string;
  rodape?: string;
  /**
   * Ordem dos ensaios no laudo. O que não estiver aqui vai depois,
   * na ordem do cadastro — assim um elemento novo não some do laudo
   * por não ter sido acrescentado ao modelo.
   */
  ordemParametros: UUID[];
  agrupamento: 'nenhum' | 'metodologia';
  /**
   * A forma do documento. O laboratório tem dois padrões — o laudo
   * analítico de fertilizante, com coluna de garantia, e o de tecido
   * vegetal, com barra de suficiência por cultura — e o genérico, que
   * serve para solo e água. Outros entram como modelo, sem código novo.
   */
  layout: 'generico' | 'analitico' | 'foliar';
  /** registro no MAPA, impresso no cabeçalho do laudo analítico */
  registroMapa?: string;
  /** selo do programa interlaboratorial, no laudo foliar */
  selo?: string;
  /** imprime a tabela de referência da cultura no rodapé do foliar */
  mostrarTabelaReferencia: boolean;
  /** fonte citada nessa tabela */
  fonteReferencia?: string;
  /** observações fixas que entram neste laudo, na ordem escolhida */
  observacaoIds: UUID[];
  mostrarIncerteza: boolean;
  mostrarInterpretacao: boolean;
  mostrarMetodos: boolean;
  /** cargo sob a assinatura */
  cargoAssinatura: string;
  disposicaoPadrao: 'amostra' | 'matriz';
  ativo: boolean;
}

/**
 * Fórmula de um resultado calculado.
 *
 * SB, CTC, V%, m%, H+Al pelo SMP, PRNT: cada laboratório — às vezes
 * cada estado — usa equação diferente. Com a conta cravada no código,
 * quem não usa a de Minas precisa de um programador para fechar um
 * laudo. As variáveis são os códigos dos elementos da mesma amostra.
 */
export interface Formula {
  id: UUID;
  parametroId: UUID;
  /** "CA + MG + K / 391 + NA" */
  expressao: string;
  /** de onde a equação veio, para o laudo poder citar */
  fonte?: string;
  /** quando preenchida, a fórmula só vale para este grupo de análise */
  grupoId?: GrupoAnaliseId;
  ativa: boolean;
  observacao?: string;
  /**
   * Fórmula de leitura: a conta parte do que a bancada lê para o
   * próprio elemento — a transmitância do fósforo, o volume gasto na
   * titulação do alumínio —, e não de outros resultados da amostra.
   * A grade de lançamento pede a leitura e grava o resultado da conta,
   * como a planilha do laboratório fazia.
   */
  leitura?: LeituraFormula;
  /**
   * Tabela de consulta, em pares [x, y] na ordem em que o laboratório
   * a mantém. A equação a usa como `tabela(PH-SMP)`.
   */
  tabela?: Array<[number, number]>;
}

export interface LeituraFormula {
  /** o nome da leitura na equação: "T", "VG" */
  variavel: string;
  /** como a grade e a planilha pedem a leitura: "T (%)" */
  rotulo: string;
}

/**
 * Modelo de importação salvo por equipamento.
 *
 * Cada marca exporta de um jeito, e sem isto o analista remapeia as
 * mesmas colunas toda vez que traz a planilha do aparelho — todo dia,
 * para o mesmo arquivo. O modelo guarda o acerto uma vez.
 */
export interface ModeloImportacao {
  id: UUID;
  nome: string;
  /** o aparelho cujo arquivo este modelo lê */
  equipamentoId?: UUID;
  /** ou a família inteira, quando o formato é o mesmo */
  tipoEquipamentoId?: string;
  fluxo: 'amostras' | 'resultados';
  separador?: string;
  /** linhas de preâmbulo a pular: relatório de aparelho vem com cabeçalho de marca */
  linhasIgnoradas: number;
  temCabecalho: boolean;
  /** o aparelho escreve decimal com vírgula */
  decimalVirgula: boolean;
  /**
   * Para onde vai cada coluna, pelo título normalizado. Pelo título e
   * não pelo índice porque o aparelho reordena colunas entre versões
   * de firmware, e um modelo preso ao índice passa a ler o número
   * errado em silêncio.
   */
  porTitulo: Record<string, string>;
  /** usado só quando o arquivo não tem cabeçalho */
  porIndice?: Record<number, string>;
  ativo: boolean;
  criadoPorId?: UUID;
  data: ISODate;
}

/**
 * Coleções de cadastro que o laboratório edita pela própria tela. Cada
 * laboratório tem seus métodos, preços e tabelas: nada disso pode exigir
 * um programador.
 */
/**
 * Critério de aceitação de um ensaio. Vale para toda análise quando não
 * aponta alvo; apontando grupo ou elemento, vence o mais específico.
 * Era constante no código — e cada laboratório valida o seu método com
 * limites próprios.
 */
export interface CriterioAceitacao {
  id: UUID;
  nome: string;
  grupoId?: GrupoAnaliseId;
  parametroId?: UUID;
  /** vale só para elemento resolvido por eletrodo — critério de eletrodo não se aplica a espectro */
  somentePh?: boolean;
  /** desvio relativo máximo entre réplicas da mesma amostra */
  rsdMaxPercentual: number;
  /** diferença máxima aceita entre duplicatas de controle */
  diferencaMaxPercentual?: number;
  /** |z| máximo no controle de qualidade antes de reprovar */
  zScoreMax?: number;
  /* potenciometria */
  slopeMin?: number;
  slopeMax?: number;
  slopeAlerta?: number;
  offsetMaxMv?: number;
  r2Min?: number;
  derivaMaxMvPorMin?: number;
  janelaEstabilidadeS?: number;
  ativo: boolean;
}

export type ColecaoCadastro =
  | 'unidades' | 'grupos' | 'parametros' | 'tiposAnalise' | 'metodologias'
  | 'bandejas' | 'profundidades' | 'culturas' | 'tiposCliente'
  | 'observacoesFixas' | 'convenios' | 'regrasDesconto' | 'criterios'
  | 'tiposEquipamento' | 'modelosImportacao' | 'formulas' | 'modelosLaudo'
  | 'tabelasRecomendacao' | 'recomendacoesCultura';

export interface RegistroAuditoria {
  id: UUID;
  data: ISODate;
  usuarioId: UUID;
  acao: string;
  entidade: string;
  entidadeId: string;
  detalhe: string;
  ip?: string;
}

/* ============================================================
   AQUISIÇÃO GENÉRICA DE MEDIÇÕES
   O pH é um instrumento, não o molde. Tudo que um aparelho de
   bancada produz entra por aqui, no mesmo envelope, venha de
   cabo serial, de arquivo, de API ou da mão do analista.
   ============================================================ */

/** Grandeza física que um instrumento entrega. */
export type Grandeza =
  | 'ph' | 'potencial' | 'temperatura' | 'massa' | 'absorbancia'
  | 'condutividade' | 'volume' | 'concentracao' | 'intensidade'
  | 'umidade' | 'turbidez';

export interface Medicao {
  grandeza: Grandeza;
  valor: number;
  unidade: string;
}

export type TipoInstrumento =
  | 'phmetro' | 'balanca' | 'espectrofotometro' | 'fotometro-chama'
  | 'absorcao-atomica' | 'titulador' | 'destilador' | 'condutivimetro'
  | 'turbidimetro' | 'cromatografo' | 'estufa' | 'agitador' | 'outro';

export type Transporte = 'serial' | 'arquivo' | 'api' | 'manual';

export interface ConfigSerial {
  baudRate: number;
  dataBits?: 7 | 8;
  stopBits?: 1 | 2;
  parity?: 'none' | 'even' | 'odd';
}

/** Extração de uma grandeza da linha emitida pelo instrumento. */
export interface CampoPerfil {
  grandeza: Grandeza;
  /** expressão regular com um grupo de captura para o número */
  padrao: string;
  /** unidade assumida quando a linha não a declara */
  unidade?: string;
  /** multiplicador aplicado ao valor extraído (ex.: mg para g) */
  fator?: number;
}

/**
 * Perfil de instrumento — o driver vive como CADASTRO, não como código.
 * Suportar um aparelho novo num cliente novo passa a ser preencher um
 * formulário, não publicar uma versão do sistema.
 */
export interface PerfilInstrumento {
  id: string;
  nome: string;
  fabricante: string;
  modelo: string;
  tipoInstrumento: TipoInstrumento;
  transporte: Transporte;
  serial?: ConfigSerial;
  /** extração por expressão regular, campo a campo */
  campos: CampoPerfil[];
  /** formato tabular: a ordem das grandezas nas colunas */
  colunas?: { separador: string; ordem: Array<Grandeza | null> };
  /** quando casa, o instrumento sinalizou que a leitura estabilizou */
  padraoEstavel?: string;
  /** a grandeza que vira o resultado do ensaio */
  grandezaPrincipal: Grandeza;
  /** linha real do aparelho, usada para conferir o perfil no cadastro */
  exemplo: string;
  /** perfis de fábrica não podem ser excluídos, só desativados */
  sistema: boolean;
  ativo: boolean;
  observacao?: string;
}

export type OrigemMedicao = 'instrumento' | 'agente' | 'api' | 'importacao' | 'manual';

/**
 * Envelope único de ingestão. Todo adaptador entrega nisto, e é sobre
 * isto que a validação, a auditoria e a correção acontecem — uma vez só,
 * independentemente de o número ter vindo de um cabo ou de um teclado.
 */
export interface EnvelopeMedicao {
  /** impede que um reenvio depois de queda de rede duplique a leitura */
  idempotencia: string;
  instrumento: { tag: string; numeroSerie?: string };
  amostra: { protocolo?: string; identificacaoCampo?: string };
  /** código do parâmetro; ausente, resolve-se pela grandeza principal */
  parametroCodigo?: string;
  /** a medição que vira resultado */
  principal: Medicao;
  /** temperatura, potencial e o que mais o aparelho tiver mandado */
  auxiliares: Medicao[];
  /** horário do instrumento, não o do servidor */
  instante: ISODate;
  calibracaoId?: string;
  operadorId?: string;
  origem: OrigemMedicao;
  /** a linha crua, guardada para sempre: é o que prova a rastreabilidade */
  linha?: string;
  perfilId?: string;
}

/* ============================================================
   CADASTROS DE APOIO
   Vocabulário do laboratório: a Curva converte a leitura bruta
   do instrumento em concentração; a Legenda converte o número
   em interpretação. Os dois eram código; viram cadastro.
   ============================================================ */

export interface PontoCurva {
  /** concentração do padrão preparado */
  concentracao: number;
  /** leitura do instrumento para esse padrão (absorbância, intensidade…) */
  leitura: number;
  /** ponto descartado do ajuste, mas mantido no registro */
  descartado?: boolean;
}

export type TipoAjuste = 'linear' | 'linear-sem-intercepto';

/**
 * Curva de calibração analítica. Nada a ver com a calibração do
 * pHmetro: aqui o instrumento devolve um sinal (absorbância,
 * intensidade de chama) e a curva traduz esse sinal em concentração.
 */
export interface Curva {
  id: UUID;
  codigo: string;
  nome: string;
  parametroId: UUID;
  equipamentoId?: UUID;
  tipoAjuste: TipoAjuste;
  pontos: PontoCurva[];
  /** coeficiente angular do ajuste: leitura por unidade de concentração */
  coefAngular: number;
  coefLinear: number;
  r2: number;
  /** limite de detecção e de quantificação, na unidade do parâmetro */
  lod?: number;
  loq?: number;
  /** fator de diluição aplicado antes da leitura */
  diluicao: number;
  analistaId?: UUID;
  data: ISODate;
  validaAte: ISODate;
  ativa: boolean;
  observacao?: string;
}

export type SeveridadeFaixa = 'critico' | 'atencao' | 'bom' | 'ideal' | 'neutro';

export interface FaixaLegenda {
  /** limite inferior, inclusivo; ausente significa "sem piso" */
  de?: number;
  /** limite superior, exclusivo; ausente significa "sem teto" */
  ate?: number;
  rotulo: string;
  descricao?: string;
  severidade: SeveridadeFaixa;
}

/**
 * Faixas de interpretação de um resultado. Cada laboratório adota a
 * referência que quiser — CFSEMG, Boletim 100, manual próprio do
 * cliente — então isso não pode estar cravado no código.
 */
export interface Legenda {
  id: UUID;
  codigo: string;
  nome: string;
  parametroId: UUID;
  /** quando preenchida, a legenda só vale para esta cultura */
  cultura?: string;
  fonte: string;
  faixas: FaixaLegenda[];
  padrao: boolean;
  ativa: boolean;
}

/* ---------------- Cadastros simples ---------------- */

/**
 * O método, como o laboratório o cadastra.
 *
 * É o registro central do ciclo: o elemento aponta para ele, e com
 * isso o código sai sempre escrito do mesmo jeito. Nos laudos atuais
 * o mesmo método aparece como "IN SDA CAP. 1 C 1.3", "IN SDA CAP. I
 * C 2" e "IN CAP. 1 C 11.2" — três grafias para uma norma só, porque
 * cada uma foi digitada à mão.
 */
export interface Metodologia {
  id: UUID;
  /** "IN SDA CAP. I C 2", "SOLOSEPLANTAS - P 0051", "U.S.EPA 3050-B" */
  codigo: string;
  nome: string;
  norma: string;
  versao: string;
  vigenteDesde: ISODate;
  /** extração ou digestão que o método emprega */
  extrator?: string;
  /** família de equipamento que executa o ensaio */
  tipoEquipamentoId?: string;
  /** unidade e casas decimais que o método entrega */
  unidade?: string;
  casasDecimais?: number;
  /** limite de quantificação do método */
  lq?: number;
  /** incerteza expandida */
  incerteza?: number;
  ativa: boolean;
}

export interface Bandeja {
  id: UUID;
  codigo: string;
  nome: string;
  linhas: number;
  colunas: number;
  setor: string;
  ativa: boolean;
}

export interface ItemSimples {
  id: UUID;
  codigo: string;
  nome: string;
  ativo: boolean;
  observacao?: string;
}

export interface Convenio extends ItemSimples {
  tabelaPrecoId?: UUID;
  desconto: number;
  validoAte?: ISODate;
}

export interface RegraDesconto extends ItemSimples {
  /** a partir de quantas amostras no mesmo lote */
  quantidadeMinima: number;
  percentual: number;
}

/* ---------------- Recomendação agronômica ---------------- */

/**
 * Como a necessidade de calagem é calculada.
 *
 * Os três convivem no Brasil porque respondem a solos diferentes, e
 * um laboratório que atende mais de um estado usa mais de um:
 *
 * - `saturacao-bases` — eleva V% ao valor que a cultura pede. É o
 *   método do CFSEMG (MG) e do Boletim 100 (SP).
 * - `neutralizacao-al` — neutraliza o alumínio tóxico e repõe
 *   Ca+Mg ao mínimo. Usado no Cerrado, onde a CTC é baixa e o
 *   método da saturação subestima a dose.
 * - `smp` — lê a dose numa curva tabulada do índice SMP. É o método
 *   oficial do RS e de SC (CQFS-RS/SC).
 */
export type MetodoCalagem = 'saturacao-bases' | 'neutralizacao-al' | 'smp';

/**
 * Ponto da curva SMP: para cada índice, a dose de calcário PRNT 100%
 * que leva o solo a cada pH alvo. Vem tabulada na publicação, não de
 * equação, por isso é cadastro e se interpola entre pontos.
 */
export interface PontoSmp {
  indice: number;
  /** t/ha de calcário PRNT 100% para chegar a pH 5,5 */
  ph55: number;
  ph60: number;
  ph65: number;
}

/**
 * A tabela de referência que o laboratório adota para recomendar.
 *
 * Cada estado tem a sua, e a mesma amostra recomendada por duas
 * tabelas dá duas doses — por isso a tabela é cadastro e o laudo
 * cita qual usou.
 */
export interface TabelaRecomendacao {
  id: UUID;
  codigo: string;              // 'CFSEMG-5A'
  nome: string;                // '5ª Aproximação — CFSEMG'
  /** estado ou região: 'MG', 'SP', 'RS/SC', 'Cerrado' */
  regiao: string;
  fonte: string;
  metodoCalagem: MetodoCalagem;
  /**
   * Profundidade de incorporação pressuposta pela tabela, em cm.
   * A dose publicada vale para essa camada; incorporar mais fundo
   * exige proporcionalmente mais corretivo.
   */
  profundidadeIncorporacao: number;
  /** só no método SMP */
  pontosSmp?: PontoSmp[];
  padrao: boolean;
  ativa: boolean;
}

/** Dose de um nutriente conforme o teor encontrado no solo. */
export interface DosePorClasse {
  /** teor no solo: limite inferior, inclusivo */
  de?: number;
  /** limite superior, exclusivo */
  ate?: number;
  /** kg/ha do nutriente na forma em que é vendido (P₂O₅, K₂O) */
  dose: number;
  /** rótulo da classe na publicação: 'Baixo', 'Médio', 'Adequado' */
  classe: string;
}

/**
 * O que a tabela pede para uma cultura.
 *
 * O nitrogênio não sai da análise de solo — nenhum extrator mede N
 * disponível de forma útil, porque ele mineraliza na estação. Então
 * vem da cultura e da produtividade esperada, não do resultado.
 */
export interface RecomendacaoCultura {
  id: UUID;
  tabelaId: UUID;
  /** código da cultura no cadastro: 'SOJA' */
  cultura: string;
  /** método da saturação: V% a atingir */
  saturacaoDesejada?: number;
  /** método do alumínio: Ca+Mg mínimo, cmolc/dm³ */
  caMgDesejado?: number;
  /** método do alumínio: coeficiente do Al³⁺, função da textura */
  fatorAluminio?: number;
  /** método SMP: pH a atingir (5,5 / 6,0 / 6,5) */
  phAlvo?: number;
  /** produtividade de referência das doses abaixo */
  produtividadeReferencia?: number;
  unidadeProdutividade?: string;   // 'sc/ha', 't/ha'
  /** kg/ha de N */
  nitrogenio?: number;
  /** kg/ha de P₂O₅ por teor de P no solo (mg/dm³) */
  fosforo: DosePorClasse[];
  /** kg/ha de K₂O por teor de K no solo (mg/dm³) */
  potassio: DosePorClasse[];
  observacao?: string;
  ativa: boolean;
}

/* ---------------- Ensaio de proficiência (interlaboratorial) ---------------- */

/**
 * O programa de que o laboratório participa.
 *
 * O controle interno diz se a bancada está estável; só o programa
 * interlaboratorial diz se ela está certa. A ISO/IEC 17025 (7.7.2)
 * exige participação, e é esta a evidência que o auditor pede.
 */
export interface ProgramaProficiencia {
  id: UUID;
  codigo: string;               // 'PAQLF'
  nome: string;                 // 'Programa de Análise de Qualidade de Laboratórios de Fertilidade'
  organizador: string;          // 'Embrapa Solos'
  grupoId: GrupoAnaliseId;
  /** quantas rodadas por ano o programa promove */
  rodadasPorAno: number;
  ativo: boolean;
  observacao?: string;
}

export type StatusRodada =
  | 'inscrita'      // o laboratório se inscreveu; a amostra ainda não chegou
  | 'recebida'      // a amostra chegou e está na bancada
  | 'enviada'       // os resultados foram relatados ao organizador
  | 'avaliada'      // o relatório do organizador voltou, com os valores designados
  | 'cancelada';

export interface RodadaProficiencia {
  id: UUID;
  programaId: UUID;
  /** identificação da rodada no programa: '2026/1' */
  codigo: string;
  dataRecebimento?: ISODate;
  /** prazo para relatar ao organizador */
  prazoEnvio: ISODate;
  dataEnvio?: ISODate;
  /** quando o relatório com os valores designados voltou */
  dataAvaliacao?: ISODate;
  status: StatusRodada;
  /** quantos laboratórios participaram: o consenso vale pelo tamanho */
  participantes?: number;
  observacao?: string;
}

/**
 * O que o laboratório relatou e o que o programa devolveu, para um
 * ensaio de uma rodada.
 *
 * Os escores não ficam aqui: são derivados e mudam se o organizador
 * reemite o relatório com outro valor designado. Guardar o z
 * gravado deixaria o histórico discordando da própria conta.
 */
export interface ResultadoProficiencia {
  id: UUID;
  rodadaId: UUID;
  parametroId: UUID;
  /** o que o laboratório relatou */
  valor: number;
  /** incerteza expandida que o laboratório declarou, para o En */
  incerteza?: number;
  /** valor designado, do consenso — só existe depois da avaliação */
  designado?: number;
  /** desvio padrão para avaliação da proficiência (σ) */
  desvioAlvo?: number;
  /** incerteza padrão do valor designado (u_X) */
  incertezaDesignado?: number;
  /** incerteza expandida do valor designado (U_X) */
  incertezaExpandidaDesignado?: number;
  /** o que o laboratório registrou como causa e ação, quando o z reprovou */
  acaoCorretiva?: string;
}

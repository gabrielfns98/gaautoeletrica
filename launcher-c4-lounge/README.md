# C4 Lounge Launcher

Launcher (tela inicial) Android para centrais multimídia instaladas no **Citroën C4 Lounge Tendance 2014**,
pensado para tela **1280×720** na horizontal. Também se adapta a 1024×600 e outras resoluções.

**[⬇ Baixar o APK, a logo e a animação de inicialização](downloads/)**

![Prévia da tela inicial](preview.png)
![Prévia do computador de bordo](preview-obd.png)

> Todas as telas (lista de apps, escolha de app, histórico, janelas de ajustes, abastecimento e adaptador)
> estão na pasta [`telas/`](telas/).
>
> As imagens acima são prévias do layout em HTML, feitas com as mesmas medidas, cores e fonte do app.
> Não são capturas do app rodando. Na tela inicial, Google Maps, Waze, Spotify e YouTube aparecem com os
> ícones oficiais. Rádio, Telefone e Ajustes são apps da própria central e o ícone muda de modelo para
> modelo, por isso estão genéricos na prévia. No app, cada atalho mostra o ícone do app instalado.

## O que tem

- **Relógio grande e data em português**. Tocar no relógio abre o app de alarmes.
- **Velocidade e consumo** num cartão só: velocidade pelo OBD2 (ou pelo GPS, sem OBD2) e consumo instantâneo
  com a média da viagem. Tocar abre o computador de bordo.
- **Controles de mídia** (anterior / tocar-pausar / próxima) que funcionam com o player que estiver tocando
  (Spotify, YouTube Music, rádio, Bluetooth…).
- **8 atalhos grandes** com o **ícone original de cada app**: Navegação, Waze, Música, Rádio, Telefone,
  YouTube, Câmera de ré e Ajustes. Atalho sem app mostra um ícone desenhado na cor de destaque.
  - Cada atalho acha o app sozinho: primeiro pelos pacotes conhecidos, depois pelo nome do app
    (ex.: qualquer app da central chamado "Rádio", "FM", "Bluetooth", "AVIN", "Câmera"…).
  - **Toque longo** num atalho para escolher outro app. O bloco passa a mostrar o nome do app escolhido.
    No seletor, "PADRÃO" volta à escolha automática.
- **Todos os apps**: lista em ordem alfabética. Toque longo num app abre as informações dele (para desinstalar, por exemplo).
- **Cor de destaque** trocável com um toque (Azul, Branco, Âmbar, Vermelho, Verde), para combinar com a
  iluminação do painel do carro.
- **Três visuais**: **Painel**, **Garagem** e **Clássico**. **Deslize o dedo para o lado** em
  qualquer parte da tela inicial para trocar (para a esquerda vai para o próximo, para a direita
  volta); no Painel, arrastar em cima do mapa continua mexendo no mapa. Também dá pelo botão
  **VISUAL** no rodapé → "Visual".
  O **Painel** tem um mapa de verdade à esquerda, o carro em 3D com os dados do OBD2 e a música
  tocando à direita e os atalhos numa barra embaixo, com o ícone de verdade de cada app (veja
  "Mapa e navegação" abaixo).
  O **Garagem**, o padrão, com a foto do carro no fundo,
  relógio, música, velocidade e consumo em cartões em volta e os 8 atalhos numa barra embaixo; e
  **Clássico**, com os blocos grandes. No Garagem, **VISUAL** → "Foto do carro" troca entre o
  **render 3D** (padrão: o carro em render, à direita, com velocidade e consumo numa coluna à
  esquerda; **tocar no carro acende ou apaga os faróis**), a **foto inteira** (a foto de verdade, com
  o fundo escurecido e desfocado em volta do carro), a **recortada** (carro num estúdio escuro) e
  **sem foto**. As imagens do render são feitas por `tools/render_farois.py` (versão acesa e apagada,
  rodas pretas; posições em `tools/render_farois_luzes.json`). As fotos ficam em
  `app/res/drawable-nodpi/garage_photo.jpg` (1280×720) e `garage_car.png`.
- **Abertura Citroën**: quando a central liga, o launcher toca a animação da Citroën em tela cheia
  (cerca de 6 s) antes de mostrar a tela inicial. Toque na tela para pular. O botão **VISUAL**, no
  rodapé, deixa ver a animação na hora e ligar ou desligar a abertura. Ela não substitui a animação do
  sistema ("Powered by Android"), que continua aparecendo antes. Para trocar essa, veja abaixo.
- Funciona do **Android 4.4 ao Android 14**. Sem anúncios e sem coleta de dados. A internet só é
  usada pelo mapa do visual Painel (veja abaixo).

## Mapa e navegação (visual Painel)

![Visual Painel navegando](telas/previa-estilos/painel-navegando.png)

*Prévia montada no computador com o mapa e a rota de verdade (não é foto da central).*

- **Mapa** do OpenStreetMap, escurecido para a noite, com a posição do carro. Arrastar solta o mapa
  do carro; o botão de mira volta. Pinça ou toque duplo para zoom, ou os botões **+ / −**.
  Os pedaços do mapa por onde você já passou ficam guardados (até 80 MB) e aparecem sem internet.
- **Buscar destino**: endereço, lugar ou estabelecimento (busca do OpenStreetMap, os mais perto
  primeiro). Escolha um resultado para ver a rota, o tempo e a hora de chegada.
- **Iniciar**: navegação curva a curva no próprio cartão, **com voz** em português ("Em 300 metros,
  vire à direita na Rua X"), seta da próxima manobra, chegada, tempo e distância. Se sair da rota,
  **recalcula sozinho**. Continua funcionando com outro app na frente (notificação "Encerrar").
  Botões: **Encerrar**, voz liga/desliga e **Mapa: frente / norte** (girar o mapa para a frente do
  carro, ou norte sempre para cima, que deixa os nomes das ruas na posição normal).
  O mapa é imagem: girando para a frente, os nomes das ruas giram junto.
- **Casa** e **Trabalho**: no primeiro toque pede o endereço e salva; depois é um toque só.
  Toque longo troca o endereço.
- **Postos**: postos de combustível perto de você, numerados no mapa e na lista.
- **Maps | Waze**: escolhe para qual app mandar a rota. Na prévia e durante a navegação, o botão
  **Waze** / **Abrir no Waze** abre o destino direto lá (e encerra a navegação daqui para não falar
  em dobro). O trânsito em tempo real e os alertas continuam só no próprio Waze.
- **Mandar para o Waze / Maps sem perder o mapinha**: ao tocar em Waze (ou Maps) numa rota, o app
  deles guia com a voz deles e o cartão continua mostrando o trajeto até o mesmo destino, calado,
  com o carro andando na linha, a instrução do Waze/Maps e a hora de chegada. Se o carro for por
  outro caminho, a linha se refaz por onde ele está. Encerrou lá, encerra aqui (com o acesso a
  notificações liberado). Navegação aberta direto no Waze, sem passar pelo launcher, mostra o carro
  e a instrução, mas não a linha: o Waze não conta o destino para outros apps.
- **Espelho do Waze / Maps**: com o Waze ou o Google Maps navegando por trás, a instrução deles
  aparece no cartão do mapa. Precisa liberar **Acesso a notificações** para o C4 Lounge (o cartão
  de música oferece o atalho). Esse acesso também mostra **a música tocando** (nome, artista, capa,
  tempo) de qualquer player (Deezer, Spotify, YouTube Music, rádio…) e faz os botões ⏮ ⏯ ⏭
  comandarem o app certo. Com vários abertos, mostra o que está tocando; pausado, continua no
  último que tocou. Nada é guardado nem enviado.
- Permissões: localização (a mesma do velocímetro; a navegação continua com outro app na tela) e,
  opcional, acesso a notificações.
- A busca aceita o endereço do jeito que se escreve no dia a dia ("R. Augusta, 500 - Consolação,
  São Paulo - SP, 01305-000"): tira CEP e UF, escreve "Av."/"R." por extenso e, se não achar,
  tenta versões mais curtas. Se a data da central estiver errada, a busca avisa (sem a data certa
  a conexão segura não abre).
- Lugar que a busca não acha (o mapa aberto não tem todo comércio pequeno): a lista oferece
  **procurar no Waze/Maps**; dá para **segurar o dedo no mapa** no lugar do destino; e, no Google
  Maps ou no Waze, **Compartilhar → Rota no C4 Lounge** (ou colar o link na busca) traz o ponto
  exato para cá.
- Usa a internet só para: blocos do mapa (`tile.openstreetmap.org`), busca
  (`photon.komoot.io`, com `nominatim.openstreetmap.org` de reserva) e rotas
  (`router.project-osrm.org`), serviços gratuitos e sem conta. Não manda nada além do que a busca/rota precisa (o texto buscado e as coordenadas).

## Computador de bordo (OBD2)

Precisa de um adaptador **ELM327** (Bluetooth ou Wi-Fi) na tomada OBD2. No C4 Lounge ela fica embaixo do
painel, do lado do motorista.

- **Tela inicial: consumo médio da viagem** em km/L (número estável), com um gráfico de como a média evoluiu nos
  últimos 20 minutos. O **consumo instantâneo** (que pula a cada acelerada) fica no computador de bordo, com
  gráfico dos últimos 2 minutos; parado, ele mostra o gasto em L/h.
- **Viagem atual**: média, distância, litros, tempo, velocidade média e custo em R$.
  Uma viagem nova começa sozinha quando o carro fica mais de 20 minutos desligado, e a anterior vai para o
  **histórico**, que guarda as últimas 60 viagens e o resumo dos últimos 30 dias.
- **Desde o abastecimento**: média do tanque, litros, custo e custo por km.
- **Sensores**: rotação, temperatura do motor, tensão da bateria, carga do motor, temperatura de admissão
  e % de etanol (se a central do motor informar).
- Continua registrando com outro app na frente (Waze, Spotify…): fica um aviso fixo na barra de notificação.
- **Conecta sozinho toda vez que a central liga**, mesmo que outro app abra na frente da tela inicial:
  o serviço do OBD2 começa no boot (`BOOT_COMPLETED` e o `QUICKBOOT_POWERON` das centrais com "ligar
  rápido") e depois de atualizar o launcher. Centrais que só dormem quando o carro desliga (não reiniciam)
  acordam a busca na hora quando a tela liga, quando o Bluetooth volta e quando a tela inicial aparece,
  sem esperar a pausa entre tentativas. Se o carro ainda estiver desligado, tenta de novo a cada até 15 s.
- **Aguenta falha de leitura**: se uma leitura não vem (adaptador lento, NO DATA), fica o último valor bom
  (rotação, velocidade e consumo por 3 s; temperaturas e bateria por 1 min; tanque e etanol por 3 min), em
  vez de "--" na tela e consumo zero naquele trecho. Se a conexão cai com o motor ligado, tenta de novo em
  2 s e anota a queda em **MAIS → Quedas da conexão** (hora, motivo e em quanto tempo voltou).
- **Acha o adaptador sozinho**: enquanto nenhum adaptador foi escolhido, procura entre os aparelhos
  Bluetooth pareados com nome de OBD2 (OBDII, ELM327, V-LINK, Vgate, iCar, Konnwei, Veepeak…) e nos
  endereços padrão dos adaptadores Wi-Fi (192.168.0.10:35000 e 192.168.1.10:35000). O primeiro que
  responder como ELM327 fica salvo. Sem adaptador, tenta de novo a cada até 60 s.
  Se o adaptador salvo não responder 3 vezes seguidas, procura também os outros adaptadores pareados.
  Se não houver nenhum OBD2 pareado, procura adaptadores por perto (no máximo a cada 2 minutos; precisa da
  Localização permitida no Android 6 ou mais novo) e pareia sozinho com a senha 1234 ou 0000. Também tenta
  aparelhos pareados sem categoria, porque muitos ELM327 baratos não dizem o que são.
  **Celulares, fones, relógios e computadores são ignorados** (pela categoria e pelo nome: iPhone, Galaxy,
  Redmi…), porque algumas centrais não informam a categoria e o iPhone acabava tentado como OBD2. Se um
  celular estiver salvo como adaptador, ele é esquecido e a busca recomeça.
  Também procura **adaptadores Bluetooth 4.0 (BLE)**, os vendidos como "compatíveis com iPhone"
  (Vgate iCar Pro BLE, Vlink BLE, IOS-Vlink…): eles não pareiam, falam por GATT (serviços FFF0/FFE0/18F0).
  Em **CONECTAR**, "Procurar sozinho" esquece o adaptador salvo e procura de novo.
  A leitura do adaptador usa read() bloqueante numa thread própria (em algumas centrais `available()`
  sempre devolve 0 no Bluetooth). Se a busca automática de protocolo (ATSP0) falhar, testa CAN 11/500
  (o do C4 Lounge), os outros CAN e os antigos, e lembra o que funcionou.
  No C4 Lounge automático, **o câmbio (AT6) também responde** à lista de dados suportados (0100). O
  launcher junta as respostas de todas as centrais e sempre pergunta rotação e velocidade; antes, se o
  câmbio respondesse primeiro, parecia que o carro não tinha esses dados ("o carro parou de responder").
  Se o carro responder mas não mandar rotação/velocidade, a conexão fica aberta e o cartão mostra a
  resposta crua do 010C para diagnóstico.
  O cartão de consumo da tela inicial mostra o motivo quando não conecta (ex.: "Bluetooth da central
  desligado", "o carro não respondeu").
  Para desligar: **AJUSTES** → "Conectar e procurar o adaptador sozinho". **DESCONECTAR** para a busca
  até você tocar em **CONECTAR** de novo.

**Códigos de falha (FALHAS):** no computador de bordo, o botão **FALHAS** lê os códigos gravados e pendentes
(modos 03 e 07) de todas as centrais que respondem ao OBD2 (no C4 Lounge: motor e câmbio AT6), com a central de
origem e uma explicação em português. **APAGAR** manda o modo 04 (apaga a luz de injeção); o ideal é com o motor
desligado e a ignição ligada, e só depois do conserto. Códigos P1xxx/P3xxx são próprios da Citroën/PSA: o
launcher diz isso, mas o detalhe só sai em scanner da marca. O botão fica laranja com o número de códigos
quando a luz de injeção está acesa (lido do 0101).
  Junto com os códigos vêm:
  - **Como o carro estava na hora da falha** (quadro congelado, modo 02): rotação, velocidade, temperatura do
    motor, carga, acelerador, correções de mistura, coletor, bateria e temperatura de fora no instante em que o
    código gravou. Com cabeçalhos (CAN) usa só a resposta da central que gravou (o motor antes do câmbio).
  - **Prontidão (testes da injeção)**, do 0101 (bytes B a D): catalisador, sonda lambda, cânister, EGR etc.,
    cada um "pronto" ou "não terminou", juntando as centrais. Mais os km, partidas a frio e horas desde que as
    falhas foram apagadas (PIDs 31, 30, 4E) e quanto rodou com a luz acesa (21, 4D), quando o carro informa.
    Serve para saber se os testes já se refizeram depois de apagar as falhas e para ver, num usado, se as falhas
    foram apagadas há pouco.

**Temperatura de fora:** com o OBD2 conectado, se o carro informa a temperatura externa (PID 46), ela aparece
ao lado da data na tela inicial (nos três visuais) e no cartão **LÁ FORA** do computador de bordo. Carro que não
anuncia o PID 46 no bitmap recebe uma pergunta na conexão (alguns respondem assim mesmo). 0 (−40 °C) e valores
acima de 70 °C são tratados como "sem sensor". Sem a temperatura, nada muda na tela.

**Álcool ou gasolina?** Em **ABASTECI**, o topo mostra qual compensa e o custo por km de cada um, com os preços
salvos e o consumo real do carro (média das viagens com cada combustível, a partir de 30 km). Enquanto um dos
combustíveis não foi medido, ele é estimado pelo outro: o etanol rende ≈ 70% da gasolina (energia de cada um,
corrigida pelas calibrações). Diferença abaixo de 2% = "tanto faz".

**Autonomia:** quantos km ainda dá para rodar, no cartão de velocidade da tela inicial ("OBD2 · autonomia ≈ 320 km")
e no cartão "Desde o abastecimento". Usa o nível do tanque do sensor (PID 2F) se o carro informar; senão, os litros
no último abastecimento (tanque cheio = 60 L; parcial = o que havia + o que entrou) menos o gasto desde então.
Por isso, no C4 (que não manda o nível pelo OBD2), aparece depois de um **ABASTECI** com "Enchi o tanque"
marcado ou de **informar quanto tem no tanque**: toque em "No tanque" ou "Autonomia" no computador de bordo (ou,
no Painel, no quadro "Toque e informe") e escolha Cheio, 3/4, meio, 1/4, reserva, ou digite a autonomia que o
painel do carro mostra. Isso não zera as contas "desde o abastecimento". Abaixo de 80 km aparece o aviso
de **reserva**, com o combustível que compensa, só quando o carro manda o nível do tanque: pela conta do
consumo o aviso disparava sem parar quando um abastecimento não era marcado. A calibração agora só é feita
com o tanque cheio.

**Esqueceu de marcar o abastecimento?** Em **ABASTECI**, toque em **SÓ ZERAR**: o app pergunta quanto tem no
tanque agora e começa a conta "desde o abastecimento" dali, sem calibrar nada (a média da bomba também
recomeça no próximo tanque cheio com km). Se a conta do tanque chegar a zero com o carro andando, a autonomia
mostra "abasteceu? toque aqui", que abre a mesma pergunta.

**Alertas:** com o OBD2 conectado, aparecem em laranja no cartão de consumo e no computador de bordo:
- motor esquentando (≥ 108 °C; some abaixo de 103 °C), **com som**;
- bateria/alternador: abaixo de 12,8 V por 20 s com o motor ligado, ou acima de 15,2 V por 20 s, **com som**
  (adaptador que mede a tensão errado: em Ajustes do computador de bordo → **Tensão da bateria**, digite a
  tensão certa do indicador da central e o launcher desconta a diferença; ou desligue só os **Avisos de tensão**);
- luz de injeção acesa (só na tela);
- rotação acima de 3.500 rpm com o motor frio (abaixo de 55 °C, só na tela).

**Porta aberta (desenho):** a tela inicial mostra o carro visto de cima com a porta aberta em laranja,
piscando como a luz do painel (porta-malas aberto aparece levantado atrás); com tudo fechado, o desenho some.
Sem texto. O OBD2 não informa as portas (no C4 elas passam na rede de conforto, que o módulo CAN da central lê
atrás do rádio). Cada central guarda isso de um jeito, então o launcher descobre na sua: **Visual → Marcador de
porta aberta → COMEÇAR**, com a chave ligada (o motor pode ficar desligado) e as portas fechadas; quando aparecer
"PODE ABRIR", abra e feche a porta do motorista 3 vezes e toque em **PRONTO**. O teste só lê (propriedades do
sistema, ajustes do Android, arquivos do kernel, as tabelas que os apps do CAN deixam outros apps lerem e os
avisos que os apps da central mandam; procura os nomes dentro desses apps), pergunta se a própria tela da central
mostrou a porta e lista o que foi e voltou junto com a porta. Depois de escolher, dá para **ensinar as outras portas** (passageiro, traseiras e porta-malas: abre só
aquela e toca em PRONTO), e o desenho passa a mostrar a porta certa. Valor que não foi ensinado aparece como as
quatro portas abertas (o símbolo de "alguma porta aberta"). Se nada mudar no teste, o relatório mostra o que a
central tem: o botão **ENVIAR** manda esse texto com um toque (com um código curto para achar do outro lado), sem
precisar de foto. O relatório do último teste fica guardado na central (**ÚLTIMO TESTE**), mesmo depois de
desligar o carro.

**Porta pelo aviso da própria central:** tem central (como a do C4 Lounge, com a opção "Desativar porta" desligada
em Ajustes → Original) que desenha a porta aberta sozinha e não passa isso para outros apps. Antes do teste, o
marcador pede para **liberar o launcher em Acessibilidade** (LIBERAR → ligar o launcher na lista → voltar); aí o
teste vê quando o aviso da central aparece na tela e ele entra na lista do que foi e voltou com a porta. O launcher
só olha as janelas dos apps da central (pacote, nomes das partes e se aparecem), nunca textos, e só durante o teste
ou com a tela inicial à vista; não clica em nada. Se as partes do aviso mudam de porta para porta, ensinar as
outras portas faz o desenho mostrar a porta certa. Se o Android desligar a acessibilidade (app "forçado a parar"),
o launcher avisa uma vez e o menu do marcador oferece liberar de novo.

**Botões do computador de bordo:** CONECTAR · **ESPORTIVO** · **MAIS** (histórico, relatório do mês, manutenção,
painel esportivo, resumo da última viagem) · FALHAS · AJUSTES · fechar.

**Resumo da viagem:** depois de andar, quando o motor fica desligado por 5 s (ou o carro para de responder ao tirar
a chave), aparece uma janela na tela inicial e uma notificação: km, tempo, média km/L, litros, custo, custo por km,
velocidade média e máxima e a nota de direção. Some sozinha depois de 1 minuto. Também em **MAIS → Resumo da
última viagem**.

**Nota de direção (0 a 100):** na viagem atual (toque na linha para ver os detalhes), no resumo, no histórico e no
relatório. Começa em 100 e perde pontos por arrancadas fortes (≥ 7,5 km/h por segundo, medido em janelas de 1 s),
freadas fortes (≥ 13 km/h por segundo), tempo acima de 3.200 rpm, tempo parado com o motor ligado (acima de 20% da
viagem) e acima de 120 km/h. Mostra uma dica sobre o que mais pesou. Viagens com menos de 1 km ou 2 minutos não têm nota.

**Relatório do mês (MAIS):** km, litros, média, gasto estimado (litros do OBD2 × preço salvo), o que foi abastecido
em ABASTECI, número de viagens, tempo rodando, nota média e comparação com o mês anterior. Guarda 24 meses e
começa a contar na versão 2.7.

**Manutenção (MAIS):** óleo do motor e filtro, filtros de ar, combustível e cabine, velas, correia dentada, óleo do
câmbio AT6, fluido de freio, arrefecimento e alinhamento, cada um por km e/ou tempo (intervalos sugeridos para uso
severo, todos editáveis). Informe uma vez o **km do painel**: o OBD2 não lê o hodômetro, então o launcher soma o que
o carro roda a partir daí (dá para corrigir quando quiser). Em cada item: **FEITO HOJE** ou km/data da última troca.
O que estiver vencendo aparece em laranja no cartão de consumo (no primeiro minuto depois de conectar e com o OBD2
parado), no botão MAIS e numa notificação, no máximo uma vez por dia.

**Painel esportivo:** botão **ESPORTIVO** no computador de bordo, ou **segure o cartão da velocidade** na tela
inicial. Relógios de rotação (faixa vermelha a partir de 6.200 rpm) e velocidade com marca de pico, temperatura do
motor e bateria, mais carga do motor, pressão do coletor, temperatura de admissão, consumo instantâneo e um
**cronômetro de 0 a 100 km/h**: pare o carro e ele começa sozinho ao sair, parando ao passar de 100 (interpolado
entre as leituras, por isso aproximado; cancela se aliviar). Guarda o melhor tempo. Com o painel aberto, a carga do
motor é lida a cada ciclo e a bateria com mais frequência, e a tela não apaga.

**Avisos falados** (AJUSTES do computador de bordo, ligado por padrão): a central fala os alertas ("Atenção: motor
esquentando: 110 graus…"), o aviso de velocidade, o lembrete de manutenção e o fim da viagem ("Fim da viagem: 23,4
quilômetros, média de 11,2 quilômetros por litro, custo de 13 reais e 15 centavos. Nota de direção 78."). Usa a voz
do Android em português do Brasil e abaixa a música enquanto fala. Se a central não tiver voz em português, os ajustes
mostram onde instalar (Ajustes > Idioma > Saída de texto para voz).

**Aviso de velocidade** (AJUSTES): escolha 60 a 130 km/h. Pela velocidade do OBD2, com 3 km/h de folga: depois de 2 s
acima, bipe (e voz, se ligada), repetido a cada minuto enquanto continuar acima; a velocidade fica vermelha na tela
inicial. Só desarma abaixo do limite − 3 km/h.

**Brilho à noite** (tela inicial → Visual): 10, 20, 35 ou 50%. Quando o sol se põe (calculado pela última posição do
GPS; sem GPS, Brasília), baixa o brilho da central; quando nasce, devolve o brilho do dia. Só mexe nas viradas, então
um ajuste manual no meio da noite vale até amanhecer. Precisa da permissão "Modificar configurações do sistema"
(o launcher abre a tela). Ao escolher, mostra por 4 s como fica. Algumas centrais controlam a luz da tela pelo fio
da lanterna e podem ignorar o brilho do Android.

**Primeiro uso:** pareie o adaptador nos ajustes de Bluetooth da central (senha `1234` ou `0000`) e volte
para a tela inicial: o launcher acha e conecta sozinho. Se ele tiver um nome diferente, toque no cartão de
consumo → **CONECTAR** → escolha o adaptador. Em **AJUSTES**, confira o combustível, o motor (o Tendance
2014 é o 2.0 16V Flex) e os preços.

**Como o consumo é calculado:** o 2.0 Flex não tem sensor de fluxo de ar (MAF). Então o app estima o ar
admitido pela pressão do coletor (MAP), rotação e temperatura de admissão. Com isso e a proporção
ar/combustível da gasolina (E27) ou do etanol, chega aos litros por hora. Também considera as correções de
mistura da central (*fuel trim*) e zera o consumo no corte de combustível do freio-motor.
É uma **estimativa**: espere uns 10–15% de erro antes de calibrar.

**Calibração (recomendado):** a cada abastecimento, toque em **ABASTECI**, escolha o combustível e, se
encheu o tanque até o automático, informe os litros da bomba. O app compara com o que estimou e corrige
a conta. Gasolina e etanol têm calibração separada. Depois de 2 ou 3 tanques cheios, o número fica bem
próximo do real.

**Limitações conhecidas:**
- Algumas centrais chinesas usam o Bluetooth só para o telefone e não deixam outros apps usarem.
  Se o adaptador não aparecer na lista, use um **ELM327 Wi-Fi** (endereço padrão `192.168.0.10:35000`).
  Com ele a central fica sem internet enquanto conectada à rede do adaptador.
- Adaptadores "v2.1" muito baratos às vezes não respondem a todos os comandos. Os "v1.5" costumam ir melhor.

## Tela de inicialização (boot)

A pasta [`boot/`](boot/) tem duas telas de inicialização no visual do launcher:

- **Mostrador** (`preview.mp4` / `preview.gif` / `quadros.png`): o mostrador acende, o ponteiro varre até
  o fim e volta (como o painel do C4 Lounge faz ao ligar) e o nome aparece.
- **Citroën** (arquivos com `-citroen`): a logo da Citroën surge prateada, um reflexo de luz passa pelos
  chevrons e "C4 LOUNGE" aparece embaixo. Usa a logo dos chevrons com o nome CITROËN
  (`boot/assets/citroen-logo-original.jpg`, convertida para `citroen-logo.png`). A logo nova da marca
  (com o oval, de 2022) ficou guardada em `citroen-logo-2022.png`: para usá-la, copie por cima de
  `citroen-logo.png`. Qualquer imagem branca com fundo transparente serve. Depois rode
  `python3 boot/make_boot.py --estilo citroen`.
  A logo é marca registrada da Citroën: use só na central do próprio carro.

| Arquivo | Para quê |
|---|---|
| `logo-1280x720[-citroen].png` / `.jpg` / `.bmp` | Logo parado, para centrais que deixam trocar o logo de inicialização |
| `bootanimation[-citroen].zip` | Animação de boot do Android (precisa de root). Ao instalar, o nome no aparelho tem que ser `bootanimation.zip` |
| `preview[-citroen].mp4` / `.gif`, `quadros[-citroen].png` | Só para ver como fica |

**Existem duas telas na inicialização**, e cada central troca de um jeito:

1. **Logo de boot** (a primeira imagem, parada). Muitas vezes é ele que mostra o "Powered by Android".
   Em várias centrais dá para trocar sem root: *Configurações → Configurações de fábrica*
   (pede uma senha, que varia de modelo e costuma estar no manual ou com quem vendeu) → **Logo** →
   opção de logo personalizado / do pendrive → escolha um dos arquivos `logo-1280x720`.
   Algumas pedem PNG, outras BMP ou JPG, e algumas pedem um nome de arquivo específico na raiz do
   pendrive: confira no manual. Se o menu de fábrica não tiver opção de logo, este logo só muda
   gravando a partição de boot com a ferramenta do fabricante. **Não faça isso sem a ferramenta
   e o arquivo certos do seu modelo: dá para travar a central.**
2. **Animação de boot** (roda enquanto o Android carrega). Para trocar precisa de **root**.
   Faça backup da original antes:

   ```sh
   adb push boot/bootanimation.zip /sdcard/
   adb shell
   su
   ls /system/media /product/media /oem/media 2>/dev/null   # descubra onde fica a bootanimation.zip
   mount -o rw,remount /system                               # (ou a partição onde ela estiver)
   cp /system/media/bootanimation.zip /sdcard/bootanimation-original.zip
   cp /sdcard/bootanimation.zip /system/media/bootanimation.zip   # versão Citroën: renomeie antes para bootanimation.zip
   chmod 644 /system/media/bootanimation.zip
   reboot
   ```

Para outra cor ou resolução, gere de novo (precisa do Pillow; o vídeo precisa do ffmpeg):

```sh
python3 boot/make_boot.py --cor FFB13B                    # âmbar
python3 boot/make_boot.py --largura 1024 --altura 600     # tela 1024x600
```

## Instalar na central

1. Copie `dist/c4-lounge-launcher.apk` para um pendrive e abra pelo gerenciador de arquivos da central
   (ou instale via `adb install dist/c4-lounge-launcher.apk`).
2. Se pedir, permita "instalar apps de fontes desconhecidas".
3. Aperte o botão **Home** e escolha **C4 Lounge Launcher** → **Sempre**.
   Se a central não perguntar: *Configurações → Apps → Apps padrão → Tela inicial*.
4. Na primeira abertura, permita a **localização** para o velocímetro funcionar.

Para voltar ao launcher original da central, troque de novo em *Apps padrão → Tela inicial*.

## Compilar

Não precisa de Android Studio. No Ubuntu/Debian:

```sh
sudo apt-get install -y aapt dalvik-exchange zipalign apksigner android-sdk-platform-23 openjdk-17-jdk
./build.sh
```

Isso gera `dist/c4-lounge-launcher.apk`. Na primeira vez o script cria a chave de assinatura em
`keystore/c4launcher.jks` (fora do git). **Guarde esse arquivo**: o Android só instala uma atualização por cima
se ela for assinada com a mesma chave. Com outra chave, é preciso desinstalar a versão antiga antes.

O código é compilado contra a API 23, mas o manifesto usa a tabela de recursos da API 29 (para o
`foregroundServiceType` da navegação). Se `android-29` não estiver no SDK, o script baixa o
`android.jar` dela uma vez para `.cache/` e confere o hash.

Para trocar o ícone, edite e rode `python3 tools/make_icon.py` (precisa do Pillow).

### Testar o OBD2 sem carro

`test/run_tests.sh` sobe um ELM327 simulado (`test/mock_elm327.py`) que imita o C4 Lounge 2.0 Flex
(sem MAF, com MAP, acelerando, em cruzeiro e no freio-motor). Ele roda o mesmo código de protocolo e
cálculo do app e confere os resultados.

O simulador também serve para testar o app de verdade: rode `python3 test/mock_elm327.py` num PC na mesma
rede da central e, em AJUSTES → Adaptador → Wi-Fi, informe `IP-do-PC:35000`.

## Estrutura

```
app/AndroidManifest.xml      manifesto (categoria HOME = vira tela inicial)
app/src/.../MainActivity     tela inicial: relógio, velocidade/consumo, mídia, atalhos
app/src/.../ObdActivity      computador de bordo: consumo, viagem, tanque, sensores, histórico
app/src/.../ObdService       serviço que mantém a conexão OBD2 e registra as viagens
app/src/.../ObdEngine, Elm   protocolo ELM327/OBD2 (Java puro, testado em test/)
app/src/.../Fuel, Accum      cálculo de consumo e acumuladores (Java puro)
app/src/.../TripStore        viagem, tanque, histórico, meses e km total salvos no aparelho
app/src/.../GaugeActivity    painel esportivo (GaugeView: relógios desenhados em código)
app/src/.../Eco, Sprint      nota de direção e cronômetro 0–100 (Java puro, testados)
app/src/.../Months, Maint    relatório do mês e lembretes de manutenção (Java puro, testados)
app/src/.../Voice, Speech    avisos falados (voz do Android; Speech converte o texto, testado)
app/src/.../SpeedWarn, Sun   aviso de velocidade e nascer/pôr do sol (Java puro, testados)
app/src/.../NightLight       brilho à noite
app/src/.../PanelHome        visual Painel (cartões do mapa, carro, música e barra de apps)
app/src/.../MapView, Tiles   mapa do OpenStreetMap: desenho, gestos, cache dos blocos
app/src/.../Nav, Route, Geo  navegação curva a curva e rotas do OSRM (Java puro, testados)
app/src/.../Places, Json     busca (Photon e Nominatim), limpeza do endereço e leitor de JSON (Java puro, testados)
app/src/.../NavService       navegação em primeiro plano: GPS, voz, recálculo
app/src/.../NavClient        chamadas ao Photon, ao Nominatim e ao OSRM
app/src/.../Links, Share…    lugar vindo de link/compartilhar do Maps e do Waze (Links é Java puro)
app/src/.../NavNotifications instrução do Waze/Maps e música (acesso a notificações; MediaWatch,
                             MediaPick escolhe o player)
app/src/.../AppsActivity     lista de apps e seletor de app para os atalhos
app/src/.../Slots            regras de cada atalho (pacotes conhecidos e palavras-chave)
app/src/.../Glyph            ícones desenhados em código
app/src/.../Ui, Backdrop     cores, fontes e fundo
app/assets/fonts/            Saira Semi Condensed (SIL Open Font License 1.1)
```

Para adicionar o app de rádio ou câmera de uma central específica, coloque o nome do pacote dele na lista
`packages` do atalho em `Slots.java`. Dá para descobrir o pacote com
`adb shell pm list packages`.

# C4 Lounge Launcher

Launcher (tela inicial) Android para centrais multimídia instaladas no **Citroën C4 Lounge Tendance 2014**,
pensado para tela **1280×720** na horizontal. Também se adapta a 1024×600 e outras resoluções.

![Prévia do layout](preview.png)

> A imagem acima é uma prévia do layout em HTML, feita com as mesmas medidas, cores e fonte do app.
> Não é uma captura do app rodando.

## O que tem

- **Relógio grande e data em português**. Tocar no relógio abre o app de alarmes.
- **Velocímetro digital pelo GPS** da central, em km/h, com aviso de sinal ("Procurando satélites", "GPS desligado").
- **Controles de mídia** (anterior / tocar-pausar / próxima) que funcionam com o player que estiver tocando
  (Spotify, YouTube Music, rádio, Bluetooth…).
- **8 atalhos grandes**: Navegação, Waze, Música, Rádio, Telefone, YouTube, Câmera de ré e Ajustes.
  - Cada atalho acha o app sozinho: primeiro pelos pacotes conhecidos, depois pelo nome do app
    (ex.: qualquer app da central chamado "Rádio", "FM", "Bluetooth", "AVIN", "Câmera"…).
  - **Toque longo** num atalho para escolher outro app. No seletor, "PADRÃO" volta à escolha automática.
- **Todos os apps**: lista em ordem alfabética. Toque longo num app abre as informações dele (para desinstalar, por exemplo).
- **Cor de destaque** trocável com um toque (Azul, Branco, Âmbar, Vermelho, Verde), para combinar com a
  iluminação do painel do carro.
- Funciona do **Android 4.4 ao Android 14**. Sem internet, sem anúncios, sem coleta de dados.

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

Para trocar o ícone, edite e rode `python3 tools/make_icon.py` (precisa do Pillow).

## Estrutura

```
app/AndroidManifest.xml      manifesto (categoria HOME = vira tela inicial)
app/src/.../MainActivity     tela inicial: relógio, velocímetro, mídia, atalhos
app/src/.../AppsActivity     lista de apps e seletor de app para os atalhos
app/src/.../Slots            regras de cada atalho (pacotes conhecidos e palavras-chave)
app/src/.../Glyph            ícones desenhados em código
app/src/.../Ui, Backdrop     cores, fontes e fundo
app/assets/fonts/            Saira Semi Condensed (SIL Open Font License 1.1)
```

Para adicionar o app de rádio ou câmera de uma central específica, coloque o nome do pacote dele na lista
`packages` do atalho em `Slots.java`. Dá para descobrir o pacote com
`adb shell pm list packages`.

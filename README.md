# Love Your Song — Android

Versão Android do **Love Your Song** (app de desktop em Python), feita em **Kotlin 2.5.0** com **Jetpack Compose (Material 3)**. Interface em português do Brasil, tema noturno azul-marinho com creme, dourado e menta, 100% offline (o APK nem pede permissão de internet).

- Requisitos: **Android 8.0 (API 26)** ou superior
- Linguagem: Kotlin 2.5.0 · AGP 9.5.3 · Gradle 9.9.4 · Compose BOM 2026.09.00 · Media3 1.11.2
- `compileSdk` / `targetSdk` 37 · Java/JVM 17

## Recursos portados do app de desktop

- **Biblioteca**: varredura de pastas com metadados (título, artista, álbum, faixa, duração, formato, taxa de amostra, bits), capa embutida → capa da pasta → arte gerada.
- **Busca e filtros**: busca por título, artista ou álbum (tokens com E lógico, ignorando acentos e caixa); filtros Tudo, Favoritas, Com letra e Sem letra, com contagens; alternância entre lista de faixas e grade de álbuns.
- **Álbuns**: agrupamento por álbum/artista, grade responsiva, página do álbum com capa, total de músicas/duração e "Tocar álbum".
- **Favoritas**: marcação pelo coração na lista, no player e nas opções da faixa; página própria.
- **Pastas e playlists**: adicionar/remover pastas; criar, renomear, excluir playlists; adicionar músicas, remover, mover para cima/baixo; músicas ausentes são ignoradas com aviso e contadas no cabeçalho.
- **Reprodução** (ExoPlayer/Media3): fila própria com aleatório, repetir (desligado / uma / todas), próximo manual ignora "repetir uma", anterior reinicia se passou de 3 s, ao terminar sem repetir pausa no início da última faixa; tocar após o fim volta ao início; mudo só na sessão; volume > 0 desativa o mudo.
- **Player**: barra fixa no rodapé em telas largas (capa, favorito, controles, progresso com tempos, arrastar para buscar, volume, botão Letra); em telas compactas, mini player com progresso + tela "Tocando agora" em tela cheia.
- **Letras**: `.lrc` lateral (mesmo nome da música), letra associada manualmente (`.lrc`), `[offset]` do arquivo e ajuste manual de −0,1 s / +0,1 s / zerar; letra sincronizada com verso ativo em dourado, brilho, karaokê por palavra quando há tempos por palavra, sublinhado de progresso, introdução pulsante, toque no verso para buscar, rolagem automática que pausa por 3,6 s ao rolar manualmente; letra simples (texto corrido).
- **Ações por faixa**: tocar, adicionar à playlist, favoritar, mover/remover na playlist, copiar local do arquivo, compartilhar, informações da música.
- **Abrir com**: recebe áudio de outros apps (gerenciador de arquivos, downloads, etc.) e toca na hora; se for uma cópia de música da biblioteca, aproveita a versão da biblioteca com capa e letra.
- **Reprodução em segundo plano**: `MediaSessionService` com notificação, controles na tela de bloqueio/fones e foco de áudio; permissão de notificação pedida na primeira reprodução no Android 13+.
- **Modo handsfree (tela sempre ativa)**: botão no cabeçalho de todas as telas (ícone de sol no celular; pílula "Handsfree" em telas largas) que mantém a tela acesa enquanto o app está em primeiro plano, com ou sem música tocando, com ou sem letra, em qualquer tela do app. A preferência fica salva.
- **Persistência**: favoritas, playlists, pastas, cache de metadados, letras por música, ajustes de letra, última faixa, volume, aleatório/repetir, modo handsfree, filtro, busca e navegação (em `filesDir/store.json`).

## Adaptações para Android

- **Pastas via SAF**: as pastas são escolhidas pelo seletor do sistema (Storage Access Framework) em vez de digitadas; o app mantém a permissão persistente de leitura e identifica a pasta por uma chave estável (`content:<autoridade>/<documento>`). Também aceita caminhos comuns quando fornecidos.
- **Letras e capas**: `.lrc` ao lado do áudio e capas da pasta (`cover.jpg`, `folder.png`, etc.) são descobertas na varredura; letras podem ser associadas manualmente a qualquer momento.
- **Metadados**: lidos pelo `MediaMetadataRetriever` do Android (o Mutagen do desktop não existe aqui). Taxa de amostra e bits ficam disponíveis apenas a partir do Android 12 (API 31); em versões anteriores o formato mostra só o codec.
- **WMA/outros formatos**: os arquivos são listados, mas o ExoPlayer pode não tocar WMA e alguns codecs menos comuns — MP3, FLAC, WAV, OGG/Opus, M4A/AAC funcionam.
- **Layout responsivo**: telas largas (≥ 840 dp: tablets, dobráveis abertos e desktop) usam barra lateral + conteúdo + barra do player, como no app de desktop; telas compactas usam gaveta de navegação, mini player, navegação inferior (Biblioteca, Álbuns, Favoritas, Pastas) e o player em tela cheia com o botão voltar.
- **Ícones e marca**: ícones vetoriais próprios em Compose (sem dependência de biblioteca de ícones) e logotipo desenhado em Canvas, reproduzindo a marca do app original.
- **Tela sempre ativa (handsfree)**: usa `FLAG_KEEP_SCREEN_ON` apenas na janela da Activity e só enquanto ela está em primeiro plano (`RESUMED`). Ao sair do app (outro app, tela inicial, tela bloqueada), a flag é removida e o comportamento normal do celular volta na hora; nenhuma configuração do sistema é alterada.
- **Sem internet**: nenhuma permissão de rede; todo o processamento é local.
- **Compose BOM 2026.09.00**: versão escolhida porque o SDK disponível tem a plataforma `android-37.0` (a BOM 2026.12.00 exige compileSdk 37.1+).

## Estrutura

```
app/src/main/java/com/loveyoursong/app/
  core/      núcleo fiel ao Python: LRC, fila, álbuns, armazenamento, filtros, utilitários
  data/      varredura SAF, metadados, letras, capas (embutida/pasta/gerada)
  playback/  PlaybackEngine (ExoPlayer), PlaybackService (MediaSessionService)
  ui/        tema, ícones vetoriais, logo e telas Compose
  AppController.kt  controlador central (estado, navegação, ações)
  MainActivity.kt   Activity única edge-to-edge, "Abrir com", sessão de mídia
app/src/test/  testes unitários JVM (núcleo e ícones)
```

## Build e testes

Pré-requisitos: JDK 17+ (o projeto foi compilado com JDK 24), Android SDK com plataforma 37 e build-tools 36.0.0, e `ANDROID_HOME` apontando para o SDK (ou `local.properties` com `sdk.dir`).

```powershell
# No PowerShell, se o JDK padrão não estiver acessível:
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-24'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"

.\gradlew.bat testDebugUnitTest     # testes unitários
.\gradlew.bat assembleDebug          # gera o APK de depuração
.\gradlew.bat lintDebug              # análise estática
```

## APK e instalação

- APK de depuração: `app\build\outputs\apk\debug\app-debug.apk` (assinado com a chave de debug; não precisa de Google Play).
- Instalar em aparelho com depuração USB ativada: `adb install -r app\build\outputs\apk\debug\app-debug.apk`
- Ou copiar o APK para o aparelho e abrir; será preciso permitir "instalar apps desconhecidos" para o gerenciador de arquivos.

## Roteiro rápido de teste

1. Abra o app e toque em **Adicionar pasta** (ou use o `+` em PASTAS na gaveta/barra lateral) e escolha uma pasta com músicas e, se tiver, arquivos `.lrc` e `cover.jpg`.
2. Confira Biblioteca (busca, filtros Tudo/Favoritas/Com letra/Sem letra, contagens) e a visão de Álbuns (grade → página do álbum → Tocar álbum).
3. Toque numa música: no celular, o mini player aparece acima da navegação inferior; toque nele para abrir **Tocando agora**. No tablet/desktop, use a barra do player e o botão **Letra**.
4. Com uma letra `.lrc` sincronizada: veja o verso ativo, o sublinhado de progresso e a introdução pulsante; role a letra manualmente (a rolagem automática pausa e volta após ~3,6 s), toque num verso para buscar, teste −/+ 0,1 s e Zerar.
5. Teste **Associar letra .lrc** e **Remover** (ícone de lixeira na letra personalizada).
6. **Modo handsfree**: toque no ícone de sol no cabeçalho (ou na pílula "Handsfree" em tela larga) em qualquer tela; o aviso confirma a ativação. Deixe o celular parado (inclusive numa música sem letra ou na Biblioteca) e confirme que a tela não apaga. Saia do app, aguarde o tempo normal de tela e confirme que o celular apaga como sempre; reabra o app e veja que o modo continua ativo.
7. No menu ⋯ de uma música: adicionar a uma playlist, criar playlist nova já com a música, copiar local, compartilhar, informações.
8. Na página de playlist: Tocar, mover para cima/baixo, remover; renomear e excluir.
9. Teste o mini player com a tela bloqueada/outro app aberto: notificação com anterior/tocar/próxima.
10. Compartilhe um áudio de outro app usando **Abrir com → Love Your Song**.
11. Feche e reabra o app: biblioteca, favoritas, playlists, última faixa (pausada), modo handsfree e filtros devem voltar.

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
- **Reprodução** (ExoPlayer/Media3): fila própria com aleatório, repetir (desligado / uma / todas), próximo manual ignora "repetir uma", anterior reinicia se passou de 3 s, ao terminar sem repetir pausa no início da última faixa; tocar após o fim volta ao início; mudo só na sessão; volume > 0 desativa o mudo. Pausa e retomada com fade curto; velocidade de 0,5× a 2,0×; pular silêncio; loop A–B; timer para dormir.
- **Player**: barra fixa no rodapé em telas largas (capa, favorito, controles, progresso com tempos, arrastar para buscar, volume, botão Letra); em telas compactas, mini player com progresso + tela "Tocando agora" em tela cheia.
- **Letras**: `.lrc` lateral (mesmo nome da música), letra associada manualmente (`.lrc`), `[offset]` do arquivo e ajuste manual de −0,1 s / +0,1 s / zerar; letra sincronizada com verso ativo em dourado, brilho, karaokê por palavra quando há tempos por palavra, sublinhado de progresso, introdução pulsante, toque no verso para buscar, rolagem automática que pausa por 3,6 s ao rolar manualmente; letra simples (texto corrido).
- **Ações por faixa**: tocar, adicionar à playlist, favoritar, mover/remover na playlist, copiar local do arquivo, compartilhar, informações da música.
- **Abrir com**: recebe áudio de outros apps (gerenciador de arquivos, downloads, etc.) e toca na hora; se for uma cópia de música da biblioteca, aproveita a versão da biblioteca com capa e letra.
- **Reprodução em segundo plano**: `MediaSessionService` com notificação, controles na tela de bloqueio/fones e foco de áudio; permissão de notificação pedida na primeira reprodução no Android 13+.
- **Modo handsfree (tela sempre ativa)**: botão no cabeçalho de todas as telas (ícone de sol no celular; pílula "Handsfree" em telas largas) que mantém a tela acesa enquanto o app está em primeiro plano, com ou sem música tocando, com ou sem letra, em qualquer tela do app. A preferência fica salva.
- **Persistência**: favoritas, playlists, pastas, cache de metadados, letras por música, ajustes de letra, última faixa, volume, aleatório/repetir, modo handsfree, filtro, busca, navegação, ordenação, velocidade, pular silêncio, equalizador, ReplayGain, histórico de tocadas e mais tocadas (em `filesDir/store.json`).

## Recursos exclusivos do Android

- **Modo palco**: botão de expandir no cabeçalho da letra abre a letra em tela cheia, com fonte maior, escondendo capa e controles; saia pelo botão superior ou pelo Voltar do sistema.
- **Timer para dormir**: relógio nos cabeçalhos do player (e no modo palco) com 5, 10, 15, 30, 45 ou 60 min, "pausar no fim desta faixa" ou desligar. O volume cai suavemente antes de pausar; o timer de tempo usa relógio monotônico e o estado aparece no ícone.
- **Fila visível e editável**: tela cheia "Fila de reprodução" (ícone de lista no topo do player compacto ou pílula "Fila (N)" no player largo). Toque numa faixa para tocar agora, no X para remover (a atual não sai), e arraste pelo ícone de pontinhos para reordenar. "Tocar em seguida" está nas ações da faixa, na barra de seleção e nas ações rápidas do player.
- **Ações na notificação**: botões **Favoritar** e **Handsfree** na notificação de mídia (além de anterior/tocar/próxima), usando comandos personalizados da MediaSession.
- **Compartilhar letra como imagem**: gera um cartão 1080×1350 com capa, título, artista, trecho atual da letra e a marca, e abre o seletor de compartilhamento (o arquivo fica em cache e é exposto por FileProvider).
- **Ferramentas de áudio** (diálogo "Áudio", ícone de ondas no player): velocidade (0,5× a 2,0×), loop A–B (marcar A, marcar B com pelo menos 0,5 s, desligar; some ao trocar de faixa), equalizador com os presets do aparelho, ReplayGain e pular silêncio.
- **ReplayGain**: lê etiquetas `replaygain_track_gain`/`replaygain_album_gain` (ID3/FLAC/Vorbis/MP4/OGG) no início do arquivo e só atenua (ganhos positivos ficam em 0 dB); o resultado fica em cache por faixa.
- **Ordenação da biblioteca**: botão de ordenar em Biblioteca, Pasta e Favoritas: título A–Z/Z–A, artista A–Z/Z–A, álbum A–Z/Z–A, duração maior/menor, arquivo mais recente.
- **Recentes e Mais tocadas**: novas telas na navegação; recentes guarda as últimas 80 músicas ouvidas (mais nova primeiro) e mais tocadas ordena pelo contador de reproduções.
- **Seleção múltipla**: toque longo numa música entra no modo de seleção; toque em outras para marcar/desmarcar; barra com "Favoritar", "Tocar em seguida", "Adicionar à playlist" (inclusive criar playlist já com as selecionadas) e limpar/cancelar.
- **Reordenar playlist arrastando**: na página da playlist, arraste pelo ícone de pontinhos para mover a faixa; o botão de mover para cima/baixo no menu continua funcionando.
- **Abrir com `.lrc`**: o app aparece como opção para arquivos `.lrc`; associa a letra à música de mesmo nome da biblioteca ou à música atual, guarda a permissão de leitura e atualiza a tela na hora.
- **Backup**: exportar gera um JSON (sem cache de varredura nem última faixa) e abre o compartilhamento; importar lê um JSON pelo seletor de arquivos, restaura favoritas, playlists, pastas, letras, ajustes, histórico e preserva o cache de varredura local. Botões de baixar/subir no rodapé da barra lateral/gaveta.
- **Letras embutidas**: quando não há `.lrc` manual/lateral, o app procura letra nas etiquetas do áudio sob demanda (ID3 USLT/SYLT em MP3; `LYRICS`/`UNSYNCEDLYRICS` em FLAC/Vorbis; `©lyr` em MP4/M4A; heurística em OGG/OPUS). Letras com timestamps viram sincronizadas automaticamente.
- **Atalhos do launcher e bloco rápido**: toque longo no ícone do app mostra Aleatório, Favoritas e Tocando agora; o bloco rápido "Handsfree" na gaveta de configurações rápidas liga/desliga o modo tela sempre ativa.
- **Widgets**: widget compacto 4×1 (capa, título/artista, tocar/pausar) e médio 4×2 (capa, textos, anterior/tocar/próxima), atualizados ao trocar faixa ou estado de reprodução; tocar no widget abre o player.
- **Abrir com vários áudios**: aceita `ACTION_SEND` e `ACTION_SEND_MULTIPLE` (áudio); até 60 arquivos entram na fila na ordem recebida, preferindo a versão da biblioteca quando houver a mesma música, e o player abre tocando o primeiro.

## Adaptações para Android

- **Pastas via SAF**: as pastas são escolhidas pelo seletor do sistema (Storage Access Framework) em vez de digitadas; o app mantém a permissão persistente de leitura e identifica a pasta por uma chave estável (`content:<autoridade>/<documento>`). Também aceita caminhos comuns quando fornecidos.
- **Letras e capas**: `.lrc` ao lado do áudio e capas da pasta (`cover.jpg`, `folder.png`, etc.) são descobertas na varredura; letras podem ser associadas manualmente a qualquer momento.
- **Metadados**: lidos pelo `MediaMetadataRetriever` do Android (o Mutagen do desktop não existe aqui). Taxa de amostra e bits ficam disponíveis apenas a partir do Android 12 (API 31); em versões anteriores o formato mostra só o codec.
- **WMA/outros formatos**: os arquivos são listados, mas o ExoPlayer pode não tocar WMA e alguns codecs menos comuns — MP3, FLAC, WAV, OGG/Opus, M4A/AAC funcionam.
- **Layout responsivo**: telas largas (≥ 840 dp: tablets, dobráveis abertos e desktop) usam barra lateral + conteúdo + barra do player, como no app de desktop; telas compactas usam gaveta de navegação, mini player, navegação inferior (Biblioteca, Álbuns, Favoritas, Pastas) e o player em tela cheia com o botão voltar.
- **Ícones e marca**: ícones vetoriais próprios em Compose (sem dependência de biblioteca de ícones) e logotipo desenhado em Canvas, reproduzindo a marca do app original.
- **Tela sempre ativa (handsfree)**: usa `FLAG_KEEP_SCREEN_ON` apenas na janela da Activity e só enquanto ela está em primeiro plano (`RESUMED`). Ao sair do app (outro app, tela inicial, tela bloqueada), a flag é removida e o comportamento normal do celular volta na hora; nenhuma configuração do sistema é alterada. O bloco rápido e a ação na notificação usam o mesmo estado salvo.
- **Fade**: a pausa/retomada e o timer usam fade de volume no próprio ExoPlayer (não é um crossfade entre duas faixas simultâneas).
- **Equalizador**: usa `android.media.audiofx.Equalizer` com os presets do fabricante; se o aparelho não suportar ou a sessão de áudio ainda não existir, o app avisa e segue sem o efeito. A permissão `MODIFY_AUDIO_SETTINGS` é usada só para isso.
- **ReplayGain**: leitura heurística das etiquetas no começo do arquivo (até 900 KB); o ganho só atenua, nunca amplifica acima do volume original. A etiqueta de faixa tem prioridade sobre a de álbum.
- **Letras embutidas**: carregadas sob demanda ao tocar a música (não na varredura), então a tela Biblioteca/Com letra não conta músicas que só têm letra nas etiquetas; a leitura cobre MP3/ID3, FLAC/Vorbis, MP4/M4A e uma heurística para OGG/OPUS.
- **Notificação/widgets/atalhos**: os botões extras da notificação e os widgets dependem do launcher/Android aceitarem comandos personalizados da MediaSession; o widget médio usa 4×2 e o compacto 4×1. O bloco rápido Handsfree só aparece se o aparelho oferecer blocos rápidos personalizados.
- **Sem internet**: nenhuma permissão de rede; todo o processamento é local.
- **Compose BOM 2026.09.00**: versão escolhida porque o SDK disponível tem a plataforma `android-37.0` (a BOM 2026.12.00 exige compileSdk 37.1+).

## Estrutura

```
app/src/main/java/com/loveyoursong/app/
  core/      núcleo fiel ao Python: LRC, fila, álbuns, armazenamento, filtros, utilitários
  data/      varredura SAF, metadados, letras, capas (embutida/pasta/gerada)
  playback/  PlaybackEngine (ExoPlayer), PlaybackService (MediaSessionService), EqualizerController
  system/    PlayerWidgets (widgets 4×1/4×2) e HandsfreeTileService (bloco rápido)
  ui/        tema, ícones vetoriais, logo, telas Compose, LyricPoster, QueueSheet, AudioToolsDialog
  AppController.kt  controlador central (estado, navegação, ações, backup, letras embutidas)
  MainActivity.kt   Activity única edge-to-edge, "Abrir com" (áudio/.lrc/vários), atalhos
app/src/main/res/xml/  file_paths.xml, shortcuts.xml, widget_small_info.xml, widget_medium_info.xml
app/src/test/  testes unitários JVM (núcleo, letras embutidas, ReplayGain, ordenação, fila, backup e ícones)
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
10. Compartilhe um áudio de outro app usando **Abrir com → Love Your Song**; depois selecione vários áudios no gerenciador e compartilhe com o app para testar a fila múltipla.
11. Feche e reabra o app: biblioteca, favoritas, playlists, última faixa (pausada), modo handsfree, filtros, ordenação e ajustes de áudio devem voltar.
12. **Modo palco**: abra Tocando agora com uma letra e toque no ícone de expandir no topo da letra; confirme fonte maior, capa/controles escondidos e saída pelo botão ou Voltar.
13. **Timer para dormir**: escolha 5 min (ou "pausar no fim desta faixa"); confirme o volume caindo antes de pausar e o aviso; reabra o diálogo e desligue o timer para testar o cancelamento.
14. **Fila**: abra "Fila", toque numa faixa para ir direto a ela, remova uma faixa que não seja a atual e arraste pelo ícone de pontinhos para reordenar; teste "Tocar em seguida" no menu ⋯ e nas ações do player.
15. **Notificação**: com a música tocando, puxe a notificação e teste os botões Favoritar e Handsfree; confirme que o coração na lista/player acompanha.
16. **Compartilhar letra**: com uma letra na tela, toque em "Compartilhar letra" e confirme o cartão 1080×1350 gerado no seletor.
17. **Áudio**: toque em "Áudio" e teste velocidade (ex.: 1,5×), loop A–B (marque A, avance, marque B, veja voltar ao A e desligue), equalizador (presets do aparelho), ReplayGain e pular silêncio; troque de faixa e confirme que o loop A–B foi limpo e os outros ajustes continuam.
18. **Ordenação**: abra o ícone de ordenar no cabeçalho e troque entre título, artista, álbum, duração e mais recente; confirme que a ordem persiste ao reabrir.
19. **Recentes / Mais tocadas**: ouça algumas músicas e confira as duas telas na barra lateral/gaveta; a mais recente deve ficar no topo de Recentes e a mais ouvida no topo de Mais tocadas.
20. **Seleção múltipla**: toque longo numa música, marque outras, teste Favoritar, Tocar em seguida e Adicionar à playlist (inclusive "Nova playlist").
21. **Playlist**: arraste uma faixa pelo ícone de pontinhos na página da playlist para reordenar.
22. **Abrir com .lrc**: no gerenciador de arquivos, abra um `.lrc` com o Love Your Song; ele deve associar à música de mesmo nome (ou à atual) e mostrar a letra.
23. **Backup**: no rodapé da barra lateral/gaveta, exporte o backup e salve o JSON; depois importe-o (de preferência após mudar favoritas/playlists) e confirme a restauração.
24. **Letras embutidas**: toque um MP3/FLAC/M4A sem `.lrc` na pasta, mas com letra nas etiquetas; a letra deve aparecer após alguns instantes.
25. **Atalhos, bloco rápido e widgets**: toque longo no ícone do app e teste Aleatório/Favoritas/Tocando agora; adicione o bloco rápido Handsfree às configurações rápidas; adicione os widgets 4×1 e 4×2 à tela inicial e teste play/pausa, próxima/anterior e abertura do player.

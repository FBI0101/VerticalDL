# VerticalDL

App Android (Kotlin) que baixa um vídeo e já gera a versão 9:16:
- fundo das laterais: preto, branco ou desfocado
- zoom (vídeo inteiro ↔ preencher), posição horizontal e vertical
- prévia ao vivo + frames de início/meio/fim
- "Sem layout" salva o vídeo original
- aparece no menu **Compartilhar** do YouTube/TikTok/Instagram
- permite escolher entre baixar/editar o vídeo inteiro ou dividi-lo em clipes de 30s, 50s ou duração personalizada (5–600s)
- mantém os clipes em **Minha biblioteca**, com ações para assistir ou abrir no editor
- permite reproduzir vídeos e clipes no app
- salva em Galeria › Movies/VerticalDL
- atualiza o yt-dlp sozinho ao abrir

Requer Android 10+.

## Versões das bibliotecas
- `youtubedl-android` e FFmpeg: 0.18.1 (versão mais recente publicada no Maven Central na revisão desta atualização)
- O workflow inclui a versão estável mais recente do executável `yt-dlp` em cada APK; o app também verifica atualizações ao abrir.

## Gerar o APK sem PC (GitHub)
1. Crie um repositório no GitHub e envie todos estes arquivos (inclusive a pasta `.github`).
2. Abra a aba **Actions** › "Gerar APK" (roda sozinho a cada envio).
3. Quando terminar (~5 min), baixe o artefato **VerticalDL-apk** e instale no celular
   (permita "instalar apps de fontes desconhecidas").

## Gerar no PC
Abra a pasta no Android Studio › Build › Build APK(s).

## Arquivos principais
- `Engine.kt` – download (yt-dlp), frames, salvar na galeria
- `VideoLayout.kt` – conta do enquadramento (prévia e FFmpeg usam a mesma)
- `FFmpegRunner.kt` – roda o FFmpeg embutido
- `MainActivity.kt` – telas e fluxo

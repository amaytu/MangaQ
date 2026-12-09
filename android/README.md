# ScanBR — leitor Android de mangás, manhwas e HQs (PT-BR)

Kotlin + Jetpack Compose consumindo a **MangaDex API**, sempre filtrada para `pt-br`.

## Como abrir
1. **Gere o modelo de IA dos balões** (uma vez):
   ```bash
   pip install ultralytics huggingface_hub tensorflow
   python tools/export_balloon_model.py          # 1024 px = máxima precisão
   ```
   Isso cria `app/src/main/assets/balloon_detector.tflite` (~50 MB).
   Sem o arquivo, o app usa o detector heurístico.
2. Android Studio (Ladybug ou mais novo) → **Open** → pasta `ScanBR`.
3. Deixe o Gradle sincronizar (ele baixa o wrapper 8.10.2 e as dependências).
4. Rode no emulador ou no celular (Android 8.0+ / API 26).

> O projeto não foi compilado no ambiente em que foi gerado (sem Android SDK nem acesso ao Hugging Face).
> Se o Studio sugerir atualizar AGP/Kotlin/BOM, pode aceitar.

## Regras implementadas
| Regra | Onde |
|---|---|
| Capítulos só em PT-BR (`translatedLanguage[]=pt-br`) | `data/api/MangaDexApi.kt` |
| Só obras com tradução PT-BR (`availableTranslatedLanguage[]=pt-br`) | `MangaDexApi.searchManga` |
| Título **original romanizado** (ja-ro / ko-ro / zh-ro; idioma original em HQ) | `TitleResolver` em `data/model/Models.kt` |
| Restante da interface, gêneros e status em português | telas + `PtBr` em `Models.kt` |
| Sinopse PT-BR, com aviso quando cair para inglês | `MangaDto.toDomain()` |

## Leitor
- **Animação de folhear** (`reader/FlipPager.kt`): a página gira em 3D pela lombada
  (esquerda em HQ, direita em mangá) com sombra sobre a página de baixo. Funciona com
  toque nas laterais e arrastando. Desligada → a página desliza.
- **Zoom nos balões — HQs** (`reader/YoloBalloonDetector.kt`):
  IA on-device com **YOLOv8m** (`ogkalu/comic-speech-bubble-detector-yolov8m`, Apache-2.0,
  treinado em ~8 mil páginas de mangá, webtoon, manhua e HQ ocidental, entrada 1024 px).
  Roda em TensorFlow Lite na GPU (fallback CPU/XNNPACK), com letterbox, NMS e ordenação
  em ordem de leitura. A página atual e as 2 seguintes são analisadas em segundo plano.
  Tocar na lateral leva a "câmera" ao próximo balão; depois do último, a página vira.
  Opcional também para mangás. Fallback: `HeuristicBalloonDetector`.
- **Fim de capítulo**: cartão com o próximo capítulo (mesma scan, quando existir).
- **Opções rápidas** no leitor (ícone de ajustes): sentido, folhear, zoom, tela ligada.
- Sentido automático: mangá = direita→esquerda, manhwa/manhua = vertical, HQ = esquerda→direita
  (dá para trocar no topo do leitor).
- Toque no centro mostra/oculta as barras; progresso salvo por obra; pré-carrega 2 páginas.

## Telas
- **Início**: continuar lendo, capítulos recentes em PT-BR, populares com rolagem infinita, puxar para atualizar.
- **Explorar**: busca, tipo, filtros (ordenação, situação, gêneros traduzidos) e rolagem infinita.
- **Detalhes**: capa desfocada, sinopse expansível, gêneros, filtro por scan, ordem, lidos/lendo,
  toque longo marca como lido, marcar todos, compartilhar, favoritar.
- **Leitor**: paginado (folhear) ou vertical, zoom guiado nos balões, fim de capítulo, opções rápidas.
- **Biblioteca**: abas *Lendo* (histórico com progresso) e *Favoritos*.
- **Ajustes**: leitor, detector ativo, sentido dos mangás, economia de dados, cache, histórico, sobre.

## Estrutura
```
data/api        Retrofit + DTOs da MangaDex
data/model      Modelos de domínio, título original, traduções de gêneros
data/prefs      Ajustes, favoritos e progresso (DataStore)
reader          FlipPager (animação) e BalloonDetector
ui/*            Início, Explorar, Detalhes, Leitor, Biblioteca, Ajustes
```

## Próximos passos sugeridos
- Downloads offline (WorkManager) e histórico com Room.
- Metadados extras via AniList/MangaUpdates.
- Respeitar o rate limit da MangaDex (~5 req/s) com um interceptor de fila.

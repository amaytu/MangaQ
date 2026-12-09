# MangaQ — app Android

Leitor de **mangás** e **manhwas** em Kotlin + Jetpack Compose. Consome a **MangaDex API**, sempre filtrada para `pt-br`.

## Como abrir
1. Android Studio (Ladybug ou mais novo) → **Open** → pasta `android`.
2. Espere o Gradle sincronizar.
3. Rode no emulador ou no celular (Android 8.0 ou mais recente, API 26).

## Regras de conteúdo
| Regra | Onde |
|---|---|
| Capítulos só em PT-BR (`translatedLanguage[]=pt-br`) | `data/api/MangaDexApi.kt` |
| Só obras com tradução PT-BR (`availableTranslatedLanguage[]=pt-br`) | `MangaDexApi.searchManga` |
| Só mangás (japonês) e manhwas (coreano) | `ContentType.VISIBLE` |
| Título **original romanizado**; o resto da interface em português | `TitleResolver` e `PtBr` em `data/model/Models.kt` |
| Conteúdo erótico/pornográfico bloqueado (fixo) | `SAFE_RATINGS`, `BLOCKED_RATINGS`, `MangaRepository` |

## Telas
- **Início:** abas Mangás e Manhwas, cada uma com *Continuar lendo*, *Lançamentos da semana* e *Mais lidos* (rolagem infinita).
- **Explorar:** busca, tipo, filtros (ordem, situação, gêneros) e rolagem infinita.
- **Detalhes:** sinopse, gêneros, filtro por scan, marcação de lidos, favoritos e compartilhar.
- **Leitor:**
  - Paginado com **animação de folhear**; um arrasto lateral curto já vira a página.
  - Vertical para manhwas.
  - Barras ocultas por padrão; toque no centro para mostrar.
- **Biblioteca:** abas *Lendo* (histórico) e *Favoritos*.
- **Ajustes:** leitor, sentido de leitura, economia de dados, cache e histórico.

## Aumentar textos (`reader/TextRegionDetector.kt`)
No modo paginado:
- **Deslizar para cima:** os textos da página (balões, narração, placas) aumentam no próprio lugar.
- **Deslizar para baixo:** voltam ao normal.

As regiões de texto vêm do **Google ML Kit Text Recognition**, com o modelo latino embutido, que roda offline no aparelho. O OCR roda na página atual e nas duas seguintes enquanto o modo está ligado. O tamanho do aumento (1,5×, 1,8× ou 2,2×) fica em Ajustes.

## Estrutura
```
data/api        Retrofit + DTOs da MangaDex
data/model      Modelos de domínio, título original, traduções
data/prefs      Ajustes, favoritos e histórico (DataStore)
reader          FlipPager (animação/gestos) e TextRegionDetector (OCR)
ui/*            Início, Explorar, Detalhes, Leitor, Biblioteca, Ajustes
```

## Atualização pelo app (`update/UpdateManager.kt`)
Em Ajustes › Atualizações, o app:
1. consulta as Releases de `amaytu/MangaQ` (`BuildConfig.UPDATE_REPO`);
2. baixa o APK mais novo;
3. abre o instalador do Android, onde o usuário só confirma.

Requisitos:
- O repositório precisa ser **público**, para a API de Releases responder sem token.
- Todos os builds precisam usar a **mesma chave**. Os builds de teste usam `keystore/mangaq-test.jks`, que fica no repositório. Para publicar em loja, use uma chave secreta.

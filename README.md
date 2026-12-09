# Tana (棚)

Leitor de mangás e manhwas com conteúdo **sempre em PT-BR** e títulos no original — uma estante noturna com curadoria.

Identidade: nanquim `#14171E`, carvão `#212733`, azul `#5B7BF6`, papel `#E9E4DE` · Plus Jakarta Sans, Inter e Space Mono.

| Pasta | Conteúdo |
|---|---|
| [`android/`](android/) | App Android (Kotlin + Jetpack Compose): mangás e manhwas em PT-BR, leitor com animação de folhear e textos ampliados por OCR on-device. |
| [`backend/`](backend/) | APIs de conteúdo em ASP.NET Core (.NET 10): agrega MangaDex, AniList e Comic Vine, filtra PT-BR, cache e rate limit. |

CI (GitHub Actions) compila o app e roda build + testes do backend a cada push.
Veja o README de cada pasta para instruções.

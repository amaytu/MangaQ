# MangaQ

Leitor de mangás, manhwas e HQs com conteúdo **sempre em PT-BR** e títulos no original.

| Pasta | Conteúdo |
|---|---|
| [`android/`](android/) | App Android (Kotlin + Jetpack Compose): leitor com animação de folhear e zoom guiado nos balões por IA (YOLOv8m on-device). |
| [`backend/`](backend/) | APIs de conteúdo em ASP.NET Core (.NET 10): agrega MangaDex, AniList e Comic Vine, filtra PT-BR, cache e rate limit. |

CI (GitHub Actions) compila o app e roda build + testes do backend a cada push.
Veja o README de cada pasta para instruções.

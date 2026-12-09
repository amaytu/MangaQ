# MangaQ — Backend (APIs de conteúdo)

ASP.NET Core (.NET 10), Minimal APIs. Agrega fontes de conteúdo e devolve **apenas capítulos em PT-BR**,
com **títulos no original (romanizado)** e o resto em português.

## Rodando

```bash
cd backend
dotnet run --project src/MangaQ.Api          # http://localhost:5080
dotnet test MangaQ.slnx                      # testes (sem rede: provedores falsos)
docker build -t mangaq-api . && docker run -p 8080:8080 mangaq-api
```

Contrato OpenAPI: `GET /openapi/v1.json` · Saúde: `GET /health`

## Endpoints (v1)

| Método | Rota | Descrição |
|---|---|---|
| GET | `/api/v1/home?type=manga` | Capítulos recentes em PT-BR + populares (`manga`, `manhwa`, `manhua`, `hq`) |
| GET | `/api/v1/manga?q=&type=&genre=&status=&sort=&offset=&limit=` | Busca paginada. `genre` e `status` aceitam vários valores. `sort`: `popular`, `updated`, `new`, `rating`, `title`, `relevance` |
| GET | `/api/v1/manga/{id}?enrich=true` | Detalhes: título original, títulos alternativos, sinopse PT-BR (ou inglês com `synopsisIsFallback`), gêneros traduzidos, sentido de leitura, nota/banner (AniList), editora (Comic Vine) |
| GET | `/api/v1/manga/{id}/chapters?order=desc&scan=` | Capítulos PT-BR, ordenados por número, filtro por scan |
| GET | `/api/v1/chapters/{id}` | Capítulo + obra + anterior/próximo (prefere a mesma scan) |
| GET | `/api/v1/chapters/{id}/pages?dataSaver=false` | URLs das páginas (MangaDex@Home, expiram em ~15 min — o app baixa direto delas) |
| GET | `/api/v1/genres` | Gêneros/temas em PT-BR com os ids para o filtro |

Erros seguem `application/problem+json`: 404 (não encontrado), 502 (fonte falhou), 503 (fonte limitando), 400 (parâmetro inválido).

## Fontes

| Fonte | Papel | Chave |
|---|---|---|
| **MangaDex** | Obras, capítulos PT-BR, páginas, gêneros | não precisa |
| **AniList** | Nota, banner, capa HD — casamento exato pelo id `al` que a MangaDex informa | não precisa |
| **Comic Vine** | Editora, capa HD e link para HQs | `ComicVine:ApiKey` (grátis) — sem chave, fica desligado |

Novas fontes entram implementando `IContentProvider` (conteúdo) ou `IMetadataEnricher` (metadados).

## Arquitetura

```
src/MangaQ.Core            domínio, regras (título original, PT-BR, navegação), ContentService + cache
src/MangaQ.Infrastructure  MangaDex, AniList, Comic Vine, rate limit de saída, resiliência (retry/circuit breaker)
src/MangaQ.Api             endpoints, ProblemDetails, output cache, CORS, rate limit por IP, OpenAPI
tests/MangaQ.Tests         unitários + integração (WebApplicationFactory)
```

- **Rate limit de saída**: token bucket de 5 req/s compartilhado (limite da MangaDex); excedentes esperam na fila.
- **Cache**: memória (TTL por tipo, configurável em `appsettings.json` → `Cache`) + output cache HTTP.
- **Configuração** por `appsettings.json` ou variáveis de ambiente (`ComicVine__ApiKey=...`).

## Próximos passos
- Apontar o app Android para esta API (hoje ele ainda consulta a MangaDex direto).
- Cache distribuído (Redis/HybridCache) para mais de uma instância.
- Contas de usuário + sincronização de biblioteca/histórico.

# Kairos Configuration

This file is the full configuration reference for local development and tuning. For data handling, security controls, and operational limitations, see [Security, Privacy, and Operational Limitations](operations.md).

## Environment Variables

Docker Compose requires database, Neo4j, Gemini, auth, and mail settings.

```env
POSTGRES_DB=kairos
POSTGRES_USER=kairos
POSTGRES_PASSWORD=change-me
POSTGRES_PORT=5432

NEO4J_USER=neo4j
NEO4J_PASSWORD=change-me
NEO4J_HTTP_PORT=7474
NEO4J_BOLT_PORT=7687

GEMINI_API_KEY=your-gemini-api-key
KAIROS_LLM_MODEL=gemini-2.5-flash
KAIROS_LLM_TEMPERATURE=0.0
KAIROS_LLM_MAX_OUTPUT_TOKENS=4096

AUTH_SESSION_SECRET=change-me-to-a-long-random-secret
AUTH_SESSION_ISSUER=kairos
AUTH_ACCESS_TOKEN_TTL=2h

MAIL_HOST=smtp-relay.example.com
MAIL_PORT=587
MAIL_USERNAME=your-smtp-user
MAIL_PASSWORD=your-smtp-password
MAIL_FROM=no-reply@kairos.local
KAIROS_MAIL_HEALTH_ENABLED=false

KAIROS_ADMIN_BOOTSTRAP_ENABLED=true
KAIROS_ADMIN_NAME=Kairos Admin
KAIROS_ADMIN_USERNAME=admin
KAIROS_ADMIN_EMAIL=admin@kairos.local
KAIROS_ADMIN_PASSWORD=Admin123!
```

The `docker` profile creates a confirmed local admin user when
`KAIROS_ADMIN_BOOTSTRAP_ENABLED=true`. Override the default password in shared
or long-lived environments.

## Spring AI

Kairos uses Spring AI with the Google GenAI chat model. LLM calls are limited to triple extraction and recognition-memory seed selection.

```yaml
spring:
  ai:
    model:
      chat: google-genai
    google:
      genai:
        api-key: ${GEMINI_API_KEY}
        chat:
          model: ${KAIROS_LLM_MODEL:gemini-2.5-flash}
          temperature: ${KAIROS_LLM_TEMPERATURE:0.0}
          max-output-tokens: ${KAIROS_LLM_MAX_OUTPUT_TOKENS:4096}
```

Spring AI 2.0.1 binds these values directly under `spring.ai.google.genai.chat`.
The old `chat.options` and standalone `gemini` blocks are no longer used.
The provider credentials, model, temperature and output limit remain externalized.

## Retrieval Tuning

```yaml
kairos:
  history:
    default-page-size: ${KAIROS_HISTORY_DEFAULT_PAGE_SIZE:20}
    max-page-size: ${KAIROS_HISTORY_MAX_PAGE_SIZE:100}
  retrieval:
    semantic-anchor-limit: ${KAIROS_SEMANTIC_ANCHOR_LIMIT:10}
    graph-passage-limit: ${KAIROS_GRAPH_PASSAGE_LIMIT:20}
    triple-candidate-limit: ${KAIROS_TRIPLE_CANDIDATE_LIMIT:30}
    recognition-seed-limit: ${KAIROS_RECOGNITION_SEED_LIMIT:10}
    seed-min-score: ${KAIROS_SEED_MIN_SCORE:0.45}
    seed-relative-threshold: ${KAIROS_SEED_RELATIVE_THRESHOLD:0.85}
  ingestion:
    stalled-after-ms: ${KAIROS_INGESTION_STALLED_AFTER_MS:1800000}
    recovery-interval-ms: ${KAIROS_INGESTION_RECOVERY_INTERVAL_MS:300000}
    retry:
      enabled: ${KAIROS_INGESTION_RETRY_ENABLED:true}
      interval: ${KAIROS_INGESTION_RETRY_INTERVAL:1m}
      max-in-progress: ${KAIROS_INGESTION_RETRY_MAX_IN_PROGRESS:20}
      max-attempts: ${KAIROS_INGESTION_RETRY_MAX_ATTEMPTS:5}
      initial-backoff: ${KAIROS_INGESTION_RETRY_INITIAL_BACKOFF:1m}
      multiplier: ${KAIROS_INGESTION_RETRY_MULTIPLIER:4}
      max-backoff: ${KAIROS_INGESTION_RETRY_MAX_BACKOFF:1h}
      jitter: ${KAIROS_INGESTION_RETRY_JITTER:0.2}
    chunking:
      max-tokens: ${KAIROS_CHUNK_MAX_TOKENS:200}
      min-tokens: ${KAIROS_CHUNK_MIN_TOKENS:20}
  graph:
    orphan-cleanup-interval-ms: ${KAIROS_GRAPH_ORPHAN_CLEANUP_INTERVAL_MS:600000}
    orphan-min-age-ms: ${KAIROS_GRAPH_ORPHAN_MIN_AGE_MS:600000}
```

| Property | Default | Purpose |
| --- | --- | --- |
| `KAIROS_SEMANTIC_ANCHOR_LIMIT` | `10` | Passage candidates retrieved from pgvector |
| `KAIROS_TRIPLE_CANDIDATE_LIMIT` | `30` | Triple candidates retrieved before recognition memory |
| `KAIROS_RECOGNITION_SEED_LIMIT` | `10` | Maximum concept seeds accepted from recognition memory |
| `KAIROS_GRAPH_PASSAGE_LIMIT` | `20` | Maximum graph-ranked passages returned |
| `KAIROS_SEED_MIN_SCORE` | `0.45` | Minimum score required for a seed |
| `KAIROS_SEED_RELATIVE_THRESHOLD` | `0.85` | Seed must be within this fraction of the best score |
| `KAIROS_MAX_QUESTION_LENGTH` | `1000` | Longest question, in characters. Above it, `400` |
| `KAIROS_MAX_BODY_SIZE` | `1MB` | Largest HTTP body of any route. Above it, `413` |
| `KAIROS_MAX_TITLE_LENGTH` | `200` | Longest title of a source, in characters. Above it, `400` |
| `KAIROS_MAX_CONTENT_LENGTH` | `200000` | Longest content of a source, in characters. Above it, `413` |
| `KAIROS_MAX_CHUNKS` | `300` | Largest number of chunks of a source. Each chunk is one Gemini call. Above it, `422` |
| `KAIROS_MAX_SOURCES_PER_USER` | `1000` | Largest number of sources of a user. Above it, `422` |
| `KAIROS_HISTORY_DEFAULT_PAGE_SIZE` | `20` | Default page size for history endpoints |
| `KAIROS_HISTORY_MAX_PAGE_SIZE` | `100` | Maximum accepted page size for history endpoints |
| `KAIROS_INGESTION_STALLED_AFTER_MS` | `1800000` | Time without activity in a source before its unfinished chunks are resumed. Keep it above the longest time a single chunk can take, including Gemini retries |
| `KAIROS_INGESTION_RECOVERY_INTERVAL_MS` | `300000` | Interval between searches for abandoned processing |
| `KAIROS_INGESTION_RETRY_ENABLED` | `true` | Retry failed chunks automatically. When `false`, the date of the next retry is still stored, so chunks that are already due are retried when it is enabled again |
| `KAIROS_INGESTION_RETRY_INTERVAL` | `1m` | Interval between searches for failed chunks that are due |
| `KAIROS_INGESTION_RETRY_MAX_IN_PROGRESS` | `20` | Largest number of chunks being retried at once, counted in the database. Two instances that search at the same moment can go over it |
| `KAIROS_INGESTION_RETRY_MAX_ATTEMPTS` | `5` | Total attempts of a chunk, including the first one. Each attempt can call Gemini again. `1` never schedules a retry |
| `KAIROS_INGESTION_RETRY_INITIAL_BACKOFF` | `1m` | Delay after the first failure |
| `KAIROS_INGESTION_RETRY_MULTIPLIER` | `4` | Growth of the delay after each failure. At least `1` |
| `KAIROS_INGESTION_RETRY_MAX_BACKOFF` | `1h` | Longest delay. The defaults wait 1, 4, 16 and 60 minutes |
| `KAIROS_INGESTION_RETRY_JITTER` | `0.2` | Largest fraction of the delay that is randomly removed, from `0` to `1` |
| `KAIROS_CHUNK_MAX_TOKENS` | `200` | Largest chunk, in embedding tokens. At most 254. Applies only to new sources |
| `KAIROS_CHUNK_MIN_TOKENS` | `20` | Paragraphs below this size are joined to a neighbor when both fit |
| `KAIROS_GRAPH_SEARCH_TIMEOUT` | `10s` | Longest time a search waits for the graph, all queries included, before falling back to the vector search |
| `KAIROS_GRAPH_ORPHAN_CLEANUP_INTERVAL_MS` | `600000` | Interval between cleanups of leftover GDS projections |
| `KAIROS_GRAPH_ORPHAN_MIN_AGE_MS` | `600000` | Minimum age of a projection before cleanup. Keep it above the longest search |
| `KAIROS_CORS_ALLOWED_ORIGINS` | empty (`http://localhost:3000,http://localhost:5173` in the `local` profile) | Origins of the web clients, separated by comma. Empty disables CORS, so only same-origin pages can call the API. `*` is rejected. When set, include every origin used, even behind a proxy |
| `KAIROS_API_DOCS_ENABLED` | `false` (`true` in the `local` profile) | Expose `/api-docs/openapi.yaml` and `/swagger-ui` without authentication; the UI loads pinned assets from jsDelivr |

## Rate Limits

Each policy accepts `capacity` requests at once and recovers them at a constant rate during `period`. Above the limit, the API returns `429` with `Retry-After`, in seconds.

| Policy | Routes | Counted by | Default | Variables |
| --- | --- | --- | --- | --- |
| `auth` | `/auth/**` | IP address | 10 per `1m` | `KAIROS_RATE_LIMIT_AUTH_CAPACITY`, `KAIROS_RATE_LIMIT_AUTH_PERIOD` |
| `upload` | `POST /sources`, `POST /sources/{id}/retry` | User | 60 per `1h` | `KAIROS_RATE_LIMIT_UPLOAD_CAPACITY`, `KAIROS_RATE_LIMIT_UPLOAD_PERIOD` |
| `search` | `POST /sources/search` | User | 20 per `1m` | `KAIROS_RATE_LIMIT_SEARCH_CAPACITY`, `KAIROS_RATE_LIMIT_SEARCH_PERIOD` |
| `read` | Every other protected route | User | 300 per `1m` | `KAIROS_RATE_LIMIT_READ_CAPACITY`, `KAIROS_RATE_LIMIT_READ_PERIOD` |

`KAIROS_RATE_LIMIT_ENABLED=false` turns the limits off.

Behind a reverse proxy, every client has the address of the proxy, so all of them share the `auth` limit. Set `SERVER_FORWARD_HEADERS_STRATEGY=native` to read the client address from `X-Forwarded-For`. It is not enabled by default because, without a proxy in front, anyone could forge the header.

## Graph Search

```yaml
hipporag:
  ppr:
    max-iterations: 20
    damping-factor: 0.85
    score-threshold: 0.001
```

| Property | Default | Purpose |
| --- | --- | --- |
| `hipporag.ppr.max-iterations` | `20` | PageRank iteration cap |
| `hipporag.ppr.damping-factor` | `0.85` | PageRank damping factor |
| `hipporag.ppr.score-threshold` | `0.001` | Minimum activated node score |

## ChatClient Beans

Spring AI is used through dedicated `ChatClient` beans:

- `tripleExtractionChatClient` extracts factual triples.
- `recognitionMemoryChatClient` selects relevant graph seed concepts from retrieved triples.

Both calls use typed structured output and are hidden behind domain ports.

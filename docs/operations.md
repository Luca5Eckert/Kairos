# Security, Privacy, and Operational Limitations

This document describes the behavior implemented by Kairos today. It is not a security audit, an operational runbook, or a production-readiness claim.

## Maturity and support boundary

Kairos is an experimental retrieval backend. It has automated Maven, coverage, container, static-analysis, dependency-review, and vulnerability-scanning workflows, but it has not undergone an independent security audit.

The repository currently has no published software license, `CONTRIBUTING.md`, or vulnerability-disclosure policy. Do not assume redistribution rights, contribution rules, or a security-response SLA until those policies are published.

Spring AI is pinned to stable `2.0.1` with Spring Boot `4.0.7`. Provider calls still require Gemini credentials and live provider validation before deployment.

## Data locality and Gemini

ONNX embeddings are generated locally by the JVM. Gemini remains part of the data path:

| Operation | Data sent to Gemini |
| --- | --- |
| Triple extraction during ingestion | The complete content of each source chunk, embedded in the extraction prompt |
| Recognition memory during search | The user query plus the dense candidate triples: key, subject, predicate, object, and similarity score |

The recognition-memory request does not send full chunk text by design. Triple extraction does. Treat both document chunks and candidate triples as potentially sensitive data and review the configured provider's terms, retention, and regional controls before use.

The code isolates extraction and recognition behind domain ports, so an alternative provider can be implemented. Kairos does not currently ship, configure, or document a local LLM provider.

Application logs intentionally identify processing by source ID; they are not a documented content-redaction boundary. Treat logs and external-provider telemetry as part of the deployment threat model.

## Security controls and gaps

Implemented controls include JWT-protected source routes, authenticated request context, user-scoped retrieval queries, size limits for bodies, sources and questions, `.env` exclusion from Git, and CI security checks.

The following controls are **not** implemented at the application boundary:

- request-content size limits beyond non-blank validation;
- quotas that survive a restart, such as uploads per day;
- upload-abuse protection;
- a documented secrets-file integration; configuration is supplied through environment variables, with `.env` used only for local Compose convenience;
- a public vulnerability-disclosure process.

Requests are limited by user, or by IP address in the authentication routes. The count is kept in the memory of the instance: a restart clears it, and with N instances each user has up to N times the limit. This fits the current single-instance deployment. Before running more than one instance, provide a `RateLimiter` that shares the count.

Rejected requests increment the counter `kairos.rate.limit.rejected`, with the labels `policy` and `endpoint`. Neither the metric nor the log identifies the user or the address.
- API rate limiting;
- a documented secrets-file integration; configuration is supplied through environment variables, with `.env` used only for local Compose convenience;
- a public vulnerability-disclosure process.

Rejected requests increment the counter `kairos.requests.rejected`, with the label `reason` (`body`, `content`, `title`, `question`, `chunks`, `sources`, `validation`, or `malformed`). The logs do not include the received content.

SMTP and Gemini credentials are required by the supplied Compose workflow. Use distinct, non-default credentials and a long random `AUTH_SESSION_SECRET` outside local development.

## Search without the graph

When Neo4j or GDS fails or takes too long, the search still answers with the chunks that are most similar to the question. The answer has `retrievalMode: GRAPH_UNAVAILABLE`, chunks with source `DENSE_FALLBACK`, and no triples or path. The same ranking is used, with `GRAPH_EMPTY`, when the graph runs and finds nothing.

Each search that could not use the graph increments the counter `kairos.retrieval.graph.unavailable` and logs a warning. Failures of PostgreSQL, authentication, embeddings, or Gemini are not hidden by this fallback.

There is no circuit breaker: during an outage, each search first waits for the Neo4j timeouts, about 5 to 10 seconds with the defaults. Reduce `NEO4J_CONNECTION_TIMEOUT` and `NEO4J_MAX_RETRY_TIME` for a faster answer.

## PostgreSQL and Neo4j consistency

PostgreSQL is the durable source of truth. Neo4j is a derived graph projection. Their writes do not participate in a distributed transaction.

For each unprocessed chunk, Kairos writes the embedding and extracted triples to PostgreSQL, merges graph data into Neo4j, then marks the chunk as processed in PostgreSQL. A failure can therefore leave an intermediate state, such as durable relational data without a completed graph projection. There is no reconciliation job or supported external rebuild procedure yet.

Neo4j graph mutation uses `MERGE` for a passage keyed by `chunkId` and for a triple relationship keyed by predicate, chunk ID, and user ID. Repeating those graph writes does not create another relationship with the same key. This is graph-write idempotency, not a guarantee of end-to-end recovery across both databases.

The internal enrichment use case selects chunks in the `PENDING` state. It runs automatically after a new source is committed through an in-process asynchronous event.

That event lives in memory, so a restart can leave chunks in `PENDING` or `PROCESSING`. A scheduled job resumes them when no chunk of the source changed for `KAIROS_INGESTION_STALLED_AFTER_MS`. Activity is measured per source because chunks are claimed together and processed one by one. The source row is locked while its chunks are claimed, so two application instances do not resume the same source. Resumed chunks call Gemini again. Chunks in `FAILED` are not resumed automatically.

## Multi-user graph isolation

Each `Passage` node has a `user_id`. `CONTAINS` and `TRIPLE` relationships also carry `user_id`; `PhraseNode` nodes are shared by normalized name.

For graph search, Kairos creates a GDS projection filtered by the authenticated user's passages and relationships. Personalized PageRank and the final PostgreSQL hydration both use that user scope. This prevents traversal through another user's relationships even when two users share a concept name. The design should still be treated as application-enforced tenant isolation, not as separate Neo4j databases per tenant.

## Recovery and operator limitations

The model permits Neo4j to be reconstructed from durable PostgreSQL chunks and triples, but Kairos does not expose a supported command, endpoint, or job to perform that reconstruction. Source progress is observable through `GET /sources/progress`, and the authenticated owner can retry failed enrichment with `POST /sources/{sourceId}/retry`. Only processing abandoned by a restart is resumed automatically; chunks that failed still need the explicit retry.

For now, investigate failed enrichment through application logs and database state. Do not present restart, re-upload, or direct use-case invocation as a supported recovery procedure.

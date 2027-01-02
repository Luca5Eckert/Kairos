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

- quotas that survive a restart, such as uploads per day;
- a documented secrets-file integration; configuration is supplied through environment variables, with `.env` used only for local Compose convenience;
- a public vulnerability-disclosure process.

Requests are limited by user, or by IP address in the authentication routes. The count is kept in the memory of the instance: a restart clears it, and with N instances each user has up to N times the limit. This fits the current single-instance deployment. Before running more than one instance, provide a `RateLimiter` that shares the count.

Rejected requests increment the counter `kairos.rate.limit.rejected`, with the labels `policy` and `endpoint`. Neither the metric nor the log identifies the user or the address.

Requests above a size limit increment the counter `kairos.requests.rejected`, with the label `reason` (`body`, `content`, `title`, `question`, `chunks`, `sources`, `validation`, or `malformed`). The logs do not include the received content.

SMTP and Gemini credentials are required by the supplied Compose workflow. Use distinct, non-default credentials and a long random `AUTH_SESSION_SECRET` outside local development.

## Search without the graph

When Neo4j or GDS fails or takes too long, the search still answers with the chunks that are most similar to the question. The answer has `retrievalMode: GRAPH_UNAVAILABLE`, chunks with source `DENSE_FALLBACK`, and no triples or path. The same ranking is used, with `GRAPH_EMPTY`, when the graph runs and finds nothing.

Each search that could not use the graph increments the counter `kairos.retrieval.graph.unavailable` and logs a warning. Failures of PostgreSQL, authentication, embeddings, or Gemini are not hidden by this fallback.

A search waits for the graph at most `KAIROS_GRAPH_SEARCH_TIMEOUT`, 10 seconds by default. There is no circuit breaker, so during an outage every search can wait that long. The ingestion is not affected by this limit and keeps the default retries of the Neo4j driver.

## PostgreSQL and Neo4j consistency

PostgreSQL is the durable source of truth. Neo4j is a derived graph projection. Their writes do not participate in a distributed transaction.

For each unprocessed chunk, Kairos writes the embedding and extracted triples to PostgreSQL, merges graph data into Neo4j, then marks the chunk as processed in PostgreSQL. A failure can therefore leave an intermediate state, such as durable relational data without a completed graph projection. An operator can fix it with the [rebuild command](#rebuilding-the-graph).

Neo4j graph mutation uses `MERGE` for a passage keyed by `chunkId` and for a triple relationship keyed by predicate, chunk ID, and user ID. Repeating those graph writes does not create another relationship with the same key. This is graph-write idempotency, not a guarantee of end-to-end recovery across both databases.

The internal enrichment use case selects chunks in the `PENDING` state. It runs automatically after a new source is committed through an in-process asynchronous event.

That event lives in memory, so a restart can leave chunks in `PENDING` or `PROCESSING`. A scheduled job resumes them when no chunk of the source changed for `KAIROS_INGESTION_STALLED_AFTER_MS`. Activity is measured per source because chunks are claimed together and processed one by one. The source row is locked while its chunks are claimed, so two application instances do not resume the same source. Resumed chunks call Gemini again.

## Automatic retry of failed chunks

When a chunk fails, PostgreSQL stores the number of failed attempts, the date and code of the last failure, and the date of the next retry. A scheduled job claims the `FAILED` chunks that are due and processes only them. Because the state is in the database, a restart does not lose it. The settings are in [configuration.md](configuration.md).

| Failure code | Automatic retry |
| --- | --- |
| `LLM_REQUEST_REJECTED` (Gemini answered `400` or `413`) | No |
| `LLM_UNAVAILABLE` (any other Gemini error, such as quota, credentials, or timeout) | Yes |
| `EMBEDDING_FAILURE`, `GRAPH_FAILURE`, `DATABASE_FAILURE`, `UNEXPECTED` | Yes |

A chunk that reaches the maximum number of attempts, or fails with a permanent code, stays `FAILED` and visible in the progress, without a date for the next retry. Gemini can also answer `400` to an invalid API key; after fixing the key, retry those sources manually.

`POST /sources/{sourceId}/retry` works as before and has precedence over the schedule: it takes every failed chunk of the source, even those not due, permanent, or without attempts left, and resets the count of attempts. If the job claimed a chunk of the source first, the endpoint answers `409` until that processing ends. Both lock the source row, and the job also locks the chunks it claims, so a chunk is never claimed twice, even with more than one instance.

If the application stops during a retry, the job for abandoned processing resumes the chunk, as described above, and the count of attempts is kept. Until then, the chunk uses one of the places of `KAIROS_INGESTION_RETRY_MAX_IN_PROGRESS`. Processing is not exactly-once.

Chunks that failed before this feature have no date for the next retry and still need the manual one.

| Metric | Type | Meaning |
| --- | --- | --- |
| `kairos.ingestion.retry.scheduled` | Counter, label `code` | Failures that got a date for the next retry |
| `kairos.ingestion.retry.succeeded` | Counter | Chunks completed after a failure |
| `kairos.ingestion.retry.final.failures` | Counter, label `code` | Failures without a next automatic retry |
| `kairos.ingestion.retry.due` | Gauge | Chunks that were due at the last run of the job. Every instance reports the same backlog, so do not add them |

The failure logs of Kairos have the source, chunk, attempt, code, next retry, and the class and origin of each exception. They leave out the exception messages, which can quote the chunk.

## Multi-user graph isolation

Each `Passage` node has a `user_id`. `CONTAINS` and `TRIPLE` relationships also carry `user_id`; `PhraseNode` nodes are shared by normalized name.

For graph search, Kairos creates a GDS projection filtered by the authenticated user's passages and relationships. Personalized PageRank and the final PostgreSQL hydration both use that user scope. This prevents traversal through another user's relationships even when two users share a concept name. The design should still be treated as application-enforced tenant isolation, not as separate Neo4j databases per tenant.

## Rebuilding the graph

The command `graph-rebuild` makes Neo4j match PostgreSQL. Use it when Neo4j was lost or restored from an old backup, or when a failure between the two writes left them different. It is a command of the application jar, not an endpoint. It opens only the two databases: no HTTP server, no scheduled jobs, no embedding model, and no call to Gemini.

Run it with the same version as the application, after the application has applied its migrations. The application can stay online. During a rebuild of everything, searches can find an incomplete graph.

```bash
# 1. Report the differences without changing the graph
docker compose run --rm --no-deps --entrypoint java kairos -jar app.jar graph-rebuild --all --dry-run

# 2. Fix them
docker compose run --rm --no-deps --entrypoint java kairos -jar app.jar graph-rebuild --all

# 3. Check: a second dry run reports only zeros
docker compose run --rm --no-deps --entrypoint java kairos -jar app.jar graph-rebuild --all --dry-run
```

| Argument | Effect |
| --- | --- |
| `--source=<id>` | Reconciles one source |
| `--user=<id>` | Reconciles the sources of one user and removes the obsolete chunks of that user |
| `--all` | Reconciles every source and removes all obsolete chunks |
| `--dry-run` | Only reports the differences |
| `--batch-size=<n>` | Chunks in memory and in each Neo4j transaction. Default `100` |
| `--resume-after=<id>` | Continues after this source. Not accepted with `--source` |

The exit code is `0` when the whole scope was reconciled, `1` when something was skipped or failed, and `2` when the arguments are invalid.

### What it changes

- PostgreSQL always wins and is never changed. Answer snapshots are not read or changed.
- Every chunk of a source gets a `Passage`, even without triples or with the status `FAILED`. The status of the chunk does not change, so failed chunks still need their retry.
- Missing `CONTAINS` and `TRIPLE` relationships are created, and wrong owners, weights, and spellings are fixed. What already matches is not written again.
- For the chunks of a source, passages and relationships that PostgreSQL does not expect are removed, including repeated ones.
- With `--user` and `--all`, everything that belongs to chunks that no longer exist in PostgreSQL is removed. `--source` cannot find them, because the graph does not say which source a deleted chunk had.
- Concepts without relationships stay, because they are shared between users. They do not take part in searches.
- Triples without a subject, predicate, or object are left out and counted as `invalidTriples`.
- The first run that is not a dry run creates indexes on `Passage.chunkId`, `PhraseNode.name`, and `TRIPLE.chunk_id`. A dry run on a large graph without them is slower.
- GDS projections are temporary and are not part of the rebuild.

### Weights of old triples

The weight of a triple is stored in PostgreSQL since migration V11. For older triples it exists only in Neo4j: the rebuild keeps the weight that the graph has, and uses `1.0` when the relationship is missing too. The report counts these cases as `unknownWeights`. So, for sources ingested before V11, losing Neo4j still loses the weights. Keep a backup of Neo4j if they matter.

### Concurrent processing and failures

Each source is reconciled while its row is locked, with the same lock that claims chunks for a retry or a recovery. A manual retry of that source waits for it. A source with chunks in `PENDING` or `PROCESSING` is skipped and counted as `busy`; run the command again for it when its processing ends.

The log has one line for each source, with its position, counts, and duration, and a summary at the end. A failure in one source does not stop the others: run the command again with `--source` for each one that failed. After three failures in a row the command stops, because a database is probably down, and the summary has the `resumeAfter` to continue from. If the process was killed, use the last source in the log. Repeating sources already done is safe.

### Undoing

There is no undo command. The graph is derived, so running the command again always leads back to what PostgreSQL has. To be able to return to the exact previous graph, back up the Neo4j volume before the run.

## Recovery and operator limitations

Differences between PostgreSQL and Neo4j are not detected automatically: an operator has to run [`graph-rebuild`](#rebuilding-the-graph). Source progress is observable through `GET /sources/progress`. Processing abandoned by a restart is resumed automatically, and failed chunks are retried automatically up to a limit. The authenticated owner can retry them at any time with `POST /sources/{sourceId}/retry`.

Investigate failed enrichment through application logs and database state. Do not present restart or re-upload as a supported recovery procedure.

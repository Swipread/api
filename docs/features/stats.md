# Dashboard figures

Figures for the administration's dashboard, and the health of the pipeline. Code: `swipread.api.stats`.

| Endpoint | Code |
| --- | --- |
| `GET /v1/admin/stats` | `AdminStatsController`, `StatsService.stats` |
| `GET /v1/admin/status` | `AdminStatusController`, `StatusService.status` |

The per-source ingestion health lives with the sources (`articleStats` in `GET /v1/admin/sources`, see [Sources](sources.md)).

## What is counted

**Administrators are left out** of every figure except `readers.admins`: an admin testing the feed would otherwise weigh heavily while readers are few. Every query joins `app.users` on `role = 'READER'`.

| Field | Source | Rule |
| --- | --- | --- |
| `readers.total`, `readers.unverified` | `app.users` | Reader accounts; `email_verified_at` is null |
| `newReaders` | `app.users.created_at` | Created in the period |
| `activeReaders` | `app.events` | At least one `view` event in the period (a card that stayed on screen), not just an impression |
| `viewed`, `opened`, `read` | `app.events` (`view`, `open`, `read`) | Distinct reader–article pairs, so a re-view counts once and the rates opened / viewed and read / opened make sense. The web computes the rates |
| `liked`, `saved`, `hidden` | `app.user_articles` (`liked_at`, `saved_at`, `hidden_at`) | Current state: a like withdrawn since no longer counts |
| `shared` | `app.events` (`share`) | Every share event |
| `daily` | `app.events` (`open`, `read`) | Distinct pairs per day, the last 30 days, oldest first, days zero-filled |

**Periods.** `last7Days` and `last30Days` are rolling (from now minus 7 or 30 days). The `daily` days are calendar days in **Europe/Paris** (`StatsService.ZONE`), the readers' time, today included and last.

**Consistency.** The queries run in one read-only `REPEATABLE READ` transaction, so all the figures come from the same snapshot.

**Cost.** Events are kept without age limit (erased with their account) and partitioned by month on `occurred_at`; the queries read only the partitions of the last 30 days. No index serves them on `occurred_at` alone: fine at today's volume, the first thing to add if the dashboard gets slow.

## Pipeline status

`GET /v1/admin/status`, in one read-only `REPEATABLE READ` transaction:

| Group | Source | Rule |
| --- | --- | --- |
| `ingestion` | `app.sources`, `app.source_topics`, `app.articles` | Active sources; failing = `last_error` set; without topics (skipped by the ingestion); `lastReadAt` = latest `last_fetched_at`; articles ingested in the last 24 hours, any source |
| `feedLast24Hours`, `feedLast7Days` | `app.events` (`impression`) | Distinct reader–article pairs shown to readers (admins left out); `fromRecommendations` = those whose `request_id` is a recommendation batch, not `fallback` (`FeedOrigin.FALLBACK_REASON`). Impressions without `request_id` are ignored |
| `mail` | `app.mail_outbox` | Sent mails are deleted, so `pending` = rows not given up; `oldestPendingAt` = their oldest `created_at`; `failedLast7Days` = `failed_at` in the last 7 days (given-up rows are purged after 7 days) |

**Why not ask the recommender.** The share of the feed it served is measured from the events the API already stores, so the status needs no call to the recommendation service and no change to the backend / recommender contract (user's choice, 2026-11-27). It also says what readers actually received, which a health check would not.

## Tests

`AdminStatsIntegrationTest` compares two readings taken before and after its own data (the test database is shared), covering admins left out, the 7 / 30-day boundary, re-views counted once, withdrawn reactions, and the day of an event in Paris time; and 403 / 401 for readers and anonymous calls. `AdminStatusIntegrationTest` does the same for the status: a failing source without topics, reco and fallback impressions (re-shown pairs counted once, admins left out), a pending and a given-up mail (the pending one is dated 2100 so the relay never sends it; the reader's own verification mail may also be pending, hence a range). `AdminSourcesIntegrationTest` checks `articleStats` on the list and on `PATCH`. Bruno and Postman: « Dashboard stats » and « Pipeline status » in `09-admin`, and `articleStats` in « List sources ».

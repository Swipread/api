# Dashboard figures

Figures for the administration's dashboard. Code: `swipread.api.stats`.

| Endpoint | Code |
| --- | --- |
| `GET /v1/admin/stats` | `AdminStatsController`, `StatsService.stats` |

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

## Tests

`AdminStatsIntegrationTest` compares two readings taken before and after its own data (the test database is shared), covering admins left out, the 7 / 30-day boundary, re-views counted once, withdrawn reactions, and the day of an event in Paris time; and 403 / 401 for readers and anonymous calls. Bruno and Postman: « Dashboard stats » in `09-admin`.

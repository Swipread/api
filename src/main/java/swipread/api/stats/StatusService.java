package swipread.api.stats;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import swipread.api.feed.FeedOrigin;
import swipread.api.stats.dto.AdminStatusResponse;
import swipread.api.stats.dto.AdminStatusResponse.FeedServed;
import swipread.api.stats.dto.AdminStatusResponse.IngestionStatus;
import swipread.api.stats.dto.AdminStatusResponse.MailStatus;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * État de la chaîne pour l'admin : ingestion, origine du fil servi aux lecteurs, file des mails.
 */
@Service
class StatusService {

    private final JdbcTemplate jdbc;
    private final Clock clock;

    StatusService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    AdminStatusResponse status() {
        Instant now = clock.instant();
        return new AdminStatusResponse(now, ingestion(now), feed(now.minus(Duration.ofHours(24))),
                feed(now.minus(Duration.ofDays(7))), mail(now));
    }

    private IngestionStatus ingestion(Instant now) {
        return jdbc.queryForObject("""
                SELECT count(*) AS active,
                       count(*) FILTER (WHERE s.last_error IS NOT NULL) AS failing,
                       count(*) FILTER (WHERE NOT EXISTS (SELECT 1 FROM app.source_topics st WHERE st.source_id = s.id))
                           AS without_topics,
                       max(s.last_fetched_at) AS last_read_at,
                       (SELECT count(*) FROM app.articles WHERE ingested_at >= ?) AS recent
                FROM app.sources s
                WHERE s.active
                """, (rs, i) -> {
            Timestamp lastRead = rs.getTimestamp("last_read_at");
            return new IngestionStatus(rs.getLong("active"), rs.getLong("failing"), rs.getLong("without_topics"),
                    lastRead == null ? null : lastRead.toInstant(), rs.getLong("recent"));
        }, Timestamp.from(now.minus(Duration.ofHours(24))));
    }

    // Chaque article du fil porte le requestId de son lot ; le fil de repli porte « fallback ».
    private FeedServed feed(Instant since) {
        return jdbc.queryForObject("""
                SELECT count(DISTINCT e.user_id || ' ' || e.article_id) AS shown,
                       count(DISTINCT e.user_id || ' ' || e.article_id) FILTER (WHERE e.request_id <> ?) AS from_reco
                FROM app.events e
                JOIN app.users u ON u.id = e.user_id AND u.role = 'READER'
                WHERE e.type = 'impression' AND e.request_id IS NOT NULL AND e.occurred_at >= ?
                """, (rs, i) -> new FeedServed(rs.getLong("shown"), rs.getLong("from_reco")),
                FeedOrigin.FALLBACK_REASON, Timestamp.from(since));
    }

    private MailStatus mail(Instant now) {
        return jdbc.queryForObject("""
                SELECT count(*) FILTER (WHERE failed_at IS NULL) AS pending,
                       min(created_at) FILTER (WHERE failed_at IS NULL) AS oldest,
                       count(*) FILTER (WHERE failed_at >= ?) AS failed
                FROM app.mail_outbox
                """, (rs, i) -> {
            Timestamp oldest = rs.getTimestamp("oldest");
            return new MailStatus(rs.getLong("pending"), oldest == null ? null : oldest.toInstant(), rs.getLong("failed"));
        }, Timestamp.from(now.minus(Duration.ofDays(7))));
    }
}

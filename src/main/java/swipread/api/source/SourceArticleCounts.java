package swipread.api.source;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import swipread.api.source.dto.SourceArticleStats;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Santé de l'ingestion par source : articles des 7 derniers jours, trop courts ou comptés sur leur seul résumé.
 */
@Repository
class SourceArticleCounts {

    /** En dessous, un article compté sur sa page est presque toujours une vidéo, un direct ou une brève. */
    static final int SHORT_WORDS = 150;

    private static final String SELECT = """
            SELECT source_id,
                   count(*) FILTER (WHERE ingested_at >= ?) AS recent,
                   count(*) FILTER (WHERE ingested_at >= ? AND NOT word_count_from_summary AND word_count < ?) AS short,
                   count(*) FILTER (WHERE ingested_at >= ? AND word_count_from_summary) AS summary_only,
                   max(ingested_at) AS last_ingested_at
            FROM app.articles
            """;

    private final JdbcTemplate jdbc;

    SourceArticleCounts(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Map<Integer, SourceArticleStats> all(Instant since) {
        Timestamp from = Timestamp.from(since);
        Map<Integer, SourceArticleStats> bySource = new HashMap<>();
        jdbc.query(SELECT + " GROUP BY source_id", rs -> {
            bySource.put(rs.getInt("source_id"), stats(rs));
        }, from, from, SHORT_WORDS, from);
        return bySource;
    }

    SourceArticleStats of(int sourceId, Instant since) {
        Timestamp from = Timestamp.from(since);
        return jdbc.query(SELECT + " WHERE source_id = ? GROUP BY source_id",
                        (rs, i) -> stats(rs), from, from, SHORT_WORDS, from, sourceId)
                .stream().findFirst().orElse(SourceArticleStats.NONE);
    }

    private static SourceArticleStats stats(ResultSet rs) throws SQLException {
        Timestamp last = rs.getTimestamp("last_ingested_at");
        return new SourceArticleStats(rs.getLong("recent"), rs.getLong("short"), rs.getLong("summary_only"),
                last == null ? null : last.toInstant());
    }
}

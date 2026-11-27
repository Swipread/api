package swipread.api.stats;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import swipread.api.stats.dto.AdminStatsResponse;
import swipread.api.stats.dto.DailyReading;
import swipread.api.stats.dto.PeriodStats;
import swipread.api.stats.dto.ReaderTotals;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Chiffres du tableau de bord. Les administrateurs sont exclus de tout, sauf de leur propre total.
 */
@Service
class StatsService {

    /** Les jours de la courbe sont ceux des lecteurs, en France. */
    static final ZoneId ZONE = ZoneId.of("Europe/Paris");
    static final int DAYS = 30;

    private final JdbcTemplate jdbc;
    private final Clock clock;

    StatsService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    // Une seule transaction : tous les chiffres viennent du même instantané.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    AdminStatsResponse stats() {
        Instant now = clock.instant();
        return new AdminStatsResponse(now, readers(),
                period(now.minus(Duration.ofDays(7))),
                period(now.minus(Duration.ofDays(DAYS))),
                daily(LocalDate.ofInstant(now, ZONE)));
    }

    private ReaderTotals readers() {
        return jdbc.queryForObject("""
                SELECT count(*) FILTER (WHERE role = 'READER') AS total,
                       count(*) FILTER (WHERE role = 'READER' AND email_verified_at IS NULL) AS unverified,
                       count(*) FILTER (WHERE role = 'ADMIN') AS admins
                FROM app.users
                """, (rs, i) -> new ReaderTotals(rs.getLong("total"), rs.getLong("unverified"), rs.getLong("admins")));
    }

    private PeriodStats period(Instant since) {
        Timestamp from = Timestamp.from(since);
        long newReaders = jdbc.queryForObject(
                "SELECT count(*) FROM app.users WHERE role = 'READER' AND created_at >= ?", Long.class, from);
        // Vus, ouverts et lus : chaque couple lecteur-article ne compte qu'une fois, pour que les taux aient un sens.
        long[] reading = jdbc.queryForObject("""
                SELECT count(DISTINCT e.user_id) FILTER (WHERE e.type = 'view') AS active,
                       count(DISTINCT e.user_id || ' ' || e.article_id) FILTER (WHERE e.type = 'view') AS viewed,
                       count(DISTINCT e.user_id || ' ' || e.article_id) FILTER (WHERE e.type = 'open') AS opened,
                       count(DISTINCT e.user_id || ' ' || e.article_id) FILTER (WHERE e.type = 'read') AS read,
                       count(*) FILTER (WHERE e.type = 'share') AS shared
                FROM app.events e
                JOIN app.users u ON u.id = e.user_id AND u.role = 'READER'
                WHERE e.occurred_at >= ?
                """, (rs, i) -> new long[]{rs.getLong("active"), rs.getLong("viewed"), rs.getLong("opened"),
                rs.getLong("read"), rs.getLong("shared")}, from);
        // Réactions d'après l'état actuel : un j'aime retiré ne compte plus.
        long[] reactions = jdbc.queryForObject("""
                SELECT count(*) FILTER (WHERE ua.liked_at >= ?) AS liked,
                       count(*) FILTER (WHERE ua.saved_at >= ?) AS saved,
                       count(*) FILTER (WHERE ua.hidden_at >= ?) AS hidden
                FROM app.user_articles ua
                JOIN app.users u ON u.id = ua.user_id AND u.role = 'READER'
                """, (rs, i) -> new long[]{rs.getLong("liked"), rs.getLong("saved"), rs.getLong("hidden")},
                from, from, from);
        return new PeriodStats(newReaders, reading[0], reading[1], reading[2], reading[3],
                reactions[0], reactions[1], reading[4], reactions[2]);
    }

    private List<DailyReading> daily(LocalDate today) {
        LocalDate first = today.minusDays(DAYS - 1);
        Timestamp from = Timestamp.from(first.atStartOfDay(ZONE).toInstant());
        Map<LocalDate, long[]> byDay = new HashMap<>();
        jdbc.query("""
                SELECT (e.occurred_at AT TIME ZONE ?)::date AS day,
                       count(DISTINCT e.user_id || ' ' || e.article_id) FILTER (WHERE e.type = 'open') AS opened,
                       count(DISTINCT e.user_id || ' ' || e.article_id) FILTER (WHERE e.type = 'read') AS read
                FROM app.events e
                JOIN app.users u ON u.id = e.user_id AND u.role = 'READER'
                WHERE e.occurred_at >= ? AND e.type IN ('open', 'read')
                GROUP BY 1
                """, rs -> {
            Date day = rs.getDate("day");
            byDay.put(day.toLocalDate(), new long[]{rs.getLong("opened"), rs.getLong("read")});
        }, ZONE.getId(), from);
        List<DailyReading> days = new ArrayList<>(DAYS);
        for (LocalDate day = first; !day.isAfter(today); day = day.plusDays(1)) {
            long[] counts = byDay.getOrDefault(day, new long[2]);
            days.add(new DailyReading(day, counts[0], counts[1]));
        }
        return days;
    }
}

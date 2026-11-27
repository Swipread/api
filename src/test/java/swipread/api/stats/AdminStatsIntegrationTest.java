package swipread.api.stats;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import swipread.api.IntegrationTest;
import swipread.api.feed.TestArticles;
import tools.jackson.databind.JsonNode;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * La base est partagée entre les tests : on compare deux relevés, avant et après les données ajoutées ici.
 */
class AdminStatsIntegrationTest extends IntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void countsReadersReadingAndReactionsLeavingAdminsOut() throws Exception {
        RegisteredUser admin = loginAdmin();
        TestArticles.seed(jdbc, 3);
        JsonNode before = stats(admin);

        RegisteredUser reader = registerUser();
        Instant now = Instant.now();
        Instant yesterday = now.minus(Duration.ofDays(1));
        Instant tenDaysAgo = now.minus(Duration.ofDays(10));
        // a_it0001 vu deux fois (compte une fois), ouvert et lu hier ; a_it0002 vu il y a 10 jours ; un partage
        event(reader, "view", "a_it0001", yesterday);
        event(reader, "view", "a_it0001", yesterday.plusSeconds(60));
        event(reader, "open", "a_it0001", yesterday.plusSeconds(90));
        event(reader, "read", "a_it0001", yesterday.plusSeconds(400));
        event(reader, "view", "a_it0002", tenDaysAgo);
        event(reader, "share", "a_it0001", now.minusSeconds(30));
        // Les réactions viennent de l'état actuel des articles du lecteur
        jdbc.update("""
                INSERT INTO app.user_articles (user_id, article_id, first_seen_at, liked_at, saved_at, hidden_at)
                VALUES (?, 'a_it0001', ?, ?, NULL, NULL), (?, 'a_it0002', ?, NULL, ?, NULL), (?, 'a_it0003', ?, NULL, NULL, ?)
                """, reader.userId(), ts(yesterday), ts(yesterday), reader.userId(), ts(tenDaysAgo), ts(tenDaysAgo),
                reader.userId(), ts(yesterday), ts(yesterday));
        // L'activité de l'administrateur n'entre dans aucun chiffre
        event(admin, "view", "a_it0003", yesterday);
        event(admin, "open", "a_it0003", yesterday);

        JsonNode after = stats(admin);

        assertThat(delta(before, after, "readers", "total")).isEqualTo(1);
        assertThat(delta(before, after, "readers", "unverified")).isEqualTo(1);
        assertThat(delta(before, after, "readers", "admins")).isZero();

        assertThat(delta(before, after, "last7Days", "newReaders")).isEqualTo(1);
        assertThat(delta(before, after, "last7Days", "activeReaders")).isEqualTo(1);
        assertThat(delta(before, after, "last7Days", "viewed")).isEqualTo(1);
        assertThat(delta(before, after, "last7Days", "opened")).isEqualTo(1);
        assertThat(delta(before, after, "last7Days", "read")).isEqualTo(1);
        assertThat(delta(before, after, "last7Days", "shared")).isEqualTo(1);
        assertThat(delta(before, after, "last7Days", "liked")).isEqualTo(1);
        assertThat(delta(before, after, "last7Days", "saved")).isZero();
        assertThat(delta(before, after, "last7Days", "hidden")).isEqualTo(1);

        // Sur 30 jours, la vue et la sauvegarde d'il y a 10 jours comptent aussi
        assertThat(delta(before, after, "last30Days", "viewed")).isEqualTo(2);
        assertThat(delta(before, after, "last30Days", "saved")).isEqualTo(1);
        assertThat(delta(before, after, "last30Days", "activeReaders")).isEqualTo(1);

        // Courbe : 30 jours, aujourd'hui en dernier ; l'ouverture et la lecture d'hier sont sur leur jour
        JsonNode daily = after.get("daily");
        assertThat(daily).hasSize(30);
        assertThat(daily.get(29).get("date").asString()).isEqualTo(LocalDate.now(StatsService.ZONE).toString());
        String day = LocalDate.ofInstant(yesterday, StatsService.ZONE).toString();
        assertThat(dayValue(after, day, "opened") - dayValue(before, day, "opened")).isEqualTo(1);
        assertThat(dayValue(after, day, "read") - dayValue(before, day, "read")).isEqualTo(1);
    }

    @Test
    void readersCannotSeeTheStats() throws Exception {
        RegisteredUser reader = registerUser();
        mvc.perform(get("/v1/admin/stats").header("Authorization", reader.bearer())).andExpect(status().isForbidden());
        mvc.perform(get("/v1/admin/stats")).andExpect(status().isUnauthorized());
    }

    private JsonNode stats(RegisteredUser admin) throws Exception {
        return json.readTree(mvc.perform(get("/v1/admin/stats").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private void event(RegisteredUser user, String type, String articleId, Instant at) {
        jdbc.update("""
                INSERT INTO app.events (event_id, user_id, session_id, type, article_id, occurred_at)
                VALUES (?, ?, 's_stats', ?, ?, ?)
                """, "e_" + UUID.randomUUID(), user.userId(), type, articleId, ts(at));
    }

    private static Timestamp ts(Instant at) {
        return Timestamp.from(at);
    }

    private static long delta(JsonNode before, JsonNode after, String group, String field) {
        return after.get(group).get(field).asLong() - before.get(group).get(field).asLong();
    }

    private static long dayValue(JsonNode stats, String date, String field) {
        for (JsonNode day : stats.get("daily")) {
            if (day.get("date").asString().equals(date)) {
                return day.get(field).asLong();
            }
        }
        throw new AssertionError("No day " + date);
    }
}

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
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base partagée : comme pour les chiffres, on compare deux relevés, avant et après les données ajoutées ici.
 */
class AdminStatusIntegrationTest extends IntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void reportsIngestionFeedOriginAndMailQueue() throws Exception {
        RegisteredUser admin = loginAdmin();
        TestArticles.seed(jdbc, 3);
        JsonNode before = readStatus(admin);

        // Une source active en échec, sans thème
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        jdbc.update("""
                INSERT INTO app.sources (name, site_url, feed_url, language, active, last_fetched_at, last_error)
                VALUES ('Failing', 'https://failing.example.org', ?, 'fr', true, now() - interval '1 hour', 'HTTP 503')
                """, "https://failing.example.org/" + suffix + "/rss");

        // Fil d'un lecteur : deux articles de la reco (l'un affiché deux fois), un du repli, un autre du repli il y a 3 jours
        RegisteredUser reader = registerUser();
        Instant now = Instant.now();
        impression(reader, "a_it0001", "r_" + suffix, now.minusSeconds(600));
        impression(reader, "a_it0001", "r_" + suffix, now.minusSeconds(500));
        impression(reader, "a_it0002", "r_" + suffix, now.minusSeconds(400));
        impression(reader, "a_it0003", "fallback", now.minusSeconds(300));
        impression(reader, "a_it0003", "fallback", now.minus(Duration.ofDays(3)));
        // L'administrateur n'entre pas dans les chiffres du fil
        impression(admin, "a_it0001", "r_admin", now.minusSeconds(200));

        // Un mail en attente (pas avant 2100, le relais ne l'enverra pas) et un mail abandonné hier. PostgreSQL garde
        // la microseconde en arrondissant : l'instant est tronqué pour que la relecture ne tombe pas après lui.
        Instant queuedAt = now.minus(Duration.ofDays(2)).truncatedTo(ChronoUnit.MICROS);
        jdbc.update("""
                INSERT INTO app.mail_outbox (recipient, subject, text_body, html_body, created_at, next_attempt_at)
                VALUES ('status@example.org', 'S', 'T', 'H', ?, '2100-01-01')
                """, Timestamp.from(queuedAt));
        jdbc.update("""
                INSERT INTO app.mail_outbox (recipient, subject, text_body, html_body, attempts, next_attempt_at,
                                             last_error, failed_at)
                VALUES ('status@example.org', 'S', 'T', 'H', 8, '2100-01-01', 'Refused', now() - interval '1 day')
                """);

        // Le mail dû en 2100 bloquerait le test du relais, qui attend une file vide : il part même si une
        // assertion échoue.
        try {
            JsonNode after = readStatus(admin);

            assertThat(delta(before, after, "ingestion", "activeSources")).isEqualTo(1);
            assertThat(delta(before, after, "ingestion", "failingSources")).isEqualTo(1);
            assertThat(delta(before, after, "ingestion", "sourcesWithoutTopics")).isEqualTo(1);
            assertThat(after.get("ingestion").get("lastReadAt").isNull()).isFalse();

            assertThat(delta(before, after, "feedLast24Hours", "shown")).isEqualTo(3);
            assertThat(delta(before, after, "feedLast24Hours", "fromRecommendations")).isEqualTo(2);
            // Sur 7 jours, l'affichage d'il y a 3 jours concerne un couple lecteur-article déjà compté
            assertThat(delta(before, after, "feedLast7Days", "shown")).isEqualTo(3);

            // Au moins le nôtre : l'inscription du lecteur met aussi en file un mail de vérification, peut-être déjà parti
            assertThat(delta(before, after, "mail", "pending")).isBetween(1L, 2L);
            assertThat(delta(before, after, "mail", "failedLast7Days")).isEqualTo(1);
            assertThat(Instant.parse(after.get("mail").get("oldestPendingAt").asString())).isBeforeOrEqualTo(queuedAt);
        } finally {
            jdbc.update("DELETE FROM app.mail_outbox WHERE recipient = 'status@example.org'");
        }
    }

    @Test
    void readersCannotSeeTheStatus() throws Exception {
        mvc.perform(get("/v1/admin/status").header("Authorization", registerUser().bearer()))
                .andExpect(status().isForbidden());
    }

    private JsonNode readStatus(RegisteredUser admin) throws Exception {
        return json.readTree(mvc.perform(get("/v1/admin/status").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private void impression(RegisteredUser user, String articleId, String requestId, Instant at) {
        jdbc.update("""
                INSERT INTO app.events (event_id, user_id, session_id, type, article_id, request_id, occurred_at)
                VALUES (?, ?, 's_status', 'impression', ?, ?, ?)
                """, "e_" + UUID.randomUUID(), user.userId(), articleId, requestId, Timestamp.from(at));
    }

    private static long delta(JsonNode before, JsonNode after, String group, String field) {
        return after.get(group).get(field).asLong() - before.get(group).get(field).asLong();
    }
}

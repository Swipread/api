package swipread.api.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import swipread.api.IntegrationTest;
import swipread.api.Mailpit;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminUsersIntegrationTest extends IntegrationTest {

    @Value("${mailpit.api-url}")
    private String mailpitUrl;

    private Mailpit mailpit;

    @BeforeEach
    void setUp() {
        mailpit = new Mailpit(mailpitUrl);
    }

    @Test
    void listsAndSearchesAccountsNewestFirst() throws Exception {
        RegisteredUser admin = loginAdmin();
        String tag = UUID.randomUUID().toString().substring(0, 8);
        Account first = register("first-" + tag + "@example.org", "Première " + tag);
        Account second = register("second-" + tag + "@example.org", "Seconde " + tag);

        // La recherche porte sur l'adresse et le nom, sans tenir compte de la casse ; les plus récents d'abord
        mvc.perform(get("/v1/admin/users").param("q", tag.toUpperCase()).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(second.userId()))
                .andExpect(jsonPath("$.items[0].email").value(second.email()))
                .andExpect(jsonPath("$.items[0].displayName").value("Seconde " + tag))
                .andExpect(jsonPath("$.items[0].role").value("READER"))
                .andExpect(jsonPath("$.items[0].emailVerified").value(false))
                .andExpect(jsonPath("$.items[0].openedArticles").value(0))
                .andExpect(jsonPath("$.items[0].lastActiveAt").doesNotExist())
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
        mvc.perform(get("/v1/admin/users").param("q", "Première " + tag).header("Authorization", admin.bearer()))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first.userId()));
        // « % » et « _ » sont cherchés tels quels
        mvc.perform(get("/v1/admin/users").param("q", "%" + tag).header("Authorization", admin.bearer()))
                .andExpect(jsonPath("$.items.length()").value(0));

        // Pagination : une page d'un compte, puis la suivante
        JsonNode page = read(mvc.perform(get("/v1/admin/users").param("q", tag).param("limit", "1")
                .header("Authorization", admin.bearer())).andReturn().getResponse().getContentAsString());
        assertThat(page.get("items").get(0).get("id").asString()).isEqualTo(second.userId());
        mvc.perform(get("/v1/admin/users").param("q", tag).param("limit", "1")
                        .param("cursor", page.get("nextCursor").asString()).header("Authorization", admin.bearer()))
                .andExpect(jsonPath("$.items[0].id").value(first.userId()))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
        mvc.perform(get("/v1/admin/users").param("cursor", "nope").header("Authorization", admin.bearer()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aRoleChangeAppliesFromTheAccountsNextRequest() throws Exception {
        RegisteredUser admin = loginAdmin();
        Account account = register("promoted-" + UUID.randomUUID() + "@example.org", "Promue");

        mvc.perform(patch("/v1/admin/users/" + account.userId()).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
        // Le token de lecteur ne vaut plus : un nouveau token porte le rôle administrateur
        mvc.perform(get("/v1/me").header("Authorization", "Bearer " + account.token()))
                .andExpect(status().isUnauthorized());
        String adminToken = login(account.email());
        mvc.perform(get("/v1/admin/users").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        // Repassée lectrice : refusée dès sa requête suivante
        mvc.perform(patch("/v1/admin/users/" + account.userId()).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"READER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("READER"));
        mvc.perform(get("/v1/admin/users").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/v1/admin/users").header("Authorization", "Bearer " + login(account.email())))
                .andExpect(status().isForbidden());
    }

    @Test
    void anAdminCannotChangeOrDeleteTheirOwnAccountHere() throws Exception {
        RegisteredUser admin = loginAdmin();
        mvc.perform(patch("/v1/admin/users/" + admin.userId()).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"READER\"}"))
                .andExpect(status().isConflict());
        mvc.perform(delete("/v1/admin/users/" + admin.userId()).header("Authorization", admin.bearer()))
                .andExpect(status().isConflict());
        mvc.perform(patch("/v1/admin/users/u_unknown").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"ADMIN\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/v1/admin/users/u_unknown").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\": \"OWNER\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("/v1/admin/users/u_unknown").header("Authorization", admin.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void deletingAnAccountErasesItAndTellsThePerson() throws Exception {
        RegisteredUser admin = loginAdmin();
        Account account = register("deleted-" + UUID.randomUUID() + "@example.org", "Supprimée");

        mvc.perform(delete("/v1/admin/users/" + account.userId()).header("Authorization", admin.bearer()))
                .andExpect(status().isNoContent());

        mvc.perform(get("/v1/me").header("Authorization", "Bearer " + account.token()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/v1/admin/users").param("q", account.email()).header("Authorization", admin.bearer()))
                .andExpect(jsonPath("$.items.length()").value(0));
        String text = mailpit.awaitText(account.email(), "Votre compte Swipread a été supprimé");
        assertThat(text).contains("Bonjour Supprimée,").contains("supprimé par l'équipe");
    }

    @Test
    void readersCannotManageAccounts() throws Exception {
        RegisteredUser reader = registerUser();
        mvc.perform(get("/v1/admin/users").header("Authorization", reader.bearer())).andExpect(status().isForbidden());
        mvc.perform(delete("/v1/admin/users/" + reader.userId()).header("Authorization", reader.bearer()))
                .andExpect(status().isForbidden());
    }

    private record Account(String userId, String email, String token) {
    }

    private Account register(String email, String displayName) throws Exception {
        JsonNode node = read(mvc.perform(post("/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "password123", "displayName": "%s"}
                                """.formatted(email, displayName)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        return new Account(node.get("userId").asString(), email, node.get("accessToken").asString());
    }

    private String login(String email) throws Exception {
        return read(mvc.perform(post("/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "password123"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("accessToken").asString();
    }

    private JsonNode read(String body) {
        return json.readTree(body);
    }
}

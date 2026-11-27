package swipread.api.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import swipread.api.common.ApiException;
import swipread.api.mail.MailMessage;
import swipread.api.mail.MailTemplate;
import swipread.api.user.dto.AdminUserResponse;
import swipread.api.user.dto.AdminUsersPageResponse;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Locale;

/**
 * Gestion des comptes par l'administration : liste, rôle, suppression. Un administrateur ne change jamais son propre
 * rôle et ne se supprime pas par ici : il reste donc toujours au moins un administrateur.
 */
@Service
public class AdminUserService {

    private static final Logger log = LoggerFactory.getLogger(AdminUserService.class);

    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final UserService userService;

    AdminUserService(JdbcTemplate jdbc, UserRepository users, UserService userService) {
        this.jdbc = jdbc;
        this.users = users;
        this.userService = userService;
    }

    /**
     * Les plus récents d'abord ; q cherche dans l'adresse et le nom affiché, sans tenir compte de la casse.
     */
    @Transactional(readOnly = true)
    public AdminUsersPageResponse page(String query, String cursor, int limit) {
        ArticleCursor after = cursor == null ? null : ArticleCursor.decode(cursor);
        Timestamp afterAt = after == null ? null : Timestamp.from(after.at());
        String pattern = query == null || query.isBlank() ? null : "%" + escapeLike(query.strip().toLowerCase(Locale.ROOT)) + "%";
        List<AdminUserResponse> rows = jdbc.query("""
                        SELECT u.id, u.email, u.display_name, u.created_at, u.role, u.email_verified_at IS NOT NULL AS verified,
                               (SELECT max(e.occurred_at) FROM app.events e WHERE e.user_id = u.id) AS last_active_at,
                               (SELECT count(*) FROM app.user_articles ua WHERE ua.user_id = u.id AND ua.opened_at IS NOT NULL)
                                   AS opened
                        FROM app.users u
                        WHERE (?::text IS NULL OR lower(u.email) LIKE ? OR lower(u.display_name) LIKE ?)
                          AND (?::timestamptz IS NULL OR (u.created_at, u.id) < (?::timestamptz, ?))
                        ORDER BY u.created_at DESC, u.id DESC
                        LIMIT ?
                        """, AdminUserService::row,
                pattern, pattern, pattern, afterAt, afterAt, after == null ? null : after.articleId(), limit + 1);
        boolean more = rows.size() > limit;
        List<AdminUserResponse> items = more ? rows.subList(0, limit) : rows;
        String next = more
                ? new ArticleCursor(items.getLast().createdAt(), items.getLast().id()).encode()
                : null;
        return new AdminUsersPageResponse(items, next);
    }

    @Transactional
    public AdminUserResponse changeRole(String adminId, String userId, Role role) {
        if (adminId.equals(userId)) {
            throw ApiException.conflict("You cannot change your own role");
        }
        User user = userService.get(userId);
        if (user.getRole() != role) {
            user.changeRole(role);
            users.flush();
            log.info("Admin {} set the role of {} to {}", adminId, userId, role);
        }
        return one(userId);
    }

    public void delete(String adminId, String userId) {
        if (adminId.equals(userId)) {
            throw ApiException.conflict("Delete your own account from your profile");
        }
        userService.deleteByAdmin(userId, AdminUserService::deletedNotice);
        log.info("Admin {} deleted the account {}", adminId, userId);
    }

    private AdminUserResponse one(String userId) {
        return jdbc.queryForObject("""
                SELECT u.id, u.email, u.display_name, u.created_at, u.role, u.email_verified_at IS NOT NULL AS verified,
                       (SELECT max(e.occurred_at) FROM app.events e WHERE e.user_id = u.id) AS last_active_at,
                       (SELECT count(*) FROM app.user_articles ua WHERE ua.user_id = u.id AND ua.opened_at IS NOT NULL)
                           AS opened
                FROM app.users u WHERE u.id = ?
                """, AdminUserService::row, userId);
    }

    static MailMessage deletedNotice(User user) {
        return new MailTemplate("Votre compte Swipread a été supprimé",
                List.of("Bonjour " + user.getDisplayName() + ",",
                        "Votre compte Swipread a été supprimé par l'équipe, avec vos centres d'intérêt, vos articles "
                                + "sauvegardés et votre historique de lecture. Vous ne pouvez plus vous connecter avec "
                                + "cette adresse.",
                        "Vous pouvez créer un nouveau compte à tout moment."),
                null,
                "Ce message vous est envoyé une seule fois, à la suppression du compte.")
                .to(user.getEmail());
    }

    private static AdminUserResponse row(ResultSet rs, int i) throws SQLException {
        Timestamp lastActive = rs.getTimestamp("last_active_at");
        return new AdminUserResponse(rs.getString("id"), rs.getString("email"), rs.getString("display_name"),
                rs.getTimestamp("created_at").toInstant(), Role.valueOf(rs.getString("role")), rs.getBoolean("verified"),
                lastActive == null ? null : lastActive.toInstant(), rs.getLong("opened"));
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}

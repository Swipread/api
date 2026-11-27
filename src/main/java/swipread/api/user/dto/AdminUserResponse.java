package swipread.api.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import swipread.api.user.Role;

import java.time.Instant;

public record AdminUserResponse(String id, String email, String displayName, Instant createdAt, Role role,
                                boolean emailVerified,
                                @Schema(description = "Latest event of the account (view, open, like…); omitted if none")
                                Instant lastActiveAt,
                                @Schema(description = "Articles the account opened at their publisher") long openedArticles) {
}

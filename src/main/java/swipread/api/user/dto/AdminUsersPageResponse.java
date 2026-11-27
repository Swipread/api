package swipread.api.user.dto;

import java.util.List;

/**
 * nextCursor est absent quand il n'y a plus de page.
 */
public record AdminUsersPageResponse(List<AdminUserResponse> items, String nextCursor) {
}

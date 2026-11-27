package swipread.api.user.dto;

import jakarta.validation.constraints.NotNull;
import swipread.api.user.Role;

public record UpdateUserRoleRequest(@NotNull Role role) {
}

package swipread.api.user;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import swipread.api.security.CurrentUserId;
import swipread.api.user.dto.AdminUserResponse;
import swipread.api.user.dto.AdminUsersPageResponse;
import swipread.api.user.dto.UpdateUserRoleRequest;

@RestController
@RequestMapping("/v1/admin/users")
@Tag(name = "Admin")
class AdminUserController {

    private final AdminUserService service;

    AdminUserController(AdminUserService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Accounts, newest first; q searches the email and the display name")
    AdminUsersPageResponse list(@RequestParam(required = false) String q,
                                @RequestParam(required = false) String cursor,
                                @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return service.page(q, cursor, limit);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Change the role of an account (not your own); it applies from the account's next request")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Unknown account")
    @ApiResponse(responseCode = "409", description = "Your own account")
    AdminUserResponse changeRole(@CurrentUserId String adminId, @PathVariable String id,
                                 @Valid @RequestBody UpdateUserRoleRequest request) {
        return service.changeRole(adminId, id, request.role());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete an account and its personal data (not your own); the person is told by mail")
    @ApiResponse(responseCode = "204", description = "Account deleted")
    @ApiResponse(responseCode = "404", description = "Unknown account")
    @ApiResponse(responseCode = "409", description = "Your own account")
    void delete(@CurrentUserId String adminId, @PathVariable String id) {
        service.delete(adminId, id);
    }
}

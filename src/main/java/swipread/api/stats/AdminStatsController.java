package swipread.api.stats;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import swipread.api.stats.dto.AdminStatsResponse;

@RestController
@Tag(name = "Admin")
class AdminStatsController {

    private final StatsService service;

    AdminStatsController(StatsService service) {
        this.service = service;
    }

    @GetMapping("/v1/admin/stats")
    @Operation(summary = "Dashboard figures: readers, reading and reactions over 7 and 30 days, and reading per day")
    AdminStatsResponse stats() {
        return service.stats();
    }
}

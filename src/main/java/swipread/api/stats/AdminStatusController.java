package swipread.api.stats;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import swipread.api.stats.dto.AdminStatusResponse;

@RestController
@Tag(name = "Admin")
class AdminStatusController {

    private final StatusService service;

    AdminStatusController(StatusService service) {
        this.service = service;
    }

    @GetMapping("/v1/admin/status")
    @Operation(summary = "Pipeline health: ingestion, share of the feed served by the recommendation service, mail queue")
    AdminStatusResponse status() {
        return service.status();
    }
}

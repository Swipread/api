package swipread.api.stats.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record ReaderTotals(
        @Schema(description = "Reader accounts") long total,
        @Schema(description = "Reader accounts whose email address is not verified") long unverified,
        @Schema(description = "Administrator accounts, counted apart") long admins) {
}

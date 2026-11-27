package swipread.api.stats.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Figures over a rolling period. Viewed, opened and read count each reader–article pair once.")
public record PeriodStats(
        @Schema(description = "Reader accounts created in the period") long newReaders,
        @Schema(description = "Readers with at least one view event in the period") long activeReaders,
        @Schema(description = "Articles viewed") long viewed,
        @Schema(description = "Articles opened at their publisher") long opened,
        @Schema(description = "Articles read completely (read event)") long read,
        @Schema(description = "Articles liked in the period and still liked") long liked,
        @Schema(description = "Articles saved in the period and still saved") long saved,
        @Schema(description = "Share events") long shared,
        @Schema(description = "Articles marked « not interested » in the period") long hidden) {
}

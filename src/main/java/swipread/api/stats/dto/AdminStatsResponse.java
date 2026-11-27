package swipread.api.stats.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

@Schema(description = "Dashboard figures. Administrators are left out of every figure except `readers.admins`.")
public record AdminStatsResponse(
        Instant generatedAt,
        ReaderTotals readers,
        @Schema(description = "The last 7 days, rolling") PeriodStats last7Days,
        @Schema(description = "The last 30 days, rolling") PeriodStats last30Days,
        @Schema(description = "Opened and completely read articles per day (Europe/Paris), the last 30 days, oldest first, today last")
        List<DailyReading> daily) {
}

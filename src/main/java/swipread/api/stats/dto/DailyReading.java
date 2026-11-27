package swipread.api.stats.dto;

import java.time.LocalDate;

public record DailyReading(LocalDate date, long opened, long read) {
}

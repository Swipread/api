package swipread.api.stats.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Health of the pipeline: ingestion, where the feed came from, and mail")
public record AdminStatusResponse(Instant generatedAt, IngestionStatus ingestion,
                                  @Schema(description = "Articles shown to readers (impressions) and how many came from"
                                          + " the recommendation service rather than the fallback feed")
                                  FeedServed feedLast24Hours,
                                  FeedServed feedLast7Days,
                                  MailStatus mail) {

    public record IngestionStatus(
            @Schema(description = "Active sources") long activeSources,
            @Schema(description = "Active sources whose last read failed") long failingSources,
            @Schema(description = "Active sources without topics (skipped by the ingestion)") long sourcesWithoutTopics,
            @Schema(description = "Latest successful read of an active source; null if none was ever read")
            Instant lastReadAt,
            @Schema(description = "Articles ingested in the last 24 hours") long articlesLast24Hours) {
    }

    public record FeedServed(
            @Schema(description = "Distinct reader–article impressions; administrators left out") long shown,
            @Schema(description = "Of those, articles from a recommendation batch") long fromRecommendations) {
    }

    public record MailStatus(
            @Schema(description = "Mails waiting to be sent or retried") long pending,
            @Schema(description = "When the oldest waiting mail was queued; null if none") Instant oldestPendingAt,
            @Schema(description = "Mails given up in the last 7 days") long failedLast7Days) {
    }
}

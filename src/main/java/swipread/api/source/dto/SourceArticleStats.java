package swipread.api.source.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "The source's articles ingested in the last 7 days")
public record SourceArticleStats(
        @Schema(description = "Articles ingested in the last 7 days") long last7Days,
        @Schema(description = "Of those, articles under 150 words counted on their page (videos, live pages, briefs)")
        long shortLast7Days,
        @Schema(description = "Of those, articles counted on their feed summary only (page not readable)")
        long summaryOnlyLast7Days,
        @Schema(description = "When the source's newest article was ingested; null if it has none")
        Instant lastIngestedAt) {

    public static final SourceArticleStats NONE = new SourceArticleStats(0, 0, 0, null);
}

package com.aitravel.backend.note;

import java.time.Instant;

public record FavoriteItem(NoteSummary note, Long categoryId, Instant collectedAt) {
}

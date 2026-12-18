package com.aitravel.backend.note;

import java.time.Instant;
import java.util.List;

public record NoteSummary(
		Long id,
		String authorNickname,
		String city,
		String title,
		String coverImageUrl,
		List<String> tags,
		int likeCount,
		Instant createdAt) {
}

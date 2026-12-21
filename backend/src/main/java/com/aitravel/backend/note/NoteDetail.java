package com.aitravel.backend.note;

import java.time.Instant;
import java.util.List;

public record NoteDetail(
		Long id,
		String authorNickname,
		String authorAvatarUrl,
		String city,
		String title,
		String body,
		List<String> images,
		List<String> tags,
		int likeCount,
		int commentCount,
		int collectedCount,
		boolean liked,
		boolean collected,
		Long categoryId,
		String categoryName,
		Instant createdAt) {
}

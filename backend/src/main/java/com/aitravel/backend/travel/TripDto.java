package com.aitravel.backend.travel;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record TripDto(
		long id,
		String title,
		String destination,
		int days,
		String transport,
		Map<String, Object> plan,
		List<TripSourceDto> sources,
		Instant createdAt,
		Instant updatedAt) {
}

record TripSourceDto(long noteId, String title, String city, boolean available) {
}

record TripSummaryDto(long id, String title, String destination, int days, String transport,
		Instant updatedAt, int sourceCount) {
}

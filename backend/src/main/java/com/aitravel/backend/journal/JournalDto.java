package com.aitravel.backend.journal;

import java.time.Instant;
import java.util.List;
import java.util.Map;

record JournalEntryDto(long id, Long tripId, String content, Instant occurredAt, String location,
		String type, Map<String, Object> elements, List<String> images, Instant createdAt) {
}

record JournalPageDto(List<JournalEntryDto> items, int page, int size, boolean hasMore) {
}

record CreateJournalRequest(String content, List<String> images, String occurredAt, String location,
		String type) {
}

record UpdateJournalRequest(String content, String occurredAt, String location, String type) {
}

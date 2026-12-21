package com.aitravel.backend.history;

import java.time.Instant;
import java.util.List;
import java.util.Map;

record HistorySessionSummary(long id, String title, String destination, Instant updatedAt, int messageCount) {
}

record HistoryMessage(long id, String role, String content, String kind, Map<String, Object> payload,
		Instant createdAt) {
}

record HistorySession(long id, String title, String destination, Map<String, Object> conditions,
		Instant createdAt, Instant updatedAt, List<HistoryMessage> messages) {
}

record Preference(String content, boolean enabled, Instant updatedAt) {
}

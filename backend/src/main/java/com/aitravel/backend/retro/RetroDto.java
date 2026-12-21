package com.aitravel.backend.retro;

import java.time.Instant;
import java.util.List;
import java.util.Map;

record RetroView(boolean exists, String content, Map<String, Object> stats, List<SelectedEntry> selectedEntries,
		Instant generatedAt, boolean outdated) {
}

record SelectedEntry(long entryId, String contentSnippet, List<String> imageUrls, boolean deleted) {
}

package com.aitravel.backend.note;

import java.util.List;

public record NotePage(List<NoteSummary> items, int page, int size, boolean hasMore) {
}

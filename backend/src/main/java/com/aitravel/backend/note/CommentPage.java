package com.aitravel.backend.note;

import java.util.List;

public record CommentPage(List<CommentDto> items, int page, int size, boolean hasMore, int totalCount) {
}

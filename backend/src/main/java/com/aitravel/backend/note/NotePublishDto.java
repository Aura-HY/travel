package com.aitravel.backend.note;

import java.util.List;

record PublishNoteRequest(String city, String title, String content, List<String> tags, List<String> images) {
}

record MyNoteDto(long id, String title, String city, java.time.Instant createdAt, String coverImageUrl) {
}

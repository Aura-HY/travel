package com.aitravel.backend.note;

import java.time.Instant;
import java.util.List;

public record CommentDto(Long id, String authorNickname, String content, Instant createdAt, boolean mine) {
}

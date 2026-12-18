package com.aitravel.backend.me;

import java.time.Instant;
import java.util.UUID;

public record MeResponse(UUID id, String email, String nickname, Instant createdAt) {
}

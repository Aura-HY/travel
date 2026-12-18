package com.aitravel.backend.me;

import java.time.Instant;
import java.util.UUID;

public record MeResponse(Long id, UUID authUid, String email, String nickname, Instant createdAt) {
}

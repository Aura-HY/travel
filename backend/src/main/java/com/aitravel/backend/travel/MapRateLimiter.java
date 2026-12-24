package com.aitravel.backend.travel;

import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
public class MapRateLimiter {
	private static final DefaultRedisScript<Long> LIMIT = new DefaultRedisScript<>(
			"local n=redis.call('INCR', KEYS[1]); if n == 1 then redis.call('EXPIRE', KEYS[1], 60) end; return n", Long.class);
	private final StringRedisTemplate redis;

	public MapRateLimiter(StringRedisTemplate redis) { this.redis = redis; }

	public boolean allow(String subject) {
		if (subject == null || !subject.matches("[0-9a-fA-F-]{36}")) return false;
		Long count = redis.execute(LIMIT, List.of("aitravel:map:static:" + subject));
		return count != null && count <= 80;
	}
}

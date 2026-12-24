package com.aitravel.backend.travel;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

class MapRateLimiterTests {
	@Test
	void limitsEachAuthenticatedSubject() {
		StringRedisTemplate redis = mock(StringRedisTemplate.class);
		doReturn(1L, 81L).when(redis).execute(any(), anyList());
		MapRateLimiter limiter = new MapRateLimiter(redis);
		String user = UUID.randomUUID().toString();
		assertTrue(limiter.allow(user));
		assertFalse(limiter.allow(user));
		assertFalse(limiter.allow("invalid"));
	}
}

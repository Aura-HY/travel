package com.aitravel.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 本地基础设施集成测试：需要本地 Supabase 栈与 Redis 已启动
 * （travel 目录执行 npm run db:start、db:local:setup、infra:up）。
 */
@SpringBootTest
class InfraIntegrationTests {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private StringRedisTemplate redisTemplate;

	@Test
	void connectsToLocalPostgres() {
		Integer one = jdbcTemplate.queryForObject("select 1", Integer.class);
		assertEquals(1, one);

		Integer users = jdbcTemplate.queryForObject("select count(*) from public.users", Integer.class);
		assertNotNull(users);
		assertTrue(users >= 1, "fixture 用户应至少 1 条");
	}

	@Test
	void writesAndReadsRedisKeyWithPrefixAndTtl() {
		String key = "aitravel:test:ping:" + UUID.randomUUID();
		try {
			redisTemplate.opsForValue().set(key, "pong", Duration.ofSeconds(30));

			assertEquals("pong", redisTemplate.opsForValue().get(key));
			Long ttl = redisTemplate.getExpire(key, TimeUnit.SECONDS);
			assertNotNull(ttl);
			assertTrue(ttl > 0 && ttl <= 30, "TTL 应在 (0, 30] 秒内，实际=" + ttl);
		} finally {
			redisTemplate.delete(key);
		}
	}
}

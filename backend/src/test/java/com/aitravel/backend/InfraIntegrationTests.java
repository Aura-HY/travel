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
 * BASE-2 基础设施集成测试：需要本地 Supabase 栈（Postgres）与 Redis 已启动。
 * 启动方式：travel 目录执行 `npm run db:start` 与 `npm run infra:up`。
 */
@SpringBootTest
class InfraIntegrationTests {

	private static final UUID SEED_PROFILE_ID =
			UUID.fromString("11111111-1111-4111-8111-111111111111");

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private StringRedisTemplate redisTemplate;

	@Test
	void connectsToLocalPostgresAndSeesSeedProfile() {
		Integer one = jdbcTemplate.queryForObject("select 1", Integer.class);
		assertEquals(1, one);

		Integer count = jdbcTemplate.queryForObject(
				"select count(*) from public.profiles where id = ?",
				Integer.class,
				SEED_PROFILE_ID);
		assertNotNull(count);
		assertEquals(1, count);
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

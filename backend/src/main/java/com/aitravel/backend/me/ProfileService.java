package com.aitravel.backend.me;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户业务资料：首次鉴权请求时按需创建（昵称先用邮箱前缀占位），之后以 profiles 表为准。
 * 授权只依赖已验签 JWT 的 sub，不读取 user_metadata。
 */
@Service
public class ProfileService {

	private final JdbcTemplate jdbcTemplate;

	public ProfileService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Transactional
	public MeResponse getOrCreate(UUID userId, String email) {
		Optional<String> existing = findNickname(userId);
		if (existing.isPresent()) {
			return toResponse(userId, email, existing.get());
		}
		String nickname = fallbackNickname(email);
		jdbcTemplate.update(
				"insert into public.profiles (id, nickname) values (?, ?) on conflict (id) do nothing",
				userId, nickname);
		return toResponse(userId, email, findNickname(userId).orElse(nickname));
	}

	@Transactional
	public MeResponse updateNickname(UUID userId, String email, String rawNickname) {
		String nickname = rawNickname.trim();
		jdbcTemplate.update(
				"insert into public.profiles (id, nickname) values (?, ?) "
						+ "on conflict (id) do update set nickname = excluded.nickname, updated_at = now()",
				userId, nickname);
		return toResponse(userId, email, nickname);
	}

	private Optional<String> findNickname(UUID userId) {
		return jdbcTemplate.query(
				"select nickname, created_at from public.profiles where id = ?",
				(rs, rowNum) -> rs.getString("nickname"),
				userId).stream().findFirst();
	}

	private Instant findCreatedAt(UUID userId) {
		return jdbcTemplate.query(
				"select created_at from public.profiles where id = ?",
				(rs, rowNum) -> toInstant(rs),
				userId).stream().findFirst().orElseGet(Instant::now);
	}

	private static Instant toInstant(ResultSet rs) throws SQLException {
		java.sql.Timestamp timestamp = rs.getTimestamp("created_at");
		return timestamp == null ? Instant.now() : timestamp.toInstant();
	}

	private MeResponse toResponse(UUID userId, String email, String nickname) {
		return new MeResponse(userId, email, nickname, findCreatedAt(userId));
	}

	private static String fallbackNickname(String email) {
		if (email == null || email.isBlank()) {
			return "旅行者";
		}
		String localPart = email.split("@", 2)[0].trim();
		if (localPart.isEmpty()) {
			return "旅行者";
		}
		return localPart.length() > 24 ? localPart.substring(0, 24) : localPart;
	}
}

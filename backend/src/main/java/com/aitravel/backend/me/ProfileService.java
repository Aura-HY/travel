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
 * 真实登录用户的业务资料。
 * - 221 个既有 users 是虚拟作者，auth_uid 为 null，不参与登录；
 * - Supabase Auth 用户首次访问时按 auth_uid 创建/关联 users 行；
 * - 授权只使用验签后的 JWT sub，不读取 user_metadata。
 */
@Service
public class ProfileService {

	private final JdbcTemplate jdbcTemplate;

	public ProfileService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Transactional
	public MeResponse getOrCreate(UUID authUid, String email) {
		Optional<MeResponse> existing = findByAuthUid(authUid);
		if (existing.isPresent()) {
			return existing.get();
		}

		String username = "auth_" + authUid.toString().replace("-", "");
		String nickname = fallbackNickname(email);
		// 仅按 auth_uid 关联。旧虚拟作者占用邮箱时，新用户的业务邮箱留空。
		// ON CONFLICT 避免并发首次创建时导致整个事务失效。
		jdbcTemplate.update("""
				insert into public.users
				  (username, nickname, email, role, status, source, auth_uid, password_hash)
				select ?, ?, case when exists(select 1 from public.users where email = ?) then null else ? end,
				       'user', 'active', 'auth', ?, null
				on conflict do nothing
				""", username, nickname, blankToNull(email), blankToNull(email), authUid);
		return findByAuthUid(authUid).orElseThrow(() -> new IllegalStateException("创建用户资料失败"));
	}

	@Transactional
	public MeResponse updateNickname(UUID authUid, String email, String rawNickname) {
		String nickname = rawNickname.trim();
		MeResponse current = getOrCreate(authUid, email);
		jdbcTemplate.update(
				"update public.users set nickname = ?, updated_at = now() where id = ?",
				nickname, current.id());
		return findByAuthUid(authUid).orElseThrow(() -> new IllegalStateException("更新用户资料失败"));
	}

	public Optional<Long> findIdByAuthUid(UUID authUid) {
		return jdbcTemplate.query(
				"select id from public.users where auth_uid = ?",
				(rs, rowNum) -> rs.getLong("id"),
				authUid).stream().findFirst();
	}

	private Optional<MeResponse> findByAuthUid(UUID authUid) {
		return jdbcTemplate.query(
				"select id, auth_uid, email, nickname, created_at from public.users where auth_uid = ?",
				this::map, authUid).stream().findFirst();
	}

	private MeResponse map(ResultSet rs, int rowNum) throws SQLException {
		java.sql.Timestamp createdAt = rs.getTimestamp("created_at");
		UUID authUid = rs.getObject("auth_uid", UUID.class);
		return new MeResponse(
				rs.getLong("id"),
				authUid,
				rs.getString("email"),
				rs.getString("nickname"),
				createdAt == null ? Instant.now() : createdAt.toInstant());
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

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}

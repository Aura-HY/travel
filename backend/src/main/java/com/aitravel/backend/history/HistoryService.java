package com.aitravel.backend.history;

import com.aitravel.backend.me.MeResponse;
import com.aitravel.backend.me.ProfileService;
import com.aitravel.backend.planning.PlanningService;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 账号规划历史与旅行偏好，仅服务端访问；按 JWT auth_uid 映射 users.id 隔离。 */
@Service
public class HistoryService {

	private final JdbcTemplate jdbcTemplate;
	private final ProfileService profileService;
	private final JsonMapper json = JsonMapper.builder().build();

	public HistoryService(JdbcTemplate jdbcTemplate, ProfileService profileService) {
		this.jdbcTemplate = jdbcTemplate;
		this.profileService = profileService;
	}

	@Transactional
	public SavedSession record(UUID authUid, String email, Long sessionId, String userMessage,
			Map<String, Object> conditions, PlanningService.Response response) {
		MeResponse user = profileService.getOrCreate(authUid, email);
		Map<String, Object> safeConditions = conditions == null ? Map.of() : conditions;
		String conditionsJson = writeJson(safeConditions);
		String destination = response.plan() != null ? response.plan().destination() : text(safeConditions.get("destination"));
		long id;
		String title;
		if (sessionId == null) {
			title = deriveTitle(userMessage, safeConditions, response);
			id = jdbcTemplate.queryForObject("""
					insert into public.chat_sessions (user_id, title, destination, conditions)
					values (?, ?, ?, ?::jsonb) returning id
					""", Long.class, user.id(), title, emptyToNull(destination), conditionsJson);
		}
		else {
			int changed = jdbcTemplate.update("""
					update public.chat_sessions
					set conditions = ?::jsonb, destination = coalesce(?, destination), updated_at = now()
					where id = ? and user_id = ?
					""", conditionsJson, emptyToNull(destination), sessionId, user.id());
			if (changed == 0) {
				throw new HistoryNotFoundException("会话不存在或已删除");
			}
			id = sessionId;
			title = jdbcTemplate.queryForObject("select title from public.chat_sessions where id = ?",
					String.class, id);
		}
		jdbcTemplate.update("""
				insert into public.chat_messages (session_id, role, content, kind, payload)
				values (?, 'user', ?, null, null)
				""", id, userMessage);
		jdbcTemplate.update("""
				insert into public.chat_messages (session_id, role, content, kind, payload)
				values (?, 'assistant', ?, ?, ?::jsonb)
				""", id, response.reply(), response.kind(), writeJson(response));
		return new SavedSession(id, title);
	}

	@Transactional(readOnly = true)
	public List<HistorySessionSummary> list(UUID authUid) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			return List.of();
		}
		return jdbcTemplate.query("""
				select s.id, s.title, s.destination, s.updated_at,
				       (select count(*) from public.chat_messages m where m.session_id = s.id) as message_count
				from public.chat_sessions s
				where s.user_id = ?
				order by s.updated_at desc, s.id desc
				""", (rs, rowNum) -> new HistorySessionSummary(
				rs.getLong("id"), rs.getString("title"), rs.getString("destination"),
				instant(rs.getTimestamp("updated_at")), rs.getInt("message_count")), userId);
	}

	@Transactional(readOnly = true)
	public HistorySession get(UUID authUid, long id) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		List<SessionRow> rows = jdbcTemplate.query("""
				select id, title, destination, conditions, created_at, updated_at
				from public.chat_sessions where id = ? and user_id = ?
				""", (rs, rowNum) -> new SessionRow(rs.getLong("id"), rs.getString("title"),
				rs.getString("destination"), rs.getString("conditions"),
				instant(rs.getTimestamp("created_at")), instant(rs.getTimestamp("updated_at"))), id, userId);
		if (rows.isEmpty()) {
			throw new HistoryNotFoundException("会话不存在或已删除");
		}
		SessionRow row = rows.get(0);
		List<HistoryMessage> messages = new ArrayList<>();
		jdbcTemplate.query("""
				select id, role, content, kind, payload, created_at
				from public.chat_messages where session_id = ? order by id
				""", (rs) -> {
			Map<String, Object> payload = null;
			String payloadText = rs.getString("payload");
			if (payloadText != null) {
				try {
					JsonNode node = json.readTree(payloadText);
					payload = node == null ? null : json.convertValue(node, Map.class);
				}
				catch (Exception ignored) {
					// 保留正文，忽略无法解析的历史 payload。
				}
			}
			messages.add(new HistoryMessage(rs.getLong("id"), rs.getString("role"), rs.getString("content"),
					rs.getString("kind"), payload, instant(rs.getTimestamp("created_at"))));
		}, id);
		return new HistorySession(row.id(), row.title(), row.destination(), readMap(row.conditions()),
				row.createdAt(), row.updatedAt(), List.copyOf(messages));
	}

	@Transactional
	public void delete(UUID authUid, long id) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			throw new HistoryNotFoundException("会话不存在或已删除");
		}
		int changed = jdbcTemplate.update("delete from public.chat_sessions where id = ? and user_id = ?", id, userId);
		if (changed == 0) {
			throw new HistoryNotFoundException("会话不存在或已删除");
		}
	}

	public String preferenceContent(UUID authUid) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			return "";
		}
		List<String> values = jdbcTemplate.query("""
				select content from public.travel_preferences where user_id = ? and enabled = true
				""", (rs, rowNum) -> rs.getString("content"), userId);
		return values.isEmpty() || values.get(0) == null ? "" : values.get(0).trim();
	}

	@Transactional(readOnly = true)
	public Preference getPreference(UUID authUid) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			return new Preference("", false, null);
		}
		List<Preference> values = jdbcTemplate.query("""
				select content, enabled, updated_at from public.travel_preferences where user_id = ?
				""", (rs, rowNum) -> new Preference(rs.getString("content"), rs.getBoolean("enabled"),
				instant(rs.getTimestamp("updated_at"))), userId);
		return values.isEmpty() ? new Preference("", false, null) : values.get(0);
	}

	@Transactional
	public Preference savePreference(UUID authUid, String email, String content, boolean enabled) {
		String value = content == null ? "" : content.trim();
		if (value.codePointCount(0, value.length()) > 300
				|| (enabled && value.isEmpty())) {
			throw new IllegalArgumentException("旅行偏好需为 1–300 字");
		}
		MeResponse user = profileService.getOrCreate(authUid, email);
		jdbcTemplate.update("""
				insert into public.travel_preferences (user_id, content, enabled)
				values (?, ?, ?)
				on conflict (user_id) do update
				  set content = excluded.content, enabled = excluded.enabled, updated_at = now()
				""", user.id(), value, enabled);
		return getPreference(authUid);
	}

	private String deriveTitle(String userMessage, Map<String, Object> conditions, PlanningService.Response response) {
		if (response.plan() != null && response.plan().destination() != null
				&& !response.plan().destination().isBlank()) {
			return response.plan().destination().trim() + " · " + response.plan().days() + " 天";
		}
		String destination = text(conditions.get("destination"));
		if (!destination.isEmpty()) {
			return destination + " 旅行";
		}
		String message = userMessage == null ? "" : userMessage.trim();
		return message.length() <= 20 ? message : message.substring(0, 20);
	}

	private Map<String, Object> readMap(String content) {
		try {
			JsonNode node = content == null ? null : json.readTree(content);
			return node == null ? Map.of() : json.convertValue(node, Map.class);
		}
		catch (Exception exception) {
			return Map.of();
		}
	}

	private String writeJson(Object value) {
		try {
			return json.writeValueAsString(value);
		}
		catch (Exception exception) {
			throw new IllegalStateException("会话内容序列化失败");
		}
	}

	private static String text(Object value) {
		return value == null ? "" : value.toString().trim();
	}

	private static String emptyToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}

	private static java.time.Instant instant(Timestamp value) {
		return value == null ? java.time.Instant.now() : value.toInstant();
	}

	private record SessionRow(long id, String title, String destination, String conditions,
			java.time.Instant createdAt, java.time.Instant updatedAt) {
	}

	public record SavedSession(long id, String title) {
	}
}

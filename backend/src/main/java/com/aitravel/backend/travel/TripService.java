package com.aitravel.backend.travel;

import com.aitravel.backend.me.MeResponse;
import com.aitravel.backend.me.ProfileService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 已存行程：主表 + 引用表 + 行程内容 jsonb。引用原文可用性在读取时按公开状态实时判定。 */
@Service
public class TripService {

	private static final int MAX_TITLE = 40;
	private static final int MAX_SOURCE_TITLE = 200;
	private static final int MAX_SOURCES = 20;
	private static final int MAX_PLACE = 50;
	private static final int MAX_ITEM_TITLE = 80;
	private static final int MAX_ITEM_DETAIL = 500;
	private static final int MAX_TIPS = 5;
	private static final int MAX_TIP_LENGTH = 200;
	private static final String DEFAULT_TIP = "出发前请核验开放时间、票价与交通信息。";

	private final JdbcTemplate jdbcTemplate;
	private final ProfileService profileService;
	private final JsonMapper json = JsonMapper.builder().build();

	public TripService(JdbcTemplate jdbcTemplate, ProfileService profileService) {
		this.jdbcTemplate = jdbcTemplate;
		this.profileService = profileService;
	}

	@Transactional
	public TripDto save(UUID authUid, String email, TripSaveRequest request) {
		NormalizedTrip normalized = normalize(request);
		MeResponse user = profileService.getOrCreate(authUid, email);
		String content = writeJson(normalized.plan());
		String dedupeKey = sha256(content + "|" + user.id());
		Long id = jdbcTemplate.queryForObject("""
				insert into public.trips (user_id, dedupe_key, title, destination, days, transport, content)
				values (?, ?, ?, ?, ?, ?, ?::jsonb)
				on conflict (user_id, dedupe_key) do update
				  set title = excluded.title, destination = excluded.destination, days = excluded.days,
				      transport = excluded.transport, content = excluded.content, updated_at = now()
				returning id
				""", Long.class, user.id(), dedupeKey, normalized.title(), normalized.destination(),
				normalized.days(), normalized.transport(), content);
		replaceSources(id, normalized.sources());
		return get(authUid, id);
	}

	@Transactional(readOnly = true)
	public List<TripSummaryDto> list(UUID authUid) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			return List.of();
		}
		return jdbcTemplate.query("""
				select t.id, t.title, t.destination, t.days, t.transport, t.updated_at,
				       (select count(*) from public.trip_sources s where s.trip_id = t.id) as source_count
				from public.trips t
				where t.user_id = ?
				order by t.updated_at desc, t.id desc
				""", (rs, rowNum) -> new TripSummaryDto(
				rs.getLong("id"), rs.getString("title"), rs.getString("destination"),
				rs.getInt("days"), rs.getString("transport"),
				rs.getTimestamp("updated_at").toInstant(), rs.getInt("source_count")), userId);
	}

	@Transactional(readOnly = true)
	public TripDto get(UUID authUid, long id) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			throw new TripNotFoundException("行程不存在或已删除");
		}
		List<Row> rows = jdbcTemplate.query("""
				select id, title, destination, days, transport, content, created_at, updated_at
				from public.trips where id = ? and user_id = ?
				""", (rs, rowNum) -> new Row(
				rs.getLong("id"), rs.getString("title"), rs.getString("destination"),
				rs.getInt("days"), rs.getString("transport"), rs.getString("content"),
				rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant()),
				id, userId);
		if (rows.isEmpty()) {
			throw new TripNotFoundException("行程不存在或已删除");
		}
		Row row = rows.get(0);
		Map<String, Object> plan = readPlan(row.content());
		List<TripSourceDto> sources = jdbcTemplate.query("""
				select s.note_id, s.title, s.city, (n.id is not null) as available
				from public.trip_sources s
				left join public.travel_note n on n.id = s.note_id and n.status = 'published'
				where s.trip_id = ?
				order by s.note_id
				""", (rs, rowNum) -> new TripSourceDto(
				rs.getLong("note_id"), rs.getString("title"), rs.getString("city"),
				rs.getBoolean("available")), id);
		return new TripDto(row.id(), row.title(), row.destination(), row.days(), row.transport(),
				plan, sources, row.createdAt(), row.updatedAt());
	}

	@Transactional
	public String lifecycle(UUID authUid, long id, String action) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) throw new TripNotFoundException("行程不存在或已删除");
		if (!List.of("start", "end").contains(action)) throw new IllegalArgumentException("操作不正确");
		List<String> current = jdbcTemplate.query("select lifecycle_status from public.trips where id = ? and user_id = ? for update",
				(rs, row) -> rs.getString(1), id, userId);
		if (current.isEmpty()) throw new TripNotFoundException("行程不存在或已删除");
		String status = current.get(0);
		if ("start".equals(action) && "planned".equals(status)) {
			jdbcTemplate.update("update public.trips set lifecycle_status = 'active', started_at = now(), updated_at = now() where id = ? and user_id = ?", id, userId);
			return "active";
		}
		if ("end".equals(action) && "active".equals(status)) {
			jdbcTemplate.update("update public.trips set lifecycle_status = 'ended', ended_at = now(), updated_at = now() where id = ? and user_id = ?", id, userId);
			return "ended";
		}
		if (("start".equals(action) && "active".equals(status)) || ("end".equals(action) && "ended".equals(status))) return status;
		throw new IllegalArgumentException("当前行程状态不支持此操作");
	}

	@Transactional(readOnly = true)
	public String lifecycle(UUID authUid, long id) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) throw new TripNotFoundException("行程不存在或已删除");
		return jdbcTemplate.query("select lifecycle_status from public.trips where id = ? and user_id = ?",
				(rs, row) -> rs.getString(1), id, userId).stream().findFirst()
				.orElseThrow(() -> new TripNotFoundException("行程不存在或已删除"));
	}

	@Transactional
	public void delete(UUID authUid, long id) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			throw new TripNotFoundException("行程不存在或已删除");
		}
		int changed = jdbcTemplate.update("delete from public.trips where id = ? and user_id = ?", id, userId);
		if (changed == 0) {
			throw new TripNotFoundException("行程不存在或已删除");
		}
	}

	private void replaceSources(Long tripId, List<TripSaveRequest.SourceInput> sources) {
		jdbcTemplate.update("delete from public.trip_sources where trip_id = ?", tripId);
		Set<Long> seen = new HashSet<>();
		for (TripSaveRequest.SourceInput source : sources) {
			if (!seen.add(source.noteId())) {
				continue;
			}
			jdbcTemplate.update("""
					insert into public.trip_sources (trip_id, note_id, title, city) values (?, ?, ?, ?)
					""", tripId, source.noteId(), source.title(), source.city());
		}
	}

	private NormalizedTrip normalize(TripSaveRequest request) {
		String destination = trim(request.destination());
		if (destination.isEmpty() || destination.length() > MAX_PLACE) {
			throw new IllegalArgumentException("目的地需为 1–50 字");
		}
		if (request.days() == null || request.days() < 1 || request.days() > 7) {
			throw new IllegalArgumentException("行程天数需为 1–7 天");
		}
		String transport = trim(request.transport());
		if (transport.isEmpty() || transport.length() > MAX_PLACE) {
			throw new IllegalArgumentException("请选择交通方式");
		}
		String title = trim(request.title());
		if (title.isEmpty()) {
			title = destination + " " + request.days() + " 天行程";
			if (title.length() > MAX_TITLE) {
				title = title.substring(0, MAX_TITLE);
			}
		}
		else if (title.length() > MAX_TITLE) {
			throw new IllegalArgumentException("行程标题最多 40 字");
		}
		List<TripSaveRequest.DayPlanInput> dayPlans = request.dayPlans();
		if (dayPlans == null || dayPlans.size() != request.days()) {
			throw new IllegalArgumentException("行程需覆盖每一天");
		}
		Set<Integer> seenDays = new HashSet<>();
		List<Map<String, Object>> planDays = new ArrayList<>();
		for (TripSaveRequest.DayPlanInput day : dayPlans) {
			if (day.day() == null || day.day() < 1 || day.day() > request.days()
					|| !seenDays.add(day.day())) {
				throw new IllegalArgumentException("行程日期不正确");
			}
			if (day.items() == null || day.items().isEmpty() || day.items().size() > 8) {
				throw new IllegalArgumentException("每天需包含 1–8 项安排");
			}
			List<Map<String, Object>> items = new ArrayList<>();
			for (TripSaveRequest.ItemInput item : day.items()) {
				String itemTitle = trim(item.title());
				if (itemTitle.isEmpty() || itemTitle.length() > MAX_ITEM_TITLE) {
					throw new IllegalArgumentException("地点/活动名称需为 1–80 字");
				}
				String detail = trim(item.detail());
				if (detail.length() > MAX_ITEM_DETAIL) {
					throw new IllegalArgumentException("安排说明最多 500 字");
				}
				if (item.noteId() != null && item.noteId() < 1) {
					throw new IllegalArgumentException("引用来源不正确");
				}
				Map<String, Object> itemMap = new LinkedHashMap<>();
				itemMap.put("title", itemTitle);
				itemMap.put("detail", detail);
				itemMap.put("noteId", item.noteId());
				items.add(itemMap);
			}
			Map<String, Object> dayMap = new LinkedHashMap<>();
			dayMap.put("day", day.day());
			dayMap.put("items", items);
			planDays.add(dayMap);
		}
		List<String> tips = new ArrayList<>();
		List<String> rawTips = request.tips() == null ? List.of() : request.tips();
		for (String rawTip : rawTips) {
			String tip = trim(rawTip);
			if (!tip.isEmpty()) {
				if (tip.length() > MAX_TIP_LENGTH) {
					throw new IllegalArgumentException("核验提示最多 200 字");
				}
				tips.add(tip);
			}
		}
		if (tips.isEmpty()) {
			tips.add(DEFAULT_TIP);
		}
		if (tips.size() > MAX_TIPS) {
			throw new IllegalArgumentException("出行提示最多 5 条");
		}
		List<TripSaveRequest.SourceInput> sources = new ArrayList<>();
		Set<Long> seenNote = new HashSet<>();
		if (request.sources() != null) {
			if (request.sources().size() > MAX_SOURCES) {
				throw new IllegalArgumentException("引用来源最多 20 篇");
			}
			for (TripSaveRequest.SourceInput source : request.sources()) {
				if (source.noteId() == null || source.noteId() < 1 || !seenNote.add(source.noteId())) {
					continue;
				}
				String sourceTitle = trim(source.title());
				if (sourceTitle.isEmpty() || sourceTitle.length() > MAX_SOURCE_TITLE) {
					continue;
				}
				String city = trim(source.city());
				if (city.length() > MAX_PLACE) {
					city = city.substring(0, MAX_PLACE);
				}
				sources.add(new TripSaveRequest.SourceInput(source.noteId(), sourceTitle, city));
			}
		}
		Map<String, Object> plan = new LinkedHashMap<>();
		plan.put("destination", destination);
		plan.put("days", request.days());
		plan.put("transport", transport);
		plan.put("tips", tips);
		plan.put("dayPlans", planDays);
		return new NormalizedTrip(title, destination, request.days(), transport, sources, plan);
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> readPlan(String content) {
		try {
			JsonNode node = json.readTree(content);
			return json.convertValue(node, Map.class);
		}
		catch (Exception exception) {
			throw new IllegalStateException("行程内容解析失败");
		}
	}

	private String writeJson(Map<String, Object> value) {
		try {
			return json.writeValueAsString(value);
		}
		catch (Exception exception) {
			throw new IllegalStateException("行程内容序列化失败");
		}
	}

	private static String sha256(String value) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256")
					.digest(value.getBytes(StandardCharsets.UTF_8));
			StringBuilder builder = new StringBuilder();
			for (byte b : digest) {
				builder.append(String.format("%02x", b & 0xff));
			}
			return builder.toString();
		}
		catch (Exception exception) {
			throw new IllegalStateException("行程去重失败");
		}
	}

	private static String trim(String value) {
		return value == null ? "" : value.trim();
	}

	private record Row(long id, String title, String destination, int days, String transport,
			String content, Instant createdAt, Instant updatedAt) {
	}

	private record NormalizedTrip(String title, String destination, int days, String transport,
			List<TripSaveRequest.SourceInput> sources, Map<String, Object> plan) {
	}
}

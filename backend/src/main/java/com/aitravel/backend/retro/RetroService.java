package com.aitravel.backend.retro;

import com.aitravel.backend.me.MeResponse;
import com.aitravel.backend.me.ProfileService;
import com.aitravel.backend.travel.TripNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** RETRO-1 行程回顾：基于账本/清单/随途记统计生成 300–800 字回顾，保留快照并检测记录更新。 */
@Service
public class RetroService {

	private final JdbcTemplate jdbcTemplate;
	private final ProfileService profileService;
	private final JsonMapper json = JsonMapper.builder().build();

	public RetroService(JdbcTemplate jdbcTemplate, ProfileService profileService) {
		this.jdbcTemplate = jdbcTemplate;
		this.profileService = profileService;
	}

	@Transactional
	public RetroView generate(UUID authUid, String email, long tripId) {
		MeResponse user = profileService.getOrCreate(authUid, email);
		TripInfo trip = requireTrip(user.id(), tripId);
		RetroComputation computed = compute(user.id(), tripId, trip);
		String content = buildContent(trip, computed);
		String statsJson = writeJson(computed.stats);
		String selectedJson = writeJson(computed.selectedForStorage);
		jdbcTemplate.update("""
				insert into public.retros (trip_id, user_id, content, stats, selected_entries, source_fingerprint, generated_at)
				values (?, ?, ?, ?::jsonb, ?::jsonb, ?, now())
				on conflict (trip_id) do update
				  set content = excluded.content, stats = excluded.stats,
				      selected_entries = excluded.selected_entries,
				      source_fingerprint = excluded.source_fingerprint, generated_at = now()
				""", tripId, user.id(), content, statsJson, selectedJson, computed.fingerprint);
		return get(authUid, tripId);
	}

	@Transactional(readOnly = true)
	public RetroView get(UUID authUid, long tripId) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			throw new TripNotFoundException("行程不存在或已删除");
		}
		TripInfo trip = requireTrip(userId, tripId);
		List<RetroRow> rows = jdbcTemplate.query("""
				select content, stats, selected_entries, source_fingerprint, generated_at
				from public.retros where trip_id = ? and user_id = ?
				""", (rs, rowNum) -> new RetroRow(rs.getString("content"), rs.getString("stats"),
				rs.getString("selected_entries"), rs.getString("source_fingerprint"),
				rs.getTimestamp("generated_at").toInstant()), tripId, userId);
		if (rows.isEmpty()) {
			return new RetroView(false, null, Map.of(), List.of(), null, false);
		}
		RetroRow row = rows.get(0);
		Map<String, Object> stats = readMap(row.stats());
		List<SelectedEntry> selected = readSelected(row.selectedEntries());
		List<SelectedEntry> resolved = resolveSelected(userId, selected);
		boolean outdated = !compute(userId, tripId, trip).fingerprint.equals(row.fingerprint());
		return new RetroView(true, row.content(), stats, resolved, row.generatedAt(), outdated);
	}

	private RetroComputation compute(long userId, long tripId, TripInfo trip) {
		BigDecimal total = jdbcTemplate.queryForObject("""
				select coalesce(sum(amount), 0) from public.ledger_entries
				where user_id = ? and trip_id = ? and confirmed = true
				""", BigDecimal.class, userId, tripId);
		Integer ledgerCount = jdbcTemplate.queryForObject("""
				select count(*) from public.ledger_entries
				where user_id = ? and trip_id = ? and confirmed = true
				""", Integer.class, userId, tripId);
		List<Map<String, Object>> byCategory = jdbcTemplate.query("""
				select category, sum(amount) as total from public.ledger_entries
				where user_id = ? and trip_id = ? and confirmed = true
				group by category order by total desc
				""", (rs, rowNum) -> Map.<String, Object>of(
				"category", rs.getString("category"), "total", rs.getBigDecimal("total")), userId, tripId);
		Integer checklistTotal = jdbcTemplate.queryForObject(
				"select count(*) from public.checklist_items where user_id = ? and trip_id = ?",
				Integer.class, userId, tripId);
		Integer checklistChecked = jdbcTemplate.queryForObject(
				"select count(*) from public.checklist_items where user_id = ? and trip_id = ? and checked = true",
				Integer.class, userId, tripId);
		Integer journalCount = jdbcTemplate.queryForObject(
				"select count(*) from public.journal_entries where user_id = ? and trip_id = ?",
				Integer.class, userId, tripId);
		Integer imageCount = jdbcTemplate.queryForObject("""
				select count(*) from public.journal_images i
				join public.journal_entries e on e.id = i.entry_id
				where e.user_id = ? and e.trip_id = ?
				""", Integer.class, userId, tripId);
		Timestamp checklistUpdated = jdbcTemplate.queryForObject(
				"select max(updated_at) from public.checklist_items where user_id = ? and trip_id = ?",
				Timestamp.class, userId, tripId);
		Timestamp journalUpdated = jdbcTemplate.queryForObject(
				"select max(updated_at) from public.journal_entries where user_id = ? and trip_id = ?",
				Timestamp.class, userId, tripId);
		Timestamp ledgerUpdated = jdbcTemplate.queryForObject(
				"select max(created_at) from public.ledger_entries where user_id = ? and trip_id = ?",
				Timestamp.class, userId, tripId);

		List<Map<String, Object>> selectedStorage = new ArrayList<>();
		List<SelectedEntry> selectedEntries = new ArrayList<>();
		jdbcTemplate.query("""
				select id, content from public.journal_entries
				where user_id = ? and trip_id = ?
				order by occurred_at desc, id desc limit 5
				""", (rs) -> {
			long entryId = rs.getLong("id");
			String content = rs.getString("content");
			List<String> images = jdbcTemplate.query(
					"select image_url from public.journal_images where entry_id = ? order by sort_order, id limit 3",
					(rsImage, rowNum) -> rsImage.getString("image_url"), entryId);
			if (selectedStorage.size() < 3 && ((content != null && !content.isBlank()) || !images.isEmpty())) {
				String snippet = content == null ? "" : content.trim();
				if (snippet.length() > 60) {
					snippet = snippet.substring(0, 60);
				}
				Map<String, Object> storage = new LinkedHashMap<>();
				storage.put("entryId", entryId);
				storage.put("contentSnippet", snippet);
				storage.put("imageUrls", images);
				selectedStorage.add(storage);
				selectedEntries.add(new SelectedEntry(entryId, snippet, images, false));
			}
		}, userId, tripId);

		Map<String, Object> stats = new LinkedHashMap<>();
		stats.put("ledgerTotal", total == null ? BigDecimal.ZERO : total.setScale(2, RoundingMode.HALF_UP));
		stats.put("ledgerCount", ledgerCount == null ? 0 : ledgerCount);
		stats.put("byCategory", byCategory);
		stats.put("checklistTotal", checklistTotal == null ? 0 : checklistTotal);
		stats.put("checklistChecked", checklistChecked == null ? 0 : checklistChecked);
		stats.put("journalCount", journalCount == null ? 0 : journalCount);
		stats.put("journalImages", imageCount == null ? 0 : imageCount);
		String fingerprint = sha256(List.of(
				String.valueOf(stats.get("ledgerTotal")), String.valueOf(stats.get("ledgerCount")),
				String.valueOf(stats.get("checklistTotal")), String.valueOf(stats.get("checklistChecked")),
				String.valueOf(stats.get("journalCount")), String.valueOf(stats.get("journalImages")),
				String.valueOf(checklistUpdated), String.valueOf(journalUpdated), String.valueOf(ledgerUpdated)));
		return new RetroComputation(stats, selectedStorage, selectedEntries, fingerprint);
	}

	private String buildContent(TripInfo trip, RetroComputation computed) {
		StringBuilder builder = new StringBuilder();
		builder.append("这次历时").append(trip.days()).append("天的").append(trip.destination())
				.append("之旅已经画上句号。行程以").append(trip.transport())
				.append("串联起每日安排，既有出发前的期待，也有路上的真实体验。");
		builder.append("根据已确认的账本记录，本次共记录").append(computed.stats.get("ledgerCount"))
				.append("笔支出，合计").append(computed.stats.get("ledgerTotal")).append("元。");
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> byCategory = (List<Map<String, Object>>) computed.stats.get("byCategory");
		if (byCategory != null && !byCategory.isEmpty()) {
			builder.append("其中「").append(byCategory.get(0).get("category")).append("」花费最多，")
					.append("合计").append(byCategory.get(0).get("total")).append("元。");
		}
		builder.append("行李清单共准备").append(computed.stats.get("checklistTotal"))
				.append("项物品，已完成打包").append(computed.stats.get("checklistChecked")).append("项。");
		builder.append("旅途中留下了").append(computed.stats.get("journalCount"))
				.append("条随途记、").append(computed.stats.get("journalImages")).append("张照片。");
		for (SelectedEntry entry : computed.selectedEntries) {
			if (entry.contentSnippet() != null && !entry.contentSnippet().isBlank()) {
				builder.append("\n\n旅途记录：“").append(entry.contentSnippet()).append("”。");
			}
		}
		builder.append("回看这些记录，行程中的节奏、花费与心情都有了清晰的轮廓。")
				.append("愿这段旅程成为继续出发的底气，也愿下一次出发依然从容。")
				.append("出发前核验过的信息与旅途中的真实感受，都是这次旅行留下的珍贵注脚。")
				.append("把照片与文字好好收藏，日后翻看时仍能想起当时的风景与同行的人。");
		if (builder.length() < 300) builder.append("从整理行囊到沿途停留，每一项记录都为这段旅程留下了线索。下次出发时，可以回看这些安排，挑选喜欢的节奏，也可以为新的发现留出时间。旅途中的风景和细节，会随着每一次记录慢慢汇集成值得回味的故事。");
		return builder.length() > 800 ? builder.substring(0, 800) : builder.toString();
	}

	private List<SelectedEntry> resolveSelected(long userId, List<SelectedEntry> stored) {
		List<SelectedEntry> resolved = new ArrayList<>();
		for (SelectedEntry entry : stored) {
			Integer exists = jdbcTemplate.queryForObject("""
					select count(*) from public.journal_entries where id = ? and user_id = ?
					""", Integer.class, entry.entryId(), userId);
			boolean deleted = exists == null || exists == 0;
			resolved.add(new SelectedEntry(entry.entryId(), deleted ? "" : entry.contentSnippet(),
					deleted ? List.of() : entry.imageUrls(), deleted));
		}
		return resolved;
	}

	private TripInfo requireTrip(long userId, long tripId) {
		return jdbcTemplate.query("""
				select destination, days, transport from public.trips where id = ? and user_id = ?
				""", (rs, rowNum) -> new TripInfo(rs.getString("destination"), rs.getInt("days"),
				rs.getString("transport")), tripId, userId).stream().findFirst()
				.orElseThrow(() -> new TripNotFoundException("行程不存在或已删除"));
	}

	private Map<String, Object> readMap(String raw) {
		try {
			return raw == null ? Map.of() : json.convertValue(json.readTree(raw), Map.class);
		}
		catch (Exception exception) {
			return Map.of();
		}
	}

	private List<SelectedEntry> readSelected(String raw) {
		if (raw == null || raw.isBlank()) {
			return List.of();
		}
		try {
			List<Map<String, Object>> list = json.convertValue(json.readTree(raw), List.class);
			List<SelectedEntry> result = new ArrayList<>();
			for (Map<String, Object> item : list) {
				long entryId = ((Number) item.getOrDefault("entryId", 0)).longValue();
				String snippet = item.getOrDefault("contentSnippet", "").toString();
				@SuppressWarnings("unchecked")
				List<String> images = (List<String>) item.getOrDefault("imageUrls", List.of());
				result.add(new SelectedEntry(entryId, snippet, images, false));
			}
			return result;
		}
		catch (Exception exception) {
			return List.of();
		}
	}

	private String writeJson(Object value) {
		try {
			return json.writeValueAsString(value);
		}
		catch (Exception exception) {
			throw new IllegalStateException("回顾内容序列化失败");
		}
	}

	private static String sha256(List<String> values) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			for (String value : values) {
				digest.update((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
				digest.update((byte) '|');
			}
			StringBuilder builder = new StringBuilder();
			for (byte b : digest.digest()) {
				builder.append(String.format("%02x", b & 0xff));
			}
			return builder.toString();
		}
		catch (Exception exception) {
			throw new IllegalStateException("回顾指纹计算失败");
		}
	}

	private record TripInfo(String destination, int days, String transport) {
	}

	private record RetroRow(String content, String stats, String selectedEntries, String fingerprint,
			Instant generatedAt) {
	}

	private record RetroComputation(Map<String, Object> stats, List<Map<String, Object>> selectedForStorage,
			List<SelectedEntry> selectedEntries, String fingerprint) {
	}
}

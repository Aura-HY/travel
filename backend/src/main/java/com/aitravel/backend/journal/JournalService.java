package com.aitravel.backend.journal;

import com.aitravel.backend.me.MeResponse;
import com.aitravel.backend.me.ProfileService;
import com.aitravel.backend.note.LocalImageStorage;
import com.aitravel.backend.travel.TripNotFoundException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** JOURNAL-1 随途记：文字/图片校验、时间地点要素、时间线筛选与分页。 */
@Service
public class JournalService {

	private static final List<String> TYPES = List.of("美食", "景点", "交通", "住宿", "购物", "其他");
	private static final Set<Integer> PAGE_SIZES = Set.of(20, 50);
	private static final int maxImages = 9;
	private static final java.util.regex.Pattern LOCATION_IN_TEXT = java.util.regex.Pattern.compile(
			"(?:在|到|去|位于|逛|游)(?:了)?([\\u4e00-\\u9fa5A-Za-z]{0,12}(?:湖|山|寺|公园|博物馆|街|路|站|机场|酒店|广场|古镇|岛|海|塔|桥|巷|城|谷|村|镇))");
	private static final java.util.regex.Pattern LOCATION_GENERIC = java.util.regex.Pattern.compile(
			"([\\u4e00-\\u9fa5A-Za-z]{0,10}(?:湖|山|寺|公园|博物馆|街|路|站|机场|酒店|广场|古镇|岛|海|塔|桥|巷|城|谷|村|镇))");

	private final JdbcTemplate jdbcTemplate;
	private final ProfileService profileService;
	private final LocalImageStorage imageStorage;
	private final JsonMapper json = JsonMapper.builder().build();

	public JournalService(JdbcTemplate jdbcTemplate, ProfileService profileService, LocalImageStorage imageStorage) {
		this.jdbcTemplate = jdbcTemplate;
		this.profileService = profileService;
		this.imageStorage = imageStorage;
	}

	@Transactional
	public JournalEntryDto create(UUID authUid, String email, long tripId, CreateJournalRequest request) {
		MeResponse user = profileService.getOrCreate(authUid, email);
		requireTrip(user.id(), tripId);
		String content = request == null || request.content() == null ? "" : request.content().trim();
		if (content.codePointCount(0, content.length()) > 1000) {
			throw new IllegalArgumentException("随途记文字最多 1000 字");
		}
		List<String> images = request == null || request.images() == null ? List.of() : request.images();
		if (images.size() > maxImages) {
			throw new IllegalArgumentException("随途记最多上传 9 张图片");
		}
		if (content.isEmpty() && images.isEmpty()) {
			throw new IllegalArgumentException("至少填写文字或添加图片");
		}
		for (String image : images) {
			if (!imageStorage.existsPrivateUrl(image, authUid)) {
				throw new IllegalArgumentException("图片尚未上传完成或已失效，请重试");
			}
		}
		Instant occurredAt = resolveTime(request == null ? null : request.occurredAt(), content);
		String location = request == null || request.location() == null ? null : request.location().trim();
		if (location != null && location.codePointCount(0, location.length()) > 50) {
			throw new IllegalArgumentException("地点最多 50 字");
		}
		if (location != null && location.isEmpty()) {
			location = null;
		}
		if (location == null) {
			location = inferLocation(content);
		}
		String requestedType = request == null || request.type() == null ? "" : request.type().trim();
		String type = requestedType.isEmpty() || "自动".equals(requestedType)
				? inferType(content) : validateType(requestedType);
		String elementsJson = writeJson(elements(content, occurredAt, location, type, images.size()));
		KeyHolder keyHolder = new GeneratedKeyHolder();
		String finalLocation = location;
		String finalType = type;
		jdbcTemplate.update(connection -> {
			PreparedStatement statement = connection.prepareStatement("""
					insert into public.journal_entries (user_id, trip_id, content, occurred_at, location, type, elements)
					values (?, ?, ?, ?, ?, ?, ?::jsonb)
					""", new String[] { "id" });
			statement.setLong(1, user.id());
			statement.setLong(2, tripId);
			statement.setString(3, content);
			statement.setTimestamp(4, Timestamp.from(occurredAt));
			statement.setString(5, finalLocation);
			statement.setString(6, finalType);
			statement.setString(7, elementsJson);
			return statement;
		}, keyHolder);
		Number key = keyHolder.getKey();
		if (key == null) {
			throw new IllegalStateException("随途记保存失败");
		}
		long entryId = key.longValue();
		int order = 0;
		for (String image : images) {
			jdbcTemplate.update("insert into public.journal_images (entry_id, image_url, sort_order) values (?, ?, ?)",
					entryId, image, order++);
		}
		return getEntry(user.id(), entryId);
	}

	@Transactional
	public JournalEntryDto update(UUID authUid, String email, long entryId, UpdateJournalRequest request) {
		MeResponse user = profileService.getOrCreate(authUid, email);
		JournalEntryDto current = getEntry(user.id(), entryId);
		String content = request == null || request.content() == null ? current.content() : request.content().trim();
		if (content.codePointCount(0, content.length()) > 1000) {
			throw new IllegalArgumentException("随途记文字最多 1000 字");
		}
		if (content.isEmpty() && current.images().isEmpty()) {
			throw new IllegalArgumentException("至少填写文字或添加图片");
		}
		Instant occurredAt = request == null || request.occurredAt() == null
				? current.occurredAt() : resolveTime(request.occurredAt(), content);
		String location;
		if (request != null && request.location() != null) {
			location = request.location().trim();
			if (location.codePointCount(0, location.length()) > 50) {
				throw new IllegalArgumentException("地点最多 50 字");
			}
			if (location.isEmpty()) {
				location = inferLocation(content);
			}
		}
		else if (!content.equals(current.content())) {
			location = inferLocation(content);
		}
		else {
			location = current.location();
		}
		String requestedType = request == null || request.type() == null ? null : request.type().trim();
		String type;
		if (requestedType == null) {
			type = current.type();
		}
		else if (requestedType.isEmpty() || "自动".equals(requestedType)) {
			type = inferType(content);
		}
		else {
			type = validateType(requestedType);
		}
		String elementsJson = writeJson(elements(content, occurredAt, location, type, current.images().size()));
		jdbcTemplate.update("""
				update public.journal_entries
				set content = ?, occurred_at = ?, location = ?, type = ?, elements = ?::jsonb, updated_at = now()
				where id = ? and user_id = ?
				""", content, Timestamp.from(occurredAt), location, type, elementsJson, entryId, user.id());
		return getEntry(user.id(), entryId);
	}

	@Transactional(readOnly = true)
	public JournalPageDto list(UUID authUid, long tripId, String location, String type, int page, int size) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			throw new TripNotFoundException("行程不存在或已删除");
		}
		requireTrip(userId, tripId);
		int safePage = Math.max(1, page);
		int safeSize = PAGE_SIZES.contains(size) ? size : 20;
		StringBuilder where = new StringBuilder("user_id = ? and trip_id = ?");
		List<Object> params = new ArrayList<>();
		params.add(userId);
		params.add(tripId);
		if (location != null && !location.isBlank()) {
			where.append(" and location = ?");
			params.add(location.trim());
		}
		if (type != null && !type.isBlank()) {
			where.append(" and type = ?");
			params.add(validateType(type.trim()));
		}
		params.add(safeSize + 1);
		params.add((long) (safePage - 1) * safeSize);
		List<JournalEntryDto> rows = jdbcTemplate.query("""
				select id, trip_id, content, occurred_at, location, type, elements, created_at
				from public.journal_entries where %s
				order by occurred_at desc, id desc limit ? offset ?
				""".formatted(where), (rs, rowNum) -> mapEntry(rs, userId), params.toArray());
		boolean hasMore = rows.size() > safeSize;
		if (hasMore) {
			rows = new ArrayList<>(rows.subList(0, safeSize));
		}
		return new JournalPageDto(rows, safePage, safeSize, hasMore);
	}

	@Transactional
	public void delete(UUID authUid, long entryId) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		int changed = userId == null ? 0 : jdbcTemplate.update(
				"delete from public.journal_entries where id = ? and user_id = ?", entryId, userId);
		if (changed == 0) {
			throw new IllegalArgumentException("随途记不存在或无权删除");
		}
	}

	private void requireTrip(long userId, long tripId) {
		Integer count = jdbcTemplate.queryForObject("select count(*) from public.trips where id = ? and user_id = ?",
				Integer.class, tripId, userId);
		if (count == null || count == 0) {
			throw new TripNotFoundException("行程不存在或已删除");
		}
	}

	private JournalEntryDto getEntry(long userId, long entryId) {
		return jdbcTemplate.query("""
				select id, trip_id, content, occurred_at, location, type, elements, created_at
				from public.journal_entries where id = ? and user_id = ?
				""", (rs, rowNum) -> mapEntry(rs, userId), entryId, userId).stream().findFirst()
				.orElseThrow(() -> new IllegalArgumentException("随途记不存在"));
	}

	private JournalEntryDto mapEntry(ResultSet rs, long userId) throws SQLException {
		Map<String, Object> elements = new LinkedHashMap<>();
		String raw = rs.getString("elements");
		if (raw != null) {
			try {
				elements = json.convertValue(json.readTree(raw), Map.class);
			}
			catch (Exception ignored) {
				// 保留空要素，不阻断时间线。
			}
		}
		List<String> images = jdbcTemplate.query(
				"select image_url from public.journal_images where entry_id = ? order by sort_order, id",
				(rsImage, rowNum) -> rsImage.getString("image_url"), rs.getLong("id"));
		Timestamp occurred = rs.getTimestamp("occurred_at");
		Timestamp created = rs.getTimestamp("created_at");
		return new JournalEntryDto(rs.getLong("id"), rs.getObject("trip_id", Long.class), rs.getString("content"),
				occurred == null ? Instant.now() : occurred.toInstant(), rs.getString("location"),
				rs.getString("type"), elements, images, created == null ? Instant.now() : created.toInstant());
	}

	private Map<String, Object> elements(String content, Instant occurredAt, String location, String type,
			int imageCount) {
		Map<String, Object> elements = new LinkedHashMap<>();
		elements.put("time", occurredAt.toString());
		if (location != null) {
			elements.put("location", location);
		}
		String event = content.isEmpty() ? "图片记录" : content.substring(0, Math.min(30, content.length()));
		elements.put("event", event);
		elements.put("type", type);
		elements.put("imageCount", imageCount);
		return elements;
	}

	private static Instant resolveTime(String value, String content) {
		if (value == null || value.isBlank()) {
			Instant now = Instant.now();
			if (content != null) {
				if (content.contains("前天")) {
					return now.minusSeconds(2 * 24 * 3600);
				}
				if (content.contains("昨天")) {
					return now.minusSeconds(24 * 3600);
				}
			}
			return now;
		}
		return parseTime(value);
	}

	private static String inferLocation(String content) {
		if (content == null || content.isBlank()) {
			return null;
		}
		java.util.regex.Matcher matcher = LOCATION_IN_TEXT.matcher(content);
		if (matcher.find()) {
			String value = cleanLocation(matcher.group(1));
			if (value != null) {
				return value;
			}
		}
		matcher = LOCATION_GENERIC.matcher(content);
		if (matcher.find()) {
			String value = cleanLocation(matcher.group(1));
			if (value != null) {
				return value;
			}
		}
		return null;
	}

	private static String cleanLocation(String value) {
		String cleaned = value.trim();
		String previous;
		do {
			previous = cleaned;
			cleaned = cleaned.replaceFirst(
					"^(?:今天|昨天|前天|上午|下午|中午|晚上|周末|第二天|然后|又|和朋友|朋友|一起|我们|我|他|她|去了?|到了?|在|位于|逛了?|游|了)",
					"").trim();
		}
		while (!cleaned.equals(previous));
		if (cleaned.isEmpty() || cleaned.contains("了") || cleaned.contains("在")) {
			return null;
		}
		if (cleaned.length() > 50) {
			cleaned = cleaned.substring(0, 50);
		}
		return cleaned;
	}

	private static Instant parseTime(String value) {
		if (value == null || value.isBlank()) {
			return Instant.now();
		}
		String text = value.trim();
		try {
			return Instant.parse(text);
		}
		catch (Exception ignored) {
			// 尝试带偏移或本地时间。
		}
		try {
			return OffsetDateTime.parse(text).toInstant();
		}
		catch (Exception ignored) {
			// 尝试本地日期时间。
		}
		try {
			return LocalDateTime.parse(text).atZone(ZoneId.systemDefault()).toInstant();
		}
		catch (Exception exception) {
			throw new IllegalArgumentException("时间格式不正确");
		}
	}

	private static String validateType(String value) {
		if (!TYPES.contains(value)) {
			throw new IllegalArgumentException("随途记类型不正确");
		}
		return value;
	}

	private static String inferType(String content) {
		if (matches(content, "美食", "吃", "餐", "小吃", "咖啡", "茶")) {
			return "美食";
		}
		if (matches(content, "景点", "公园", "博物馆", "山", "湖", "寺", "塔", "海")) {
			return "景点";
		}
		if (matches(content, "交通", "地铁", "公交", "高铁", "机场", "打车", "火车")) {
			return "交通";
		}
		if (matches(content, "住宿", "酒店", "民宿", "客栈")) {
			return "住宿";
		}
		if (matches(content, "购物", "买", "商店", "市场", "纪念品")) {
			return "购物";
		}
		return "其他";
	}

	private static boolean matches(String text, String... keywords) {
		for (String keyword : keywords) {
			if (text.contains(keyword)) {
				return true;
			}
		}
		return false;
	}

	private String writeJson(Object value) {
		try {
			return json.writeValueAsString(value);
		}
		catch (Exception exception) {
			throw new IllegalStateException("随途记要素序列化失败");
		}
	}
}

package com.aitravel.backend.checklist;

import com.aitravel.backend.me.ProfileService;
import com.aitravel.backend.travel.TripNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** LIST-1 行李清单：固定分类、模板生成、上限与同名合并、勾选进度。 */
@Service
public class ChecklistService {

	private static final List<String> CATEGORIES = List.of("证件", "衣物", "洗护", "电子", "药品", "其他");
	private static final int MAX_TOTAL = 80;
	private static final int MAX_PER_CATEGORY = 20;

	private final JdbcTemplate jdbcTemplate;
	private final ProfileService profileService;

	public ChecklistService(JdbcTemplate jdbcTemplate, ProfileService profileService) {
		this.jdbcTemplate = jdbcTemplate;
		this.profileService = profileService;
	}

	@Transactional(readOnly = true)
	public ChecklistView get(UUID authUid, long tripId) {
		long userId = requireTrip(authUid, tripId);
		List<ChecklistItemDto> items = jdbcTemplate.query("""
				select id, category, name, quantity, checked
				from public.checklist_items where user_id = ? and trip_id = ? order by id
				""", (rs, rowNum) -> new ChecklistItemDto(rs.getLong("id"), rs.getString("category"),
				rs.getString("name"), rs.getInt("quantity"), rs.getBoolean("checked")), userId, tripId);
		Map<String, List<ChecklistItemDto>> grouped = new LinkedHashMap<>();
		for (String category : CATEGORIES) {
			grouped.put(category, new ArrayList<>());
		}
		for (ChecklistItemDto item : items) {
			grouped.computeIfAbsent(item.category(), key -> new ArrayList<>()).add(item);
		}
		List<ChecklistGroupDto> groups = new ArrayList<>();
		int total = items.size();
		int checked = 0;
		for (ChecklistItemDto item : items) {
			if (item.checked()) {
				checked++;
			}
		}
		for (Map.Entry<String, List<ChecklistItemDto>> entry : grouped.entrySet()) {
			groups.add(new ChecklistGroupDto(entry.getKey(), List.copyOf(entry.getValue())));
		}
		BigDecimal progress = total == 0 ? BigDecimal.ZERO
				: BigDecimal.valueOf(checked * 100L).divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP);
		return new ChecklistView(tripId, groups, total, checked, progress);
	}

	@Transactional
	public ChecklistView generate(UUID authUid, String email, long tripId, GenerateChecklistRequest request) {
		long userId = requireTrip(authUid, tripId);
		boolean keep = request != null && request.keepChecked();
		Map<String, ChecklistItemDto> existingByKey = new LinkedHashMap<>();
		if (keep) {
			for (ChecklistItemDto item : allItems(userId, tripId)) {
				existingByKey.put(key(item.category(), item.name()), item);
			}
		}
		else {
			jdbcTemplate.update("delete from public.checklist_items where user_id = ? and trip_id = ?", userId, tripId);
		}
		TripInfo trip = tripInfo(tripId);
		String season = request == null || request.season() == null ? "" : request.season();
		List<String> scenes = request == null || request.scenes() == null ? List.of() : request.scenes();
		List<TemplateItem> templates = new ArrayList<>();
		templates.add(new TemplateItem("证件", "身份证", 1));
		templates.add(new TemplateItem("证件", "银行卡", 1));
		templates.add(new TemplateItem("电子", "手机充电器", 1));
		templates.add(new TemplateItem("电子", "充电宝", 1));
		templates.add(new TemplateItem("电子", "耳机", 1));
		templates.add(new TemplateItem("洗护", "牙刷牙膏", 1));
		templates.add(new TemplateItem("洗护", "洗面奶", 1));
		templates.add(new TemplateItem("洗护", "防晒霜", 1));
		templates.add(new TemplateItem("衣物", "换洗衣物", Math.min(Math.max(trip.days(), 1), 5)));
		templates.add(new TemplateItem("衣物", "舒适鞋", 1));
		templates.add(new TemplateItem("衣物", season.contains("冬") || season.contains("秋") ? "保暖外套" : "薄外套", 1));
		templates.add(new TemplateItem("药品", "常用药", 1));
		templates.add(new TemplateItem("药品", "创可贴", 1));
		templates.add(new TemplateItem("其他", "水杯", 1));
		templates.add(new TemplateItem("其他", "雨伞", 1));
		if (trip.destination() != null && !trip.destination().isBlank()) {
			String dest = trip.destination().trim();
			if (dest.codePointCount(0, dest.length()) > 16) {
				dest = dest.substring(0, dest.offsetByCodePoints(0, 16));
			}
			templates.add(new TemplateItem("其他", dest + "地图", 1));
			templates.add(new TemplateItem("其他", dest + "攻略", 1));
		}
		if (scenes.stream().anyMatch(scene -> scene.contains("徒步"))) {
			templates.add(new TemplateItem("衣物", "徒步鞋", 1));
		}
		if (scenes.stream().anyMatch(scene -> scene.contains("海") || scene.contains("游泳"))) {
			templates.add(new TemplateItem("其他", "泳衣", 1));
		}
		if (scenes.stream().anyMatch(scene -> scene.contains("拍照"))) {
			templates.add(new TemplateItem("电子", "相机", 1));
		}
		Map<String, TemplateItem> uniqueTemplates = new LinkedHashMap<>();
		for (TemplateItem template : templates) {
			uniqueTemplates.putIfAbsent(key(template.category(), template.name()), template);
		}
		int total = existingByKey.size();
		Map<String, Integer> categoryCounts = new LinkedHashMap<>();
		for (ChecklistItemDto existing : existingByKey.values()) {
			categoryCounts.merge(existing.category(), 1, Integer::sum);
		}
		for (TemplateItem template : uniqueTemplates.values()) {
			if (existingByKey.containsKey(key(template.category(), template.name()))) {
				continue;
			}
			if (total >= MAX_TOTAL || categoryCounts.getOrDefault(template.category(), 0) >= MAX_PER_CATEGORY) {
				continue;
			}
			jdbcTemplate.update("""
					insert into public.checklist_items (user_id, trip_id, category, name, quantity, checked)
					values (?, ?, ?, ?, ?, false)
					""", userId, tripId, template.category(), template.name(), template.quantity());
			total++;
			categoryCounts.merge(template.category(), 1, Integer::sum);
		}
		return get(authUid, tripId);
	}

	@Transactional
	public ChecklistView checkAll(UUID authUid, long tripId, boolean checked) {
		long userId = requireTrip(authUid, tripId);
		jdbcTemplate.update("""
				update public.checklist_items set checked = ?, updated_at = now()
				where user_id = ? and trip_id = ?
				""", checked, userId, tripId);
		return get(authUid, tripId);
	}

	@Transactional
	public ChecklistView add(UUID authUid, long tripId, AddChecklistRequest request) {
		long userId = requireTrip(authUid, tripId);
		String category = validateCategory(request.category());
		String name = validateName(request.name());
		int quantity = validateQuantity(request.quantity());
		List<ChecklistItemDto> existing = jdbcTemplate.query("""
				select id, category, name, quantity, checked from public.checklist_items
				where user_id = ? and trip_id = ? and category = ? and lower(name) = lower(?)
				""", (rs, rowNum) -> new ChecklistItemDto(rs.getLong("id"), rs.getString("category"),
				rs.getString("name"), rs.getInt("quantity"), rs.getBoolean("checked")), userId, tripId, category, name);
		if (!existing.isEmpty()) {
			ChecklistItemDto item = existing.get(0);
			int merged = Math.min(99, item.quantity() + quantity);
			jdbcTemplate.update("update public.checklist_items set quantity = ?, updated_at = now() where id = ?",
					merged, item.id());
			return get(authUid, tripId);
		}
		List<ChecklistItemDto> items = allItems(userId, tripId);
		if (items.size() >= MAX_TOTAL) {
			throw new IllegalArgumentException("清单已达 80 项上限");
		}
		long categoryCount = items.stream().filter(item -> item.category().equals(category)).count();
		if (categoryCount >= MAX_PER_CATEGORY) {
			throw new IllegalArgumentException("该分类已达 20 项上限");
		}
		jdbcTemplate.update("""
				insert into public.checklist_items (user_id, trip_id, category, name, quantity)
				values (?, ?, ?, ?, ?)
				""", userId, tripId, category, name, quantity);
		return get(authUid, tripId);
	}

	@Transactional
	public ChecklistView update(UUID authUid, long itemId, UpdateChecklistRequest request) {
		List<ItemWithOwner> rows = jdbcTemplate.query("""
				select i.id, i.user_id, i.trip_id, i.category, i.name, i.quantity, i.checked
				from public.checklist_items i join public.users u on u.id = i.user_id
				where i.id = ? and u.auth_uid = ?
				""", (rs, rowNum) -> new ItemWithOwner(rs.getLong("id"), rs.getLong("user_id"),
				rs.getLong("trip_id"), new ChecklistItemDto(rs.getLong("id"), rs.getString("category"),
				rs.getString("name"), rs.getInt("quantity"), rs.getBoolean("checked"))), itemId, authUid);
		if (rows.isEmpty()) {
			throw new IllegalArgumentException("清单项不存在或无权操作");
		}
		ItemWithOwner current = rows.get(0);
		ChecklistItemDto item = current.item();
		boolean checked = request.checked() == null ? item.checked() : request.checked();
		String name = request.name() == null ? item.name() : validateName(request.name());
		int quantity = request.quantity() == null ? item.quantity() : validateQuantity(request.quantity());
		if (!name.equalsIgnoreCase(item.name())) {
			Integer duplicate = jdbcTemplate.queryForObject("""
					select count(*) from public.checklist_items
					where trip_id = ? and category = ? and lower(name) = lower(?) and id <> ?
					""", Integer.class, current.tripId(), item.category(), name, itemId);
			if (duplicate != null && duplicate > 0) {
				throw new IllegalArgumentException("同分类已存在该物品");
			}
		}
		jdbcTemplate.update("""
				update public.checklist_items set name = ?, quantity = ?, checked = ?, updated_at = now()
				where id = ? and user_id = ?
				""", name, quantity, checked, itemId, current.userId());
		return get(authUid, current.tripId());
	}

	@Transactional
	public void delete(UUID authUid, long itemId) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		int changed = userId == null ? 0 : jdbcTemplate.update(
				"delete from public.checklist_items where id = ? and user_id = ?", itemId, userId);
		if (changed == 0) {
			throw new IllegalArgumentException("清单项不存在或无权操作");
		}
	}

	private List<ChecklistItemDto> allItems(long userId, long tripId) {
		return jdbcTemplate.query("""
				select id, category, name, quantity, checked
				from public.checklist_items where user_id = ? and trip_id = ? order by id
				""", (rs, rowNum) -> new ChecklistItemDto(rs.getLong("id"), rs.getString("category"),
				rs.getString("name"), rs.getInt("quantity"), rs.getBoolean("checked")), userId, tripId);
	}

	private long requireTrip(UUID authUid, long tripId) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			throw new TripNotFoundException("行程不存在或已删除");
		}
		Integer count = jdbcTemplate.queryForObject("select count(*) from public.trips where id = ? and user_id = ?",
				Integer.class, tripId, userId);
		if (count == null || count == 0) {
			throw new TripNotFoundException("行程不存在或已删除");
		}
		return userId;
	}

	private TripInfo tripInfo(long tripId) {
		List<TripInfo> rows = jdbcTemplate.query("select days, destination from public.trips where id = ?",
				(rs, rowNum) -> new TripInfo(rs.getInt("days"), rs.getString("destination")), tripId);
		return rows.isEmpty() ? new TripInfo(1, null) : rows.get(0);
	}

	private static String validateCategory(String value) {
		String category = value == null ? "" : value.trim();
		if (!CATEGORIES.contains(category)) {
			throw new IllegalArgumentException("清单分类不正确");
		}
		return category;
	}

	private static String validateName(String value) {
		String name = value == null ? "" : value.trim();
		if (name.isEmpty() || name.codePointCount(0, name.length()) > 20) {
			throw new IllegalArgumentException("物品名称需为 1–20 字");
		}
		return name;
	}

	private static int validateQuantity(Integer value) {
		int quantity = value == null ? 1 : value;
		if (quantity < 1 || quantity > 99) {
			throw new IllegalArgumentException("数量需为 1–99");
		}
		return quantity;
	}

	private static String key(String category, String name) {
		return category + "\u0001" + name.toLowerCase(Locale.ROOT);
	}

	private record TemplateItem(String category, String name, int quantity) {
	}

	private record TripInfo(int days, String destination) {
	}

	private record ItemWithOwner(long id, long userId, long tripId, ChecklistItemDto item) {
	}
}

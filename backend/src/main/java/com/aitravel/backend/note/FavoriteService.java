package com.aitravel.backend.note;

import com.aitravel.backend.me.ProfileService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 本人收藏知识库。分类与移动操作按用户串行，笔记互动计数继续由 NoteInteractionService 维护。 */
@Service
public class FavoriteService {

	private static final int MAX_CATEGORIES = 20;
	private static final int MAX_NAME_LENGTH = 20;
	private static final int DEFAULT_SIZE = 12;
	private static final int MAX_SIZE = 20;

	private static final String CATEGORY_COUNTS_SQL = """
			select c.id, c.name, count(n.id) as note_count
			from public.favorite_categories c
			left join public.note_favorites f on f.user_id = c.user_id and f.category_id = c.id
			left join public.travel_note n on n.id = f.note_id and n.status = 'published'
			where c.user_id = ?
			""";

	private final JdbcTemplate jdbcTemplate;
	private final ProfileService profileService;

	public FavoriteService(JdbcTemplate jdbcTemplate, ProfileService profileService) {
		this.jdbcTemplate = jdbcTemplate;
		this.profileService = profileService;
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public FavoriteCatalog catalog(UUID authUid) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			return new FavoriteCatalog(0, 0, List.of());
		}
		List<FavoriteCategory> categories = jdbcTemplate.query(CATEGORY_COUNTS_SQL + """
				group by c.id, c.name
				order by c.id
				""", (rs, rowNum) -> new FavoriteCategory(rs.getLong("id"), rs.getString("name"),
				rs.getLong("note_count")), userId);
		return jdbcTemplate.queryForObject("""
				select count(*) as all_count,
				       count(*) filter (where f.category_id is null) as uncategorized_count
				from public.note_favorites f
				join public.travel_note n on n.id = f.note_id and n.status = 'published'
				where f.user_id = ?
				""", (rs, rowNum) -> new FavoriteCatalog(rs.getLong("all_count"),
				rs.getLong("uncategorized_count"), categories), userId);
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public FavoritePage list(UUID authUid, String category, int page, int size) {
		if (page < 1) {
			throw new IllegalArgumentException("页码必须大于等于 1");
		}
		int safeSize = size <= 0 ? DEFAULT_SIZE : size;
		if (safeSize > MAX_SIZE) {
			throw new IllegalArgumentException("每页最多 20 篇笔记");
		}
		boolean all = "all".equals(category);
		boolean uncategorized = "uncategorized".equals(category);
		Long categoryId = all || uncategorized ? null : parseCategoryId(category);
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (categoryId != null) {
			requireCategory(userId, categoryId);
		}
		if (userId == null) {
			return new FavoritePage(List.of(), page, safeSize, false);
		}

		String filter = all ? "" : (uncategorized ? " and f.category_id is null" : " and f.category_id = ?");
		List<Object> params = new ArrayList<>();
		params.add(userId);
		if (categoryId != null) {
			params.add(categoryId);
		}
		params.add(safeSize + 1);
		params.add((long) (page - 1) * safeSize);
		List<FavoriteItem> items = jdbcTemplate.query("""
				select n.id,
				       coalesce(nullif(u.nickname, ''), nullif(n.author_name, ''), '旅行者') as author_nickname,
				       n.location, n.title, n.tags, n.liked_count,
				       coalesce(n.published_at, n.created_at) as created_at,
				       (select i.image_url from public.travel_note_image i where i.note_id = n.id
				        order by i.sort_order, i.id limit 1) as cover_image_url,
				       f.category_id, f.created_at as collected_at
				from public.note_favorites f
				join public.travel_note n on n.id = f.note_id and n.status = 'published'
				left join public.users u on u.id = n.user_id
				where f.user_id = ?%s
				order by f.created_at desc, f.note_id desc
				limit ? offset ?
				""".formatted(filter), (rs, rowNum) -> new FavoriteItem(NoteQueryService.mapSummaryRow(rs, rowNum),
				rs.getObject("category_id", Long.class), rs.getTimestamp("collected_at").toInstant()), params.toArray());
		boolean hasMore = items.size() > safeSize;
		if (hasMore) {
			items = items.subList(0, safeSize);
		}
		return new FavoritePage(items, page, safeSize, hasMore);
	}

	@Transactional
	public FavoriteCategory createCategory(UUID authUid, String email, String rawName) {
		String name = validateName(rawName);
		long userId = lockOwner(authUid, email);
		checkNameAvailable(userId, null, name);
		Integer count = jdbcTemplate.queryForObject("select count(*) from public.favorite_categories where user_id = ?",
				Integer.class, userId);
		if (count >= MAX_CATEGORIES) {
			throw new IllegalArgumentException("最多创建 20 个分类");
		}
		long id = jdbcTemplate.queryForObject("""
				insert into public.favorite_categories (user_id, name) values (?, ?) returning id
				""", Long.class, userId, name);
		return new FavoriteCategory(id, name, 0);
	}

	@Transactional
	public FavoriteCategory renameCategory(UUID authUid, String email, long categoryId, String rawName) {
		String name = validateName(rawName);
		long userId = lockOwner(authUid, email);
		requireCategory(userId, categoryId);
		checkNameAvailable(userId, categoryId, name);
		jdbcTemplate.update("update public.favorite_categories set name = ? where user_id = ? and id = ?",
				name, userId, categoryId);
		return jdbcTemplate.queryForObject(CATEGORY_COUNTS_SQL + """
				and c.id = ?
				group by c.id, c.name
				""", (rs, rowNum) -> new FavoriteCategory(rs.getLong("id"), rs.getString("name"),
				rs.getLong("note_count")), userId, categoryId);
	}

	@Transactional
	public void deleteCategory(UUID authUid, String email, long categoryId) {
		long userId = lockOwner(authUid, email);
		requireCategory(userId, categoryId);
		// Also rehome unavailable notes so no stale association survives the deletion.
		jdbcTemplate.update("update public.note_favorites set category_id = null where user_id = ? and category_id = ?",
				userId, categoryId);
		jdbcTemplate.update("delete from public.favorite_categories where user_id = ? and id = ?", userId, categoryId);
	}

	@Transactional
	public void moveFavorite(UUID authUid, String email, long noteId, Long categoryId) {
		long userId = lockOwner(authUid, email);
		if (categoryId != null) {
			requireCategory(userId, categoryId);
		}
		// 与点赞/取消收藏及未来撤回共享笔记行锁，避免移动不可用笔记或已取消收藏的笔记。
		if (jdbcTemplate.query("select id from public.travel_note where id = ? and status = 'published' for update",
				(rs, rowNum) -> rs.getLong("id"), noteId).isEmpty()) {
			throw new NoteNotFoundException("该笔记已不可用");
		}
		int changed = jdbcTemplate.update("""
				update public.note_favorites set category_id = ? where user_id = ? and note_id = ?
				""", categoryId, userId, noteId);
		if (changed == 0) {
			throw new FavoriteNotFoundException("该笔记未收藏或已取消收藏");
		}
	}

	private long lockOwner(UUID authUid, String email) {
		long userId = profileService.getOrCreate(authUid, email).id();
		// 同一账号所有分类写入经此锁串行，计数上限与名称修改在同一事务内检查。
		// NO KEY UPDATE 与其他笔记互动插入外键所需的 KEY SHARE 兼容。
		return jdbcTemplate.queryForObject("select id from public.users where id = ? for no key update",
				Long.class, userId);
	}

	private void requireCategory(Long userId, long categoryId) {
		if (userId == null || !Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
				select exists(select 1 from public.favorite_categories where user_id = ? and id = ?)
				""", Boolean.class, userId, categoryId))) {
			throw new FavoriteNotFoundException("分类不存在或已删除");
		}
	}

	private void checkNameAvailable(long userId, Long excludedId, String name) {
		Boolean exists = jdbcTemplate.queryForObject("""
				select exists(select 1 from public.favorite_categories
				              where user_id = ? and lower(name) = lower(?) and id is distinct from ?)
				""", Boolean.class, userId, name, excludedId);
		if (Boolean.TRUE.equals(exists)) {
			throw new IllegalArgumentException("分类名称已存在");
		}
	}

	private static long parseCategoryId(String value) {
		try {
			long id = Long.parseLong(value);
			if (id > 0) {
				return id;
			}
		}
		catch (NumberFormatException ignored) {
			// 非数字分类和非法标识使用统一校验提示。
		}
		throw new IllegalArgumentException("分类标识不正确");
	}

	private static String validateName(String rawName) {
		String name = rawName == null ? "" : rawName.replaceAll("(?U)^[\\s\\uFEFF]+|[\\s\\uFEFF]+$", "");
		if (name.isEmpty() || name.indexOf(0) >= 0 || name.codePointCount(0, name.length()) > MAX_NAME_LENGTH) {
			throw new IllegalArgumentException("分类名称需为 1–20 字");
		}
		if ("全部收藏".equals(name) || "未分类".equals(name)) {
			throw new IllegalArgumentException("该分类名称为固定入口，请使用其他名称");
		}
		return name;
	}
}

package com.aitravel.backend.planning;

import com.aitravel.backend.me.ProfileService;
import java.sql.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 仅按当前登录用户解析收藏资料范围；不信任客户端传入的分类名或笔记内容。 */
@Service
public class FavoritePlanningSourceResolver implements PlanningSourceResolver {

	private static final String NOTE_COLUMNS = "n.id, n.title, n.location, n.content, n.tags";

	private final JdbcTemplate jdbcTemplate;
	private final ProfileService profileService;

	public FavoritePlanningSourceResolver(JdbcTemplate jdbcTemplate, ProfileService profileService) {
		this.jdbcTemplate = jdbcTemplate;
		this.profileService = profileService;
	}

	@Override
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public ResolvedScope resolve(UUID authUid, Map<String, Object> scope) {
		String mode = (String) scope.get("mode");
		if ("normal".equals(mode)) {
			return ResolvedScope.normal();
		}
		Long userId = authUid == null ? null : profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			return ResolvedScope.unavailable("该资料范围暂无可用笔记，请重新选择或切换普通规划。");
		}
		if ("category".equals(mode)) {
			Long categoryId = scope.get("id") == null ? null : ((Number) scope.get("id")).longValue();
			if (categoryId != null && !categoryExists(userId, categoryId)) {
				return ResolvedScope.unavailable("该资料范围已不可用，请重新选择。");
			}
			List<NoteMaterial> notes = jdbcTemplate.query("""
					select %s
					from public.note_favorites f
					join public.travel_note n on n.id = f.note_id and n.status = 'published'
					where f.user_id = ? and %s
					order by f.created_at desc, f.note_id desc
					""".formatted(NOTE_COLUMNS, categoryId == null ? "f.category_id is null" : "f.category_id = ?"),
					(rs, rowNum) -> mapNote(rs), parameters(userId, categoryId));
			return notes.isEmpty()
					? ResolvedScope.unavailable("该资料范围暂无可用笔记，请重新选择或切换普通规划。")
					: ResolvedScope.available(notes, null);
		}
		List<Long> ids = ((List<?>) scope.get("ids")).stream().map(value -> ((Number) value).longValue()).toList();
		String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
		List<Object> params = new ArrayList<>();
		params.add(userId);
		params.addAll(ids);
		List<NoteMaterial> notes = jdbcTemplate.query("""
				select %s
				from public.note_favorites f
				join public.travel_note n on n.id = f.note_id and n.status = 'published'
				where f.user_id = ? and f.note_id in (%s)
				order by f.created_at desc, f.note_id desc
				""".formatted(NOTE_COLUMNS, placeholders),
				(rs, rowNum) -> mapNote(rs), params.toArray());
		if (notes.isEmpty()) {
			return ResolvedScope.unavailable("所选资料范围中的笔记均不可用，请重新选择或切换普通规划。");
		}
		String notice = notes.size() < ids.size() ? "部分手选笔记已不可用，本轮仅使用仍可用的收藏。" : null;
		return ResolvedScope.available(notes, notice);
	}

	@Override
	@Transactional(readOnly = true)
	public Set<Long> publiclyAvailable(Collection<Long> noteIds) {
		if (noteIds == null || noteIds.isEmpty()) {
			return Set.of();
		}
		String placeholders = String.join(",", Collections.nCopies(noteIds.size(), "?"));
		List<Long> ids = jdbcTemplate.query(
				"select id from public.travel_note where status = 'published' and id in (" + placeholders + ")",
				(rs, rowNum) -> rs.getLong("id"), noteIds.toArray());
		return new HashSet<>(ids);
	}

	private boolean categoryExists(long userId, long categoryId) {
		Integer count = jdbcTemplate.queryForObject("""
				select count(*) from public.favorite_categories where user_id = ? and id = ?
				""", Integer.class, userId, categoryId);
		return count != null && count > 0;
	}

	private static Object[] parameters(long userId, Long categoryId) {
		return categoryId == null ? new Object[] { userId } : new Object[] { userId, categoryId };
	}

	private static NoteMaterial mapNote(java.sql.ResultSet rs) throws java.sql.SQLException {
		Array tagArray = rs.getArray("tags");
		List<String> tags = tagArray == null
				? List.of()
				: Arrays.asList((String[]) tagArray.getArray());
		String content = rs.getString("content");
		return new NoteMaterial(
				rs.getLong("id"),
				rs.getString("title"),
				rs.getString("location"),
				content == null ? "" : content,
				tags);
	}
}

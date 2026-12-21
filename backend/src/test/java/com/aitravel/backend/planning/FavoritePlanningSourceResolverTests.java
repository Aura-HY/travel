package com.aitravel.backend.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.aitravel.backend.me.MeResponse;
import com.aitravel.backend.me.ProfileService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class FavoritePlanningSourceResolverTests {

	@Autowired
	private FavoritePlanningSourceResolver resolver;

	@Autowired
	private ProfileService profileService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void resolvesOnlyCurrentUsersPublishedFavoritesWithinScope() {
		UUID authA = UUID.randomUUID();
		UUID authB = UUID.randomUUID();
		MeResponse userA = profileService.getOrCreate(authA, "scope-a-" + authA + "@example.com");
		MeResponse userB = profileService.getOrCreate(authB, "scope-b-" + authB + "@example.com");
		long categoryA = createCategory(userA.id(), "杭州周末");
		long categoryB = createCategory(userB.id(), "苏州周末");
		for (long noteId : List.of(1L, 2L, 3L)) {
			jdbcTemplate.update("insert into public.note_favorites (user_id, note_id) values (?, ?)",
					userA.id(), noteId);
		}
		jdbcTemplate.update("insert into public.note_favorites (user_id, note_id) values (?, ?)", userB.id(), 4L);
		jdbcTemplate.update("update public.note_favorites set category_id = ? where user_id = ? and note_id in (1, 2)",
				categoryA, userA.id());
		jdbcTemplate.update("update public.note_favorites set category_id = ? where user_id = ? and note_id = 4",
				categoryB, userB.id());

		PlanningSourceResolver.ResolvedScope category = resolver.resolve(authA,
				Map.of("mode", "category", "id", categoryA, "name", "杭州周末"));
		assertFalse(category.unavailable());
		assertEquals(java.util.Set.of(1L, 2L), java.util.Set.copyOf(ids(category)));

		Map<String, Object> uncategorizedScope = new LinkedHashMap<>();
		uncategorizedScope.put("mode", "category");
		uncategorizedScope.put("id", null);
		uncategorizedScope.put("name", "未分类");
		PlanningSourceResolver.ResolvedScope uncategorized = resolver.resolve(authA, uncategorizedScope);
		assertEquals(List.of(3L), ids(uncategorized));

		PlanningSourceResolver.ResolvedScope partial = resolver.resolve(authA,
				Map.of("mode", "selected", "ids", List.of(1, 2, 4)));
		assertEquals(java.util.Set.of(1L, 2L), java.util.Set.copyOf(ids(partial)));
		assertTrue(partial.notice().contains("部分手选笔记"));

		assertTrue(resolver.resolve(authA, Map.of("mode", "selected", "ids", List.of(4))).unavailable());
		assertTrue(resolver.resolve(authA,
				Map.of("mode", "category", "id", categoryB, "name", "苏州周末")).unavailable());
		assertEquals(java.util.Set.of(1L, 2L), resolver.publiclyAvailable(List.of(1L, 2L, 999999L)));

		jdbcTemplate.update("update public.note_favorites set category_id = null where user_id = ? and category_id = ?",
				userA.id(), categoryA);
		jdbcTemplate.update("delete from public.favorite_categories where user_id = ? and id = ?",
				userA.id(), categoryA);
		PlanningSourceResolver.ResolvedScope deleted = resolver.resolve(authA,
				Map.of("mode", "category", "id", categoryA, "name", "杭州周末"));
		assertTrue(deleted.unavailable());
		assertEquals("该资料范围已不可用，请重新选择。", deleted.message());
	}

	private long createCategory(long userId, String name) {
		Long id = jdbcTemplate.queryForObject("""
				insert into public.favorite_categories (user_id, name) values (?, ?) returning id
				""", Long.class, userId, name);
		return id == null ? 0 : id;
	}

	private static List<Long> ids(PlanningSourceResolver.ResolvedScope scope) {
		return scope.notes().stream().map(PlanningSourceResolver.NoteMaterial::id).toList();
	}
}

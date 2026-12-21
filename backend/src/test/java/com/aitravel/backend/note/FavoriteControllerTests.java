package com.aitravel.backend.note;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FavoriteControllerTests {

	private static final UUID USER_A = UUID.fromString("c1000000-0000-4000-8000-000000000001");
	private static final UUID USER_B = UUID.fromString("c1000000-0000-4000-8000-000000000002");
	private static final String TOKEN_A = "favorite-test-a";
	private static final String TOKEN_B = "favorite-test-b";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private FavoriteService favoriteService;

	@MockitoBean
	private JwtDecoder jwtDecoder;

	@BeforeEach
	void setUp() {
		mockToken(TOKEN_A, USER_A, "favorite-a@example.com");
		mockToken(TOKEN_B, USER_B, "favorite-b@example.com");
	}

	@Test
	void privateRoutesRequireAuthentication() throws Exception {
		mockMvc.perform(get("/api/favorites")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/favorite-categories")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/favorite-categories").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"出游\"}")).andExpect(status().isUnauthorized());
		mockMvc.perform(patch("/api/favorite-categories/1").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"周末\"}")).andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/favorite-categories/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(patch("/api/favorites/1").contentType(MediaType.APPLICATION_JSON)
				.content("{\"categoryId\":null}")).andExpect(status().isUnauthorized());
	}

	@Test
	void collectionIsUncategorizedAndMovingOrDeletingCategoriesPreservesFavoriteCount() throws Exception {
		int initial = collectedCount(1);
		collect(TOKEN_A, 1);
		mockMvc.perform(get("/api/favorite-categories").header("Authorization", bearer(TOKEN_A)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.allCount").value(1))
			.andExpect(jsonPath("$.uncategorizedCount").value(1))
			.andExpect(jsonPath("$.categories").isEmpty());
		mockMvc.perform(get("/api/favorites").param("category", "uncategorized").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.items[0].note.id").value(1))
			.andExpect(jsonPath("$.items[0].categoryId").doesNotExist())
			.andExpect(jsonPath("$.items[0].collectedAt").isNotEmpty());
		long category = create(TOKEN_A, USER_A, "杭州周末");
		move(TOKEN_A, 1, Long.toString(category));
		mockMvc.perform(get("/api/notes/1").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.collected").value(true))
			.andExpect(jsonPath("$.categoryId").value(category))
			.andExpect(jsonPath("$.categoryName").value("杭州周末"));
		mockMvc.perform(get("/api/notes/1"))
			.andExpect(jsonPath("$.categoryId").doesNotExist())
			.andExpect(jsonPath("$.categoryName").doesNotExist());
		mockMvc.perform(get("/api/favorites").param("category", Long.toString(category)).header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].categoryId").value(category));
		mockMvc.perform(get("/api/favorites").param("category", "uncategorized").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.items").isEmpty());
		mockMvc.perform(patch("/api/favorite-categories/" + category).header("Authorization", bearer(TOKEN_A))
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" 慢游杭州 \"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("慢游杭州"))
			.andExpect(jsonPath("$.noteCount").value(1));
		mockMvc.perform(get("/api/favorite-categories").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.categories[0].name").value("慢游杭州"))
			.andExpect(jsonPath("$.categories[0].noteCount").value(1));
		assertEquals(initial + 1, collectedCount(1));
		mockMvc.perform(delete("/api/favorite-categories/" + category).header("Authorization", bearer(TOKEN_A)))
			.andExpect(status().isNoContent());
		mockMvc.perform(get("/api/favorite-categories").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.allCount").value(1))
			.andExpect(jsonPath("$.uncategorizedCount").value(1))
			.andExpect(jsonPath("$.categories").isEmpty());
		mockMvc.perform(get("/api/favorites").param("category", "all").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.items[0].note.id").value(1))
			.andExpect(jsonPath("$.items[0].categoryId").doesNotExist());
		assertEquals(initial + 1, collectedCount(1));
	}

	@Test
	void uncollectAndRecollectAlwaysReturnsToUncategorized() throws Exception {
		long category = create(TOKEN_A, USER_A, "周末");
		collect(TOKEN_A, 1);
		move(TOKEN_A, 1, Long.toString(category));
		mockMvc.perform(delete("/api/favorites/1").header("Authorization", bearer(TOKEN_A)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.collected").value(false));
		mockMvc.perform(get("/api/favorite-categories").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.allCount").value(0))
			.andExpect(jsonPath("$.categories[0].noteCount").value(0));
		collect(TOKEN_A, 1);
		mockMvc.perform(get("/api/notes/1").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.collected").value(true))
			.andExpect(jsonPath("$.categoryId").doesNotExist());
		move(TOKEN_A, 1, Long.toString(category));
		move(TOKEN_A, 1, "null");
		mockMvc.perform(get("/api/favorites").param("category", "uncategorized").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.items.length()").value(1));
	}

	@Test
	void otherAccountCannotReadRenameDeleteOrMoveAcrossCategories() throws Exception {
		long categoryA = create(TOKEN_A, USER_A, "A 的分类");
		long categoryB = create(TOKEN_B, USER_B, "B 的分类");
		collect(TOKEN_A, 1);
		move(TOKEN_A, 1, Long.toString(categoryA));
		mockMvc.perform(get("/api/favorite-categories").header("Authorization", bearer(TOKEN_B)))
			.andExpect(jsonPath("$.allCount").value(0))
			.andExpect(jsonPath("$.categories.length()").value(1))
			.andExpect(jsonPath("$.categories[0].id").value(categoryB));
		mockMvc.perform(get("/api/favorites").header("Authorization", bearer(TOKEN_B)))
			.andExpect(jsonPath("$.items").isEmpty());
		mockMvc.perform(get("/api/favorites").param("category", Long.toString(categoryA)).header("Authorization", bearer(TOKEN_B)))
			.andExpect(status().isNotFound());
		mockMvc.perform(patch("/api/favorite-categories/" + categoryA).header("Authorization", bearer(TOKEN_B))
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"夺取分类\"}"))
			.andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/favorite-categories/" + categoryA).header("Authorization", bearer(TOKEN_B)))
			.andExpect(status().isNotFound());
		mockMvc.perform(patch("/api/favorites/1").header("Authorization", bearer(TOKEN_B))
				.contentType(MediaType.APPLICATION_JSON).content("{\"categoryId\":" + categoryB + "}"))
			.andExpect(status().isNotFound());
		collect(TOKEN_B, 2);
		mockMvc.perform(patch("/api/favorites/2").header("Authorization", bearer(TOKEN_B))
				.contentType(MediaType.APPLICATION_JSON).content("{\"categoryId\":" + categoryA + "}"))
			.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/notes/1").header("Authorization", bearer(TOKEN_B)))
			.andExpect(jsonPath("$.collected").value(false))
			.andExpect(jsonPath("$.categoryId").doesNotExist())
			.andExpect(jsonPath("$.categoryName").doesNotExist());
		mockMvc.perform(get("/api/notes/1").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.categoryId").value(categoryA))
			.andExpect(jsonPath("$.categoryName").value("A 的分类"));
		mockMvc.perform(get("/api/favorites").header("Authorization", bearer(TOKEN_B)))
			.andExpect(jsonPath("$.items[0].categoryId").doesNotExist());
	}

	@Test
	void databaseRejectsFavoriteAssociationWithAnOtherOwnersCategory() throws Exception {
		long categoryA = create(TOKEN_A, USER_A, "A 的分类");
		collect(TOKEN_B, 1);
		// Last statement in the rollback-only test: the database itself must reject a forged owner/category combination.
		assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
				update public.note_favorites set category_id = ? where user_id = ? and note_id = 1
				""", categoryA, userId(USER_B)));
	}

	@Test
	void categoryNameValidationAndLimitArePerAccount() throws Exception {
		for (String invalid : new String[] {"", "　  ", "全部收藏", " 未分类 ", "字".repeat(21)}) {
			mockMvc.perform(post("/api/favorite-categories").header("Authorization", bearer(TOKEN_A))
					.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + invalid + "\"}"))
				.andExpect(status().isBadRequest());
		}
		long first = create(TOKEN_A, USER_A, "Trip");
		mockMvc.perform(post("/api/favorite-categories").header("Authorization", bearer(TOKEN_A))
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"　TRIP　\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("分类名称已存在"));
		long unicode = create(TOKEN_A, USER_A, "🌿".repeat(20));
		mockMvc.perform(patch("/api/favorite-categories/" + unicode).header("Authorization", bearer(TOKEN_A))
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"TRIP\"}"))
			.andExpect(status().isBadRequest());
		mockMvc.perform(patch("/api/favorite-categories/" + first).header("Authorization", bearer(TOKEN_A))
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"trip\"}"))
			.andExpect(status().isOk());
		for (int index = 0; index < 18; index++) {
			create(TOKEN_A, USER_A, "分类" + index);
		}
		mockMvc.perform(post("/api/favorite-categories").header("Authorization", bearer(TOKEN_A))
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"第21类\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("最多创建 20 个分类"));
		create(TOKEN_B, USER_B, "Trip");
		mockMvc.perform(get("/api/favorite-categories").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.categories.length()").value(20));
	}

	@Test
	void listingIsRecentFirstPagedAndExcludesWithdrawnNotes() throws Exception {
		long category = create(TOKEN_A, USER_A, "行程收藏");
		collect(TOKEN_A, 1);
		collect(TOKEN_A, 2);
		collect(TOKEN_A, 3);
		move(TOKEN_A, 3, Long.toString(category));
		jdbcTemplate.update("update public.note_favorites set created_at = now() - interval '1 minute' where user_id = ? and note_id = 2",
				userId(USER_A));
		jdbcTemplate.update("update public.travel_note set status = 'draft', published_at = null where id = 3");
		mockMvc.perform(get("/api/favorites").param("size", "1").header("Authorization", bearer(TOKEN_A)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items[0].note.id").value(1))
			.andExpect(jsonPath("$.hasMore").value(true));
		mockMvc.perform(get("/api/favorites").param("size", "1").param("page", "2").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.items[0].note.id").value(2))
			.andExpect(jsonPath("$.hasMore").value(false));
		mockMvc.perform(get("/api/favorite-categories").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.allCount").value(2))
			.andExpect(jsonPath("$.uncategorizedCount").value(2))
			.andExpect(jsonPath("$.categories[0].noteCount").value(0));
		mockMvc.perform(patch("/api/favorites/3").header("Authorization", bearer(TOKEN_A))
				.contentType(MediaType.APPLICATION_JSON).content("{\"categoryId\":null}"))
			.andExpect(status().isNotFound());
		mockMvc.perform(delete("/api/favorite-categories/" + category).header("Authorization", bearer(TOKEN_A)))
			.andExpect(status().isNoContent());
		// A withdrawn note remains hidden, but deleting the category removes its association.
		assertEquals(1, jdbcTemplate.queryForObject("""
				select count(*) from public.note_favorites where user_id = ? and note_id = 3 and category_id is null
				""", Integer.class, userId(USER_A)));
	}

	@Test
	void invalidPaginationAndMissingMoveFieldAreRejected() throws Exception {
		long category = create(TOKEN_A, USER_A, "慢游");
		collect(TOKEN_A, 1);
		move(TOKEN_A, 1, Long.toString(category));
		mockMvc.perform(patch("/api/favorites/1").header("Authorization", bearer(TOKEN_A))
				.contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/notes/1").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.categoryId").value(category));
		mockMvc.perform(get("/api/favorites").param("category", "javascript").header("Authorization", bearer(TOKEN_A)))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/favorites").param("page", "0").header("Authorization", bearer(TOKEN_A)))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/favorites").param("size", "21").header("Authorization", bearer(TOKEN_A)))
			.andExpect(status().isBadRequest());
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void simultaneousCategoryCreationCannotExceedTwenty() throws Exception {
		UUID user = UUID.randomUUID();
		String email = "favorite-concurrency-" + user + "@example.com";
		ExecutorService executor = Executors.newFixedThreadPool(2);
		CountDownLatch start = new CountDownLatch(1);
		try {
			for (int index = 0; index < 19; index++) {
				favoriteService.createCategory(user, email, "已有分类" + index);
			}
			Future<FavoriteCategory> first = executor.submit(() -> {
				start.await();
				return favoriteService.createCategory(user, email, "新建 A");
			});
			Future<FavoriteCategory> second = executor.submit(() -> {
				start.await();
				return favoriteService.createCategory(user, email, "新建 B");
			});
			start.countDown();
			int successful = 0;
			for (Future<FavoriteCategory> future : java.util.List.of(first, second)) {
				try {
					future.get(15, TimeUnit.SECONDS);
					successful++;
				}
				catch (ExecutionException exception) {
					assertEquals(IllegalArgumentException.class, exception.getCause().getClass());
					assertEquals("最多创建 20 个分类", exception.getCause().getMessage());
				}
			}
			assertEquals(1, successful);
			assertEquals(20, favoriteService.catalog(user).categories().size());
		}
		finally {
			start.countDown();
			executor.shutdownNow();
			executor.awaitTermination(15, TimeUnit.SECONDS);
			jdbcTemplate.update("delete from public.users where auth_uid = ?", user);
		}
	}

	private long create(String token, UUID owner, String name) throws Exception {
		mockMvc.perform(post("/api/favorite-categories").header("Authorization", bearer(token))
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.noteCount").value(0));
		return jdbcTemplate.queryForObject("select id from public.favorite_categories where user_id = ? and name = ?",
				Long.class, userId(owner), name);
	}

	private void collect(String token, long noteId) throws Exception {
		mockMvc.perform(post("/api/favorites").header("Authorization", bearer(token))
				.contentType(MediaType.APPLICATION_JSON).content("{\"noteId\":" + noteId + "}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.collected").value(true));
	}

	private void move(String token, long noteId, String category) throws Exception {
		mockMvc.perform(patch("/api/favorites/" + noteId).header("Authorization", bearer(token))
				.contentType(MediaType.APPLICATION_JSON).content("{\"categoryId\":" + category + "}"))
			.andExpect(status().isNoContent());
	}

	private long userId(UUID owner) {
		return jdbcTemplate.queryForObject("select id from public.users where auth_uid = ?", Long.class, owner);
	}

	private int collectedCount(long noteId) {
		return jdbcTemplate.queryForObject("select collected_count from public.travel_note where id = ?", Integer.class, noteId);
	}

	private void mockToken(String token, UUID uid, String email) {
		when(jwtDecoder.decode(token)).thenReturn(Jwt.withTokenValue(token)
			.header("alg", "ES256")
			.subject(uid.toString())
			.claim("email", email)
			.claim("aud", "authenticated")
			.issuedAt(Instant.now().minusSeconds(60))
			.expiresAt(Instant.now().plusSeconds(3600))
			.build());
	}

	private static String bearer(String token) {
		return "Bearer " + token;
	}
}

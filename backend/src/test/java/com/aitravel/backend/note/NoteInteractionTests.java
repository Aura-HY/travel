package com.aitravel.backend.note;

import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
class NoteInteractionTests {

	private static final UUID USER_A = UUID.fromString("c0000000-0000-4000-8000-000000000001");
	private static final UUID USER_B = UUID.fromString("c0000000-0000-4000-8000-000000000002");
	private static final String TOKEN_A = "note-test-a";
	private static final String TOKEN_B = "note-test-b";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private NoteInteractionService interactionService;

	@MockitoBean
	private JwtDecoder jwtDecoder;

	@BeforeEach
	void setUp() {
		mockToken(TOKEN_A, USER_A, "note-a@example.com");
		mockToken(TOKEN_B, USER_B, "note-b@example.com");
	}

	@Test
	void guestCanReadDetailAndCommentsButCannotWrite() throws Exception {
		mockMvc.perform(get("/api/notes/1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.liked").value(false))
			.andExpect(jsonPath("$.collected").value(false));
		mockMvc.perform(get("/api/notes/1/comments"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items[0].authorNickname").isNotEmpty())
			.andExpect(jsonPath("$.items[0].mine").value(false))
			.andExpect(jsonPath("$.totalCount").value(count("comment_count")));

		mockMvc.perform(post("/api/notes/1/like")).andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/notes/1/like")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/notes/1/comments").contentType(MediaType.APPLICATION_JSON)
				.content("{\"content\":\"你好\"}")).andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/comments/1")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/favorites").contentType(MediaType.APPLICATION_JSON)
				.content("{\"noteId\":1}")).andExpect(status().isUnauthorized());
		mockMvc.perform(delete("/api/favorites/1")).andExpect(status().isUnauthorized());
	}

	@Test
	void likeAndUnlikeAreIdempotentAndPersonalized() throws Exception {
		int initial = count("liked_count");
		for (int i = 0; i < 2; i++) {
			mockMvc.perform(post("/api/notes/1/like").header("Authorization", bearer(TOKEN_A)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.liked").value(true))
				.andExpect(jsonPath("$.likeCount").value(initial + 1));
		}
		mockMvc.perform(get("/api/notes/1").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.liked").value(true))
			.andExpect(jsonPath("$.likeCount").value(initial + 1));
		mockMvc.perform(get("/api/notes/1").header("Authorization", bearer(TOKEN_B)))
			.andExpect(jsonPath("$.liked").value(false));
		mockMvc.perform(get("/api/notes/1")).andExpect(jsonPath("$.liked").value(false));
		mockMvc.perform(delete("/api/notes/1/like").header("Authorization", bearer(TOKEN_B)))
			.andExpect(jsonPath("$.likeCount").value(initial + 1));
		for (int i = 0; i < 2; i++) {
			mockMvc.perform(delete("/api/notes/1/like").header("Authorization", bearer(TOKEN_A)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.liked").value(false))
				.andExpect(jsonPath("$.likeCount").value(initial));
		}
	}

	@Test
	void commentsTrimTextAndOnlyTheAuthorCanDelete() throws Exception {
		int initial = count("comment_count");
		mockMvc.perform(post("/api/notes/1/comments").header("Authorization", bearer(TOKEN_A))
				.contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"　很喜欢这条路线！  \"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content").value("很喜欢这条路线！"))
			.andExpect(jsonPath("$.mine").value(true))
			.andExpect(jsonPath("$.createdAt").isNotEmpty());

		long id = jdbcTemplate.queryForObject("""
				select c.id from public.note_comments c join public.users u on u.id = c.user_id
				where u.auth_uid = ? and c.note_id = 1
				""", Long.class, USER_A);
		mockMvc.perform(get("/api/notes/1/comments").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.items[0].id").value(id))
			.andExpect(jsonPath("$.items[0].mine").value(true))
			.andExpect(jsonPath("$.totalCount").value(initial + 1));
		mockMvc.perform(get("/api/notes/1/comments").header("Authorization", bearer(TOKEN_B)))
			.andExpect(jsonPath("$.items[0].mine").value(false));
		mockMvc.perform(delete("/api/comments/" + id).header("Authorization", bearer(TOKEN_B)))
			.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/notes/1"))
			.andExpect(jsonPath("$.commentCount").value(initial + 1));

		mockMvc.perform(delete("/api/comments/" + id).header("Authorization", bearer(TOKEN_A)))
			.andExpect(status().isNoContent());
		mockMvc.perform(delete("/api/comments/" + id).header("Authorization", bearer(TOKEN_A)))
			.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/notes/1/comments"))
			.andExpect(jsonPath("$.totalCount").value(initial));
	}

	@Test
	void commentValidationUsesTrimmedUnicodeCharacterCount() throws Exception {
		for (String value : new String[] {"", "　  ", "字".repeat(301)}) {
			mockMvc.perform(post("/api/notes/1/comments").header("Authorization", bearer(TOKEN_A))
					.contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"" + value + "\"}"))
				.andExpect(status().isBadRequest());
		}
		mockMvc.perform(post("/api/notes/1/comments").header("Authorization", bearer(TOKEN_A))
				.contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/notes/1/comments").header("Authorization", bearer(TOKEN_A))
				.contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"" + "🌿".repeat(300) + "\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content").value("🌿".repeat(300)));
	}

	@Test
	void commentsAreNewestFirstAndLimitedToTwenty() throws Exception {
		jdbcTemplate.update("""
				insert into public.note_comments (note_id, user_id, content, created_at)
				select 2, 1, '第' || i || '条', now() from generate_series(1, 23) as i
				""");
		jdbcTemplate.update("update public.travel_note set comment_count = 23 where id = 2");

		mockMvc.perform(get("/api/notes/2/comments").param("size", "50"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.size").value(20))
			.andExpect(jsonPath("$.items.length()").value(20))
			.andExpect(jsonPath("$.items[0].content").value("第23条"))
			.andExpect(jsonPath("$.hasMore").value(true))
			.andExpect(jsonPath("$.totalCount").value(23));
		mockMvc.perform(get("/api/notes/2/comments").param("page", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(3))
			.andExpect(jsonPath("$.items[0].content").value("第3条"))
			.andExpect(jsonPath("$.hasMore").value(false));
		mockMvc.perform(get("/api/notes/2/comments").param("page", "0"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void favoritesAreIdempotentAndPrivate() throws Exception {
		int initial = count("collected_count");
		for (int i = 0; i < 2; i++) {
			mockMvc.perform(post("/api/favorites").header("Authorization", bearer(TOKEN_A))
					.contentType(MediaType.APPLICATION_JSON).content("{\"noteId\":1}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.collected").value(true))
				.andExpect(jsonPath("$.collectedCount").value(initial + 1));
		}
		mockMvc.perform(get("/api/notes/1").header("Authorization", bearer(TOKEN_A)))
			.andExpect(jsonPath("$.collected").value(true));
		mockMvc.perform(get("/api/notes/1").header("Authorization", bearer(TOKEN_B)))
			.andExpect(jsonPath("$.collected").value(false));
		mockMvc.perform(delete("/api/favorites/1").header("Authorization", bearer(TOKEN_B)))
			.andExpect(jsonPath("$.collectedCount").value(initial + 1));
		for (int i = 0; i < 2; i++) {
			mockMvc.perform(delete("/api/favorites/1").header("Authorization", bearer(TOKEN_A)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.collected").value(false))
				.andExpect(jsonPath("$.collectedCount").value(initial));
		}
	}

	@Test
	void withdrawnNotesCannotBeReadOrReceiveInteractions() throws Exception {
		jdbcTemplate.update("update public.travel_note set status = 'draft', published_at = null where id = 1");
		mockMvc.perform(get("/api/notes/1")).andExpect(status().isNotFound());
		mockMvc.perform(get("/api/notes/1/comments")).andExpect(status().isNotFound());
		mockMvc.perform(post("/api/notes/1/like").header("Authorization", bearer(TOKEN_A)))
			.andExpect(status().isNotFound());
		mockMvc.perform(post("/api/notes/1/comments").header("Authorization", bearer(TOKEN_A))
				.contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"你好\"}"))
			.andExpect(status().isNotFound());
		mockMvc.perform(post("/api/favorites").header("Authorization", bearer(TOKEN_A))
				.contentType(MediaType.APPLICATION_JSON).content("{\"noteId\":1}"))
			.andExpect(status().isNotFound());
	}

	@Test
	void matchingEmailDoesNotTakeOverAnExistingVirtualAuthor() throws Exception {
		jdbcTemplate.update("update public.users set email = 'note-a@example.com' where id = 1");
		mockMvc.perform(post("/api/notes/1/like").header("Authorization", bearer(TOKEN_A)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.liked").value(true));

		assertNull(jdbcTemplate.queryForObject("select auth_uid from public.users where id = 1", UUID.class));
		assertEquals(1, jdbcTemplate.queryForObject("""
				select count(*) from public.users where auth_uid = ? and source = 'auth'
				""", Integer.class, USER_A));
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void concurrentFirstLikesCreateOnlyOneProfileAndOneLike() throws Exception {
		UUID user = UUID.randomUUID();
		String email = "note-concurrency-" + user + "@example.com";
		int initial = count("liked_count");
		ExecutorService executor = Executors.newFixedThreadPool(2);
		CountDownLatch start = new CountDownLatch(1);
		try {
			Future<LikeState> first = executor.submit(() -> {
				start.await();
				return interactionService.setLiked(1, user, email, true);
			});
			Future<LikeState> second = executor.submit(() -> {
				start.await();
				return interactionService.setLiked(1, user, email, true);
			});
			start.countDown();
			assertEquals(new LikeState(true, initial + 1), first.get(15, TimeUnit.SECONDS));
			assertEquals(new LikeState(true, initial + 1), second.get(15, TimeUnit.SECONDS));
			assertEquals(1, jdbcTemplate.queryForObject(
					"select count(*) from public.users where auth_uid = ?", Integer.class, user));
			assertEquals(initial + 1, count("liked_count"));
		}
		finally {
			start.countDown();
			executor.shutdownNow();
			executor.awaitTermination(15, TimeUnit.SECONDS);
			interactionService.setLiked(1, user, email, false);
			jdbcTemplate.update("delete from public.users where auth_uid = ?", user);
		}
	}

	private int count(String counter) {
		return jdbcTemplate.queryForObject("select " + counter + " from public.travel_note where id = 1", Integer.class);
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

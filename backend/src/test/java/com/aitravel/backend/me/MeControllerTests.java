package com.aitravel.backend.me;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;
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

/**
 * /api/me：只信任验签后的 sub，首次请求创建 users 行，昵称 1–24 字。
 */
@SpringBootTest
@AutoConfigureMockMvc
class MeControllerTests {

	private static final UUID AUTH_UID = UUID.fromString("22222222-2222-4222-8222-222222222222");
	private static final String EMAIL = "dev-me@example.com";
	private static final String TOKEN = "test-supabase-access-token";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoBean
	private JwtDecoder jwtDecoder;

	@Test
	void rejectsRequestWithoutToken() throws Exception {
		mockMvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
	}

	@Test
	void createsAndReturnsProfileForVerifiedToken() throws Exception {
		mockValidToken();
		jdbcTemplate.update("delete from public.users where auth_uid = ?", AUTH_UID);

		mockMvc.perform(get("/api/me").header("Authorization", bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.authUid").value(AUTH_UID.toString()))
			.andExpect(jsonPath("$.email").value(EMAIL))
			.andExpect(jsonPath("$.nickname").value("dev-me"))
			.andExpect(jsonPath("$.id").isNumber());

		mockMvc.perform(get("/api/me").header("Authorization", bearer()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.nickname").value("dev-me"));

		Integer count = jdbcTemplate.queryForObject(
				"select count(*) from public.users where auth_uid = ?", Integer.class, AUTH_UID);
		org.junit.jupiter.api.Assertions.assertEquals(1, count);
	}

	@Test
	void updatesNicknameAndRejectsInvalidInput() throws Exception {
		mockValidToken();
		jdbcTemplate.update("delete from public.users where auth_uid = ?", AUTH_UID);

		mockMvc.perform(patch("/api/me")
				.header("Authorization", bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"nickname\":\"  小满  \"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.nickname").value("小满"));

		mockMvc.perform(patch("/api/me")
				.header("Authorization", bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"nickname\":\"   \"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(patch("/api/me")
				.header("Authorization", bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"nickname\":\"这个昵称超过二十四个字符这个昵称超过二十四个字符啦\"}"))
			.andExpect(status().isBadRequest());
	}

	private void mockValidToken() {
		Jwt jwt = Jwt.withTokenValue(TOKEN)
			.header("alg", "ES256")
			.subject(AUTH_UID.toString())
			.claim("email", EMAIL)
			.claim("aud", "authenticated")
			.issuedAt(Instant.now().minusSeconds(60))
			.expiresAt(Instant.now().plusSeconds(3600))
			.build();
		when(jwtDecoder.decode(anyString())).thenReturn(jwt);
	}

	private static String bearer() {
		return "Bearer " + TOKEN;
	}
}

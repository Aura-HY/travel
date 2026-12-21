package com.aitravel.backend.planning;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@AutoConfigureMockMvc
class PlanningControllerTests {

	private static final String TOKEN = "test-planning-access-token";
	private static final UUID AUTH_UID = UUID.fromString("33333333-3333-4333-8333-333333333333");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private PlanningService planningService;

	@MockitoBean
	private JwtDecoder jwtDecoder;

	@Test
	void rejectsAnonymousRequest() throws Exception {
		mockMvc.perform(post("/api/planning/messages")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"message\":\"想去杭州\",\"conditions\":{},\"scope\":{\"mode\":\"normal\"}}"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void validatesRequestAndReturnsPlanningResponse() throws Exception {
		mockValidToken();
		when(planningService.respond(any(UUID.class), eq("想去杭州"), anyMap(), anyMap(), anyString()))
			.thenReturn(new PlanningService.Response("打算旅行几天？首版支持 1–7 天。", Map.of("destination", "杭州")));

		mockMvc.perform(post("/api/planning/messages")
				.header("Authorization", "Bearer " + TOKEN)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"message\":\"想去杭州\",\"conditions\":{},\"scope\":{\"mode\":\"normal\"}}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.reply").value("打算旅行几天？首版支持 1–7 天。"))
			.andExpect(jsonPath("$.conditions.destination").value("杭州"));

		mockMvc.perform(post("/api/planning/messages")
				.header("Authorization", "Bearer " + TOKEN)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"message\":\"   \",\"conditions\":{},\"scope\":{\"mode\":\"normal\"}}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.message").value("请先输入旅行需求"));

		mockMvc.perform(post("/api/planning/messages")
				.header("Authorization", "Bearer " + TOKEN)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"message\":\"想去杭州\",\"conditions\":{}}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.message").value("资料范围不能为空"));
	}

	@Test
	void mapsUnavailableServiceTo503Json() throws Exception {
		mockValidToken();
		when(planningService.respond(any(UUID.class), eq("触发失败"), anyMap(), anyMap(), anyString()))
			.thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "规划服务暂不可用，请稍后重试"));

		mockMvc.perform(post("/api/planning/messages")
				.header("Authorization", "Bearer " + TOKEN)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"message\":\"触发失败\",\"conditions\":{},\"scope\":{\"mode\":\"normal\"}}"))
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
			.andExpect(jsonPath("$.message").value("规划服务暂不可用，请稍后重试"));

		when(planningService.respond(any(UUID.class), eq("资料已失效"), anyMap(), anyMap(), anyString()))
			.thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "该资料范围已不可用，请重新选择。"));

		mockMvc.perform(post("/api/planning/messages")
				.header("Authorization", "Bearer " + TOKEN)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"message\":\"资料已失效\",\"conditions\":{},\"scope\":{\"mode\":\"category\",\"id\":7,\"name\":\"杭州\"}}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("SCOPE_UNAVAILABLE"))
			.andExpect(jsonPath("$.message").value("该资料范围已不可用，请重新选择。"));
	}

	private void mockValidToken() {
		Jwt jwt = Jwt.withTokenValue(TOKEN)
			.header("alg", "ES256")
			.subject(AUTH_UID.toString())
			.claim("email", "planning@example.com")
			.claim("aud", "authenticated")
			.issuedAt(Instant.now().minusSeconds(60))
			.expiresAt(Instant.now().plusSeconds(3600))
			.build();
		when(jwtDecoder.decode(anyString())).thenReturn(jwt);
	}
}

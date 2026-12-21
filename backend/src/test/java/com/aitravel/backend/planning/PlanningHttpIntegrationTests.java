package com.aitravel.backend.planning;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aitravel.backend.me.MeResponse;
import com.aitravel.backend.me.ProfileService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

/** 真实 JWT -> Controller -> PlanningService -> 收藏范围解析 -> LLM stub 的 HTTP 契约验证。 */
@SpringBootTest
@AutoConfigureMockMvc
class PlanningHttpIntegrationTests {

	private static final JsonMapper JSON = new JsonMapper();
	private static final HttpServer MODEL = startModelServer();
	private static final BlockingQueue<String> MODEL_RESPONSES = new LinkedBlockingQueue<>();
	private static final AtomicInteger MODEL_CALLS = new AtomicInteger();
	private static final UUID AUTH_UID = UUID.fromString("55555555-5555-4555-8555-555555555555");
	private static final String TOKEN = "planning-http-test-token";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ProfileService profileService;

	@MockitoBean
	private JwtDecoder jwtDecoder;

	@DynamicPropertySource
	static void modelProperties(DynamicPropertyRegistry registry) {
		registry.add("PLANNING_LLM_URL",
				() -> "http://127.0.0.1:" + MODEL.getAddress().getPort() + "/v1/chat/completions");
		registry.add("PLANNING_LLM_MODEL", () -> "test-model");
		registry.add("PLANNING_LLM_API_KEY", () -> "test-key");
	}

	@BeforeEach
	void prepareUserAndToken() {
		MODEL_RESPONSES.clear();
		MODEL_CALLS.set(0);
		mockValidToken();
		MeResponse user = profileService.getOrCreate(AUTH_UID, "planning-http-" + AUTH_UID + "@example.com");
		jdbcTemplate.update("delete from public.note_favorites where user_id = ?", user.id());
		jdbcTemplate.update("delete from public.favorite_categories where user_id = ?", user.id());
	}

	@AfterEach
	void cleanUp() {
		Long userId = profileService.findIdByAuthUid(AUTH_UID).orElse(null);
		if (userId != null) {
			jdbcTemplate.update("delete from public.note_favorites where user_id = ?", userId);
			jdbcTemplate.update("delete from public.favorite_categories where user_id = ?", userId);
		}
	}

	@Test
	void selectedScopeItineraryDropsOutOfScopeCitationsThroughHttp() throws Exception {
		MeResponse user = profileService.getOrCreate(AUTH_UID, "planning-http-" + AUTH_UID + "@example.com");
		jdbcTemplate.update("insert into public.note_favorites (user_id, note_id) values (?, 1)", user.id());
		MODEL_RESPONSES.add(inner("已记录", conditions("杭州", 2, "步行和公共交通", null)));
		MODEL_RESPONSES.add("""
				{"reply":"杭州两天慢游","dayPlans":[
				  {"day":1,"items":[
				    {"title":"西湖清晨","detail":"从断桥出发","noteId":1},
				    {"title":"河坊街","detail":"逛老街","noteId":99}]},
				  {"day":2,"items":[{"title":"自由安排","detail":"慢慢逛","noteId":null}]}
				],"tips":["出发前核验开放时间与票价。"]}
				""");

		mockMvc.perform(post("/api/planning/messages")
				.header("Authorization", "Bearer " + TOKEN)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"message\":\"杭州两天，步行和公共交通\",\"conditions\":{},"
						+ "\"scope\":{\"mode\":\"selected\",\"ids\":[1]}}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("itinerary"))
			.andExpect(jsonPath("$.sources.length()").value(1))
			.andExpect(jsonPath("$.sources[0].noteId").value(1))
			.andExpect(jsonPath("$.sources[0].available").value(true))
			.andExpect(jsonPath("$.plan.dayPlans[0].items[1].noteId").value(nullValue()))
			.andExpect(jsonPath("$.notice").value(org.hamcrest.Matchers.containsString("不在当前资料范围")));
		assertEquals(2, MODEL_CALLS.get());
	}

	@Test
	void selectedScopeQuestionAnswersWithActualCitationOnly() throws Exception {
		MeResponse user = profileService.getOrCreate(AUTH_UID, "planning-http-" + AUTH_UID + "@example.com");
		jdbcTemplate.update("insert into public.note_favorites (user_id, note_id) values (?, 1)", user.id());
		MODEL_RESPONSES.add("{\"reply\":\"从断桥出发，沿白堤走到苏堤。\",\"citedNoteIds\":[1]}");

		mockMvc.perform(post("/api/planning/messages")
				.header("Authorization", "Bearer " + TOKEN)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"message\":\"西湖清晨从哪段开始走\",\"conditions\":{},"
						+ "\"scope\":{\"mode\":\"selected\",\"ids\":[1]}}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.kind").value("answer"))
			.andExpect(jsonPath("$.sources.length()").value(1))
			.andExpect(jsonPath("$.sources[0].noteId").value(1));
		assertEquals(1, MODEL_CALLS.get());
	}

	@Test
	void allSelectedNotesUnavailableReturns409WithoutCallingModel() throws Exception {
		MODEL_RESPONSES.clear();
		mockMvc.perform(post("/api/planning/messages")
				.header("Authorization", "Bearer " + TOKEN)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"message\":\"两天\",\"conditions\":{},"
						+ "\"scope\":{\"mode\":\"selected\",\"ids\":[1]}}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("SCOPE_UNAVAILABLE"))
			.andExpect(jsonPath("$.message").value("所选资料范围中的笔记均不可用，请重新选择或切换普通规划。"));
		assertEquals(0, MODEL_CALLS.get());
	}

	private void mockValidToken() {
		Jwt jwt = Jwt.withTokenValue(TOKEN)
			.header("alg", "ES256")
			.subject(AUTH_UID.toString())
			.claim("email", "planning-http@example.com")
			.claim("aud", "authenticated")
			.issuedAt(Instant.now().minusSeconds(60))
			.expiresAt(Instant.now().plusSeconds(3600))
			.build();
		when(jwtDecoder.decode(anyString())).thenReturn(jwt);
	}

	private static HttpServer startModelServer() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/v1/chat/completions", PlanningHttpIntegrationTests::handleModelRequest);
			server.start();
			return server;
		}
		catch (IOException exception) {
			throw new IllegalStateException(exception);
		}
	}

	private static void handleModelRequest(HttpExchange exchange) throws IOException {
		MODEL_CALLS.incrementAndGet();
		exchange.getRequestBody().readAllBytes();
		String content;
		try {
			content = MODEL_RESPONSES.poll(1, TimeUnit.SECONDS);
		}
		catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			content = null;
		}
		if (content == null) {
			byte[] bytes = "no model response".getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(500, bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
			return;
		}
		String body = JSON.writeValueAsString(Map.of(
				"choices", List.of(Map.of("message", Map.of("content", content)))));
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
		exchange.sendResponseHeaders(200, bytes.length);
		exchange.getResponseBody().write(bytes);
		exchange.close();
	}

	private static String conditions(String destination, Integer days, String transport, String date) {
		Map<String, Object> map = new java.util.LinkedHashMap<>();
		map.put("destination", destination);
		map.put("days", days);
		map.put("transport", transport);
		map.put("date", date);
		map.put("budget", null);
		map.put("interests", null);
		return JSON.writeValueAsString(map);
	}

	private static String inner(String reply, String conditions) {
		return "{\"reply\":" + JSON.writeValueAsString(reply) + ",\"conditions\":" + conditions + "}";
	}
}

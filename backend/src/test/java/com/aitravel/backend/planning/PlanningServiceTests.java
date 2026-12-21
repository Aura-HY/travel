package com.aitravel.backend.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

class PlanningServiceTests {

	private static final JsonMapper JSON = new JsonMapper();

	@Test
	void missingProviderAndInvalidInputsFailSafely() {
		PlanningService service = new PlanningService("", "", "");
		ResponseStatusException missing = assertThrows(ResponseStatusException.class,
				() -> service.respond("杭州", Map.of(), Map.of("mode", "normal")));
		assertEquals(503, missing.getStatusCode().value());
		assertThrows(ResponseStatusException.class,
				() -> service.respond("杭州", Map.of(), Map.of("mode", "selected", "ids", List.of(1))));
		assertThrows(IllegalArgumentException.class,
				() -> service.respond("杭州", Map.of(), Map.of("mode", "selected")));
		assertThrows(IllegalArgumentException.class,
				() -> service.respond("杭州", Map.of(), Map.of("mode", "selected", "ids", List.of(1, 1))));
		assertThrows(IllegalArgumentException.class,
				() -> service.respond("杭州", Map.of(), Map.of("mode", "category", "id", 1, "name", "")));
		assertThrows(IllegalArgumentException.class,
				() -> service.respond("杭州", Map.of("days", 8), Map.of("mode", "normal")));
		assertThrows(IllegalArgumentException.class,
				() -> service.respond("杭州", Map.of("days", 2.5), Map.of("mode", "normal")));
		assertThrows(IllegalArgumentException.class,
				() -> service.respond("杭州", Map.of(), Map.of("mode", "normal", "extra", 1)));
		assertThrows(IllegalArgumentException.class,
				() -> service.respond(" ", Map.of(), Map.of("mode", "normal")));
	}

	@Test
	void callsOpenAiCompatibleRelayAndPreservesConditions() throws Exception {
		HttpServer server = server();
		AtomicReference<String> auth = new AtomicReference<>();
		AtomicReference<String> payload = new AtomicReference<>();
		try {
			server.createContext("/v1/chat/completions", exchange -> {
				auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
				payload.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
				respond(exchange, 200, inner("已更新", conditions(null, 2, "高铁", null)));
			});
			server.start();
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/v1", "glm-5.3-flash", "test-key");

			PlanningService.Response response = service.respond(
					"两天，坐高铁", Map.of("destination", "杭州"), Map.of("mode", "normal"));

			assertEquals("杭州", response.conditions().get("destination"));
			assertEquals(2, response.conditions().get("days"));
			assertEquals("高铁", response.conditions().get("transport"));
			assertNull(response.conditions().get("budget"));
			assertEquals("旅行条件已记录，行程生成正在准备中，请稍后重试。", response.reply());
			assertEquals("Bearer test-key", auth.get());
			assertTrue(payload.get().contains("\"temperature\":0.2"));
			assertTrue(payload.get().contains("\"response_format\":{\"type\":\"json_object\"}"));
		} finally {
			server.stop(0);
		}
	}

	@Test
	void asksMissingRequiredConditionsInOrder() throws Exception {
		HttpServer server = server();
		try {
			server.createContext("/ask", exchange -> {
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200, inner("想去哪里？", conditions("杭州", null, null, null)));
			});
			server.start();
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/ask", "test", "test");

			PlanningService.Response response = service.respond(
					"想去杭州", Map.of(), Map.of("mode", "normal"));

			assertEquals("打算旅行几天？首版支持 1–7 天。", response.reply());
			assertEquals("杭州", response.conditions().get("destination"));
			assertTrue(response.conditions().containsKey("budget"));
			assertNull(response.conditions().get("days"));
		} finally {
			server.stop(0);
		}
	}

	@Test
	void updatesChangedFieldAndTreatsOutOfRangeDaysAsMissing() throws Exception {
		HttpServer server = server();
		try {
			server.createContext("/overwrite", exchange -> {
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200, inner("好的", conditions("上海", null, null, null)));
			});
			server.createContext("/out-of-range", exchange -> {
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200, inner("好的", conditions(null, 14, null, null)));
			});
			server.start();
			String base = "http://127.0.0.1:" + server.getAddress().getPort();

			PlanningService overwrite = new PlanningService(base + "/overwrite", "test", "test");
			PlanningService.Response changed = overwrite.respond(
					"改去上海", Map.of("destination", "杭州", "days", 2),
					Map.of("mode", "normal"));
			assertEquals("上海", changed.conditions().get("destination"));
			assertEquals(2, changed.conditions().get("days"));
			assertEquals("你希望使用什么交通方式？也可以选择步行和公共交通。", changed.reply());

			PlanningService outOfRange = new PlanningService(base + "/out-of-range", "test", "test");
			PlanningService.Response tooLong = outOfRange.respond(
					"两周", Map.of("destination", "杭州", "days", 2), Map.of("mode", "normal"));
			assertNull(tooLong.conditions().get("days"));
			assertEquals("打算旅行几天？首版支持 1–7 天。", tooLong.reply());
		} finally {
			server.stop(0);
		}
	}

	@Test
	void keepsModelReplyForWeatherAndConflicts() throws Exception {
		HttpServer server = server();
		try {
			server.createContext("/weather", exchange -> {
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200, inner("实时天气查询暂不可用，请稍后重试。", conditions("杭州", 3, null, null)));
			});
			server.createContext("/conflict", exchange -> {
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200, "{\"reply\":\"出发日期和 7 天行程对不上，想怎么调整？\","
						+ "\"needsConfirmation\":true,\"conditions\":" + conditions(null, null, null, null) + "}");
			});
			server.start();
			String base = "http://127.0.0.1:" + server.getAddress().getPort();

			PlanningService weather = new PlanningService(base + "/weather", "test", "test");
			PlanningService.Response weatherResponse = weather.respond(
					"杭州未来3天天气适合旅游吗", Map.of("destination", "杭州", "days", 2),
					Map.of("mode", "normal"));
			assertEquals("实时天气查询暂不可用，请稍后重试。", weatherResponse.reply());
			assertEquals("杭州", weatherResponse.conditions().get("destination"));
			assertEquals(2, weatherResponse.conditions().get("days"));

			PlanningService conflict = new PlanningService(base + "/conflict", "test", "test");
			PlanningService.Response conflictResponse = conflict.respond("三天", Map.of(
					"destination", "杭州", "days", 3, "transport", "高铁", "date", "2026-10-01"),
					Map.of("mode", "normal"));
			assertEquals("出发日期和 7 天行程对不上，想怎么调整？", conflictResponse.reply());
			assertEquals("2026-10-01", conflictResponse.conditions().get("date"));
			assertEquals(3, conflictResponse.conditions().get("days"));
		} finally {
			server.stop(0);
		}
	}

	@Test
	void rejectsIncompleteInvalidAndFailedModelResponses() throws Exception {
		HttpServer server = server();
		try {
			server.createContext("/bad-days", exchange -> {
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200, "{\"reply\":\"ok\",\"conditions\":{\"destination\":\"杭州\","
						+ "\"days\":\"三天\",\"transport\":null,\"date\":null,\"budget\":null,\"interests\":null}}");
			});
			server.createContext("/no-conditions", exchange -> {
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200, "{\"reply\":\"ok\"}");
			});
			server.createContext("/bad-destination", exchange -> {
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200,
						"{\"reply\":\"ok\",\"conditions\":{\"destination\":123,\"days\":null,\"transport\":null,"
								+ "\"date\":null,\"budget\":null,\"interests\":null}}");
			});
			server.createContext("/upstream-error", exchange -> {
				exchange.getRequestBody().readAllBytes();
				respondRaw(exchange, 502, "upstream failed");
			});
			server.start();
			String base = "http://127.0.0.1:" + server.getAddress().getPort();

			for (String path : List.of("/bad-days", "/no-conditions", "/bad-destination", "/upstream-error")) {
				PlanningService service = new PlanningService(base + path, "test", "test");
				ResponseStatusException error = assertThrows(ResponseStatusException.class,
						() -> service.respond("想去杭州", Map.of(), Map.of("mode", "normal")));
				assertEquals(503, error.getStatusCode().value());
			}
		} finally {
			server.stop(0);
		}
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

	private static void respond(HttpExchange exchange, int status, String content) throws IOException {
		String body = JSON.writeValueAsString(Map.of(
				"choices", List.of(Map.of("message", Map.of("content", content)))));
		respondRaw(exchange, status, body);
	}

	private static void respondRaw(HttpExchange exchange, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
		exchange.sendResponseHeaders(status, bytes.length);
		exchange.getResponseBody().write(bytes);
		exchange.close();
	}

	private static HttpServer server() throws IOException {
		return HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
	}
}

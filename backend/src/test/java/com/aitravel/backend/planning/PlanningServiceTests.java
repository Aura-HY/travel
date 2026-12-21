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
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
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
				respond(exchange, 200, inner("已更新", conditions(null, 2, null, null)));
			});
			server.start();
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/v1", "glm-5.3-flash", "test-key");

			PlanningService.Response response = service.respond(
					"两天", Map.of("destination", "杭州"), Map.of("mode", "normal"));

			assertEquals("杭州", response.conditions().get("destination"));
			assertEquals(2, response.conditions().get("days"));
			assertNull(response.conditions().get("transport"));
			assertNull(response.conditions().get("budget"));
			assertEquals("你希望使用什么交通方式？也可以选择步行和公共交通。", response.reply());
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
		AtomicInteger weatherCalls = new AtomicInteger();
		try {
			server.createContext("/weather", exchange -> {
				weatherCalls.incrementAndGet();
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
			assertEquals("实时天气查询暂不可用，建议出行前查看天气应用，并据此调整室内外安排。", weatherResponse.reply());
			assertEquals("杭州", weatherResponse.conditions().get("destination"));
			assertEquals(2, weatherResponse.conditions().get("days"));
			assertEquals(0, weatherCalls.get());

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

	@Test
	void normalScopeGeneratesItineraryWithSupplementNotice() throws Exception {
		HttpServer server = server();
		try {
			server.createContext("/plan", statefulPlanHandler(
					inner("已记录", conditions("杭州", 2, "步行和公共交通", null)),
					plan("杭州两天慢游", """
							[{"day":1,"items":[{"title":"西湖漫步","detail":"沿湖慢走","noteId":null}]},
							 {"day":2,"items":[{"title":"龙井茶山","detail":"轻徒步","noteId":null}]}]
							""", "出发前核验开放时间与票价。")));
			server.start();
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/plan", "test", "test");

			PlanningService.Response response = service.respond(
					"杭州两天，步行和公共交通", Map.of(), Map.of("mode", "normal"));

			assertEquals("itinerary", response.kind());
			assertEquals("杭州两天慢游", response.reply());
			assertEquals(2, response.plan().dayPlans().size());
			assertTrue(response.sources().isEmpty());
			assertTrue(response.notice().contains("普通规划"));
			assertEquals("出发前核验开放时间与票价。", response.tips().get(0));
		} finally {
			server.stop(0);
		}
	}

	@Test
	void favoritePlanUsesOnlyCandidatesAndDropsOutOfScopeCitations() throws Exception {
		HttpServer server = server();
		List<String> payloads = new java.util.ArrayList<>();
		try {
			server.createContext("/favorite-plan", exchange -> {
				int call = payloads.size() + 1;
				payloads.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
				if (call == 1) {
					respond(exchange, 200, inner("已记录", conditions("杭州", 2, "步行和公共交通", null)));
				} else {
					respond(exchange, 200, plan("杭州两天慢游", """
							[{"day":1,"items":[{"title":"西湖清晨","detail":"从断桥走到苏堤","noteId":1},
							  {"title":"河坊街","detail":"逛老街","noteId":99}]},
							 {"day":2,"items":[{"title":"龙井茶山","detail":"轻徒步","noteId":2}]}]
							""", "出发前核验开放时间与票价。"));
				}
			});
			server.start();
			PlanningSourceResolver resolver = availableResolver(
					List.of(westsLakeNote(), longjingNote()));
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/favorite-plan",
					"test", "test", resolver);

			PlanningService.Response response = service.respond(AUTH_UID,
					"杭州两天，步行和公共交通", Map.of(),
					Map.of("mode", "selected", "ids", List.of(1, 2)));

			assertEquals("itinerary", response.kind());
			assertEquals(2, response.plan().dayPlans().size());
			assertEquals(List.of(1L, 2L), response.sources().stream().map(PlanningService.Source::noteId).toList());
			assertNull(response.plan().dayPlans().get(0).items().get(1).noteId());
			assertTrue(response.notice().contains("不在当前资料范围"));
			assertEquals(2, payloads.size());
			String userContent = JSON.readTree(payloads.get(1)).path("messages").path(1).path("content").asText();
			JsonNode candidates = JSON.readTree(userContent).path("candidates");
			assertEquals(2, candidates.size());
			assertEquals(1, candidates.get(0).path("noteId").asInt());
			assertEquals(2, candidates.get(1).path("noteId").asInt());
		} finally {
			server.stop(0);
		}
	}

	@Test
	void favoriteQuestionReturnsOnlyActuallyCitedSources() throws Exception {
		HttpServer server = server();
		AtomicInteger calls = new AtomicInteger();
		try {
			server.createContext("/favorite-answer", exchange -> {
				calls.incrementAndGet();
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200,
						"{\"reply\":\"从断桥出发，沿白堤走到苏堤。\",\"citedNoteIds\":[1,2,99]}");
			});
			server.start();
			PlanningSourceResolver resolver = availableResolver(
					List.of(westsLakeNote(), longjingNote()));
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/favorite-answer",
					"test", "test", resolver);

			PlanningService.Response response = service.respond(AUTH_UID,
					"西湖清晨从哪段开始走", Map.of(),
					Map.of("mode", "selected", "ids", List.of(1, 2)));

			assertEquals("answer", response.kind());
			assertEquals("从断桥出发，沿白堤走到苏堤。", response.reply());
			assertEquals(List.of(1L), response.sources().stream().map(PlanningService.Source::noteId).toList());
			assertTrue(response.notice().contains("不在当前资料范围"));
			assertEquals(1, calls.get());
		} finally {
			server.stop(0);
		}
	}

	@Test
	void favoriteExplicitPlanQuestionGeneratesItineraryWithCandidateFallback() throws Exception {
		HttpServer server = server();
		AtomicInteger calls = new AtomicInteger();
		List<String> responses = List.of(
				inner("已记录", conditions("杭州", 2, "步行和公共交通", null)),
				plan("杭州两天慢游", """
						[{"day":1,"items":[{"title":"西湖清晨","detail":"从断桥出发","noteId":1}]},
						 {"day":2,"items":[{"title":"自由安排","detail":"慢慢逛","noteId":null}]}]
						""", "出发前核验开放时间与票价。"),
				inner("已记录", conditions(null, 2, "步行", null)),
				plan("杭州两天调整", """
						[{"day":1,"items":[{"title":"西湖清晨","detail":"从断桥出发","noteId":1}]},
						 {"day":2,"items":[{"title":"自由安排","detail":"慢慢逛","noteId":null}]}]
						""", "出发前核验开放时间与票价。"));
		try {
			server.createContext("/explicit-plan", exchange -> {
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200, responses.get(calls.getAndIncrement()));
			});
			server.start();
			PlanningSourceResolver resolver = availableResolver(List.of(westsLakeNote()));
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/explicit-plan",
					"test", "test", resolver);

			PlanningService.Response first = service.respond(AUTH_UID,
					"杭州两天怎么玩，步行和公共交通", Map.of(),
					Map.of("mode", "selected", "ids", List.of(1)));
			assertEquals("itinerary", first.kind());
			assertEquals(2, first.plan().dayPlans().size());
			assertEquals(List.of(1L), first.sources().stream().map(PlanningService.Source::noteId).toList());

			PlanningService.Response second = service.respond(AUTH_UID,
					"两天怎么安排，步行", Map.of("destination", "杭州", "days", 2),
					Map.of("mode", "selected", "ids", List.of(1)));
			assertEquals("itinerary", second.kind());
			assertEquals(2, second.plan().dayPlans().size());
			assertEquals(4, calls.get());
		} finally {
			server.stop(0);
		}
	}

	@Test
	void favoriteHowToPlayQuestionAnswersFromNotesWithoutPlanningContext() throws Exception {
		HttpServer server = server();
		AtomicInteger calls = new AtomicInteger();
		try {
			server.createContext("/how-to-play", exchange -> {
				calls.incrementAndGet();
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200, "{\"reply\":\"沿白堤慢慢走到苏堤。\",\"citedNoteIds\":[1]}");
			});
			server.start();
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/how-to-play",
					"test", "test", availableResolver(List.of(westsLakeNote())));

			PlanningService.Response response = service.respond(AUTH_UID,
					"西湖怎么玩？", Map.of(),
					Map.of("mode", "selected", "ids", List.of(1)));

			assertEquals("answer", response.kind());
			assertEquals("沿白堤慢慢走到苏堤。", response.reply());
			assertEquals(1, response.sources().size());
			assertTrue(response.plan() == null);
			assertEquals(1, calls.get());
		} finally {
			server.stop(0);
		}
	}

	@Test
	void favoriteExplicitPlanUsesCityMentionedInQuestion() throws Exception {
		HttpServer server = server();
		try {
			server.createContext("/plan-city", statefulPlanHandler(
					inner("已记录", conditions(null, 2, "步行和公共交通", null)),
					plan("苏州两天慢游", """
							[{"day":1,"items":[{"title":"平江路清晨","detail":"沿河慢走","noteId":4}]},
							 {"day":2,"items":[{"title":"自由安排","detail":"慢慢逛","noteId":null}]}]
							""", "出发前核验开放时间与票价。")));
			server.start();
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/plan-city",
					"test", "test", availableResolver(List.of(suzhouNote())));

			PlanningService.Response response = service.respond(AUTH_UID,
					"苏州两天怎么安排，步行和公共交通", Map.of("destination", "杭州", "days", 2),
					Map.of("mode", "selected", "ids", List.of(4)));

			assertEquals("itinerary", response.kind());
			assertEquals("苏州", response.conditions().get("destination"));
			assertEquals(List.of(4L), response.sources().stream().map(PlanningService.Source::noteId).toList());
		} finally {
			server.stop(0);
		}
	}

	@Test
	void favoriteQuestionWithoutMatchingMaterialReturnsThreeOptions() throws Exception {
		HttpServer server = server();
		AtomicInteger calls = new AtomicInteger();
		try {
			server.createContext("/no-match", exchange -> {
				calls.incrementAndGet();
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200, inner("你想了解什么？", conditions(null, null, null, null)));
			});
			server.start();
			PlanningSourceResolver resolver = availableResolver(List.of(longjingNote()));
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/no-match",
					"test", "test", resolver);

			PlanningService.Response response = service.respond(AUTH_UID,
					"西湖清晨从哪段开始走", Map.of(),
					Map.of("mode", "selected", "ids", List.of(2)));

			assertEquals("no_match", response.kind());
			assertEquals("所选资料里没有找到相关内容", response.reply());
			assertEquals(List.of("change_scope", "adjust_question", "switch_normal"),
					response.options().stream().map(PlanningService.Option::id).toList());
			assertTrue(response.sources().isEmpty());
			assertEquals(0, calls.get());
		} finally {
			server.stop(0);
		}
	}

	@Test
	void favoriteQuestionRequiresKeywordScoreEvenWithKnownDestination() throws Exception {
		HttpServer server = server();
		AtomicInteger calls = new AtomicInteger();
		try {
			server.createContext("/no-relevant", exchange -> {
				calls.incrementAndGet();
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200,
						"{\"reply\":\"不应调用\",\"citedNoteIds\":[2]}");
			});
			server.start();
			PlanningSourceResolver resolver = availableResolver(List.of(longjingNote()));
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/no-relevant",
					"test", "test", resolver);

			PlanningService.Response response = service.respond(AUTH_UID,
					"西湖清晨从哪段开始走", Map.of("destination", "杭州"),
					Map.of("mode", "selected", "ids", List.of(2)));

			assertEquals("no_match", response.kind());
			assertEquals(0, calls.get());
		} finally {
			server.stop(0);
		}
	}

	@Test
	void favoriteQuestionUsesCityMentionedInQuestionAndCityScore() throws Exception {
		HttpServer server = server();
		try {
			server.createContext("/city-question", exchange -> {
				exchange.getRequestBody().readAllBytes();
				respond(exchange, 200,
						"{\"reply\":\"沿平江路慢慢走。\",\"citedNoteIds\":[4]}");
			});
			server.start();
			PlanningSourceResolver resolver = availableResolver(List.of(suzhouNote()));
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/city-question",
					"test", "test", resolver);

			PlanningService.Response response = service.respond(AUTH_UID,
					"苏州平江路怎么走？", Map.of("destination", "杭州"),
					Map.of("mode", "selected", "ids", List.of(4)));

			assertEquals("answer", response.kind());
			assertEquals("苏州", response.conditions().get("destination"));
			assertEquals(List.of(4L), response.sources().stream().map(PlanningService.Source::noteId).toList());
			assertTrue(response.sources().get(0).available());
		} finally {
			server.stop(0);
		}
	}

	@Test
	void favoritePlanMarksSourceUnavailableWhenWithdrawnDuringGeneration() throws Exception {
		HttpServer server = server();
		try {
			server.createContext("/withdraw-during-plan", statefulPlanHandler(
					inner("已记录", conditions("杭州", 2, "步行和公共交通", null)),
					plan("杭州两天慢游", """
							[{"day":1,"items":[{"title":"西湖清晨","detail":"从断桥出发","noteId":1}]},
							 {"day":2,"items":[{"title":"自由安排","detail":"慢慢逛","noteId":null}]}]
							""", "出发前核验开放时间与票价。")));
			server.start();
			PlanningSourceResolver resolver = new PlanningSourceResolver() {
				@Override
				public ResolvedScope resolve(java.util.UUID authUid, Map<String, Object> scope) {
					return ResolvedScope.available(List.of(westsLakeNote()), null);
				}

				@Override
				public java.util.Set<Long> publiclyAvailable(java.util.Collection<Long> noteIds) {
					return java.util.Set.of();
				}
			};
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/withdraw-during-plan",
					"test", "test", resolver);

			PlanningService.Response response = service.respond(AUTH_UID,
					"杭州两天，步行和公共交通", Map.of(),
					Map.of("mode", "selected", "ids", List.of(1)));

			assertEquals("itinerary", response.kind());
			assertEquals(1, response.sources().size());
			assertTrue(!response.sources().get(0).available());
			assertTrue(response.notice().contains("生成过程中已不可用"));
		} finally {
			server.stop(0);
		}
	}

	@Test
	void favoritePlanKeepsPublicSourceReadableWhenUnfavoritedDuringGeneration() throws Exception {
		HttpServer server = server();
		AtomicInteger resolverCalls = new AtomicInteger();
		try {
			server.createContext("/unfavorite-during-plan", statefulPlanHandler(
					inner("已记录", conditions("杭州", 2, "步行和公共交通", null)),
					plan("杭州两天慢游", """
							[{"day":1,"items":[{"title":"西湖清晨","detail":"从断桥出发","noteId":1}]},
							 {"day":2,"items":[{"title":"自由安排","detail":"慢慢逛","noteId":null}]}]
							""", "出发前核验开放时间与票价。")));
			server.start();
			PlanningSourceResolver resolver = new PlanningSourceResolver() {
				@Override
				public ResolvedScope resolve(java.util.UUID authUid, Map<String, Object> scope) {
					return resolverCalls.incrementAndGet() == 1
							? ResolvedScope.available(List.of(westsLakeNote()), null)
							: ResolvedScope.unavailable("该资料范围暂无可用笔记，请重新选择。");
				}

				@Override
				public java.util.Set<Long> publiclyAvailable(java.util.Collection<Long> noteIds) {
					return new java.util.HashSet<>(noteIds);
				}
			};
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/unfavorite-during-plan",
					"test", "test", resolver);

			PlanningService.Response response = service.respond(AUTH_UID,
					"杭州两天，步行和公共交通", Map.of(),
					Map.of("mode", "selected", "ids", List.of(1)));

			assertEquals("itinerary", response.kind());
			assertTrue(response.sources().get(0).available());
			assertTrue(response.notice().contains("资料范围在生成过程中发生变化"));
		} finally {
			server.stop(0);
		}
	}

	@Test
	void rejectsOverflowingDayNumbersInGeneratedPlan() throws Exception {
		HttpServer server = server();
		try {
			server.createContext("/huge-day", statefulPlanHandler(
					inner("已记录", conditions("杭州", 2, "步行和公共交通", null)),
					plan("溢出", """
							[{"day":4294967297,"items":[{"title":"西湖","detail":"走","noteId":null}]},
							 {"day":2,"items":[{"title":"龙井","detail":"走","noteId":null}]}]
							""", "出发前核验开放时间与票价。")));
			server.start();
			PlanningService service = new PlanningService(
					"http://127.0.0.1:" + server.getAddress().getPort() + "/huge-day",
					"test", "test");

			ResponseStatusException error = assertThrows(ResponseStatusException.class,
					() -> service.respond("杭州两天，步行和公共交通", Map.of(), Map.of("mode", "normal")));
			assertEquals(503, error.getStatusCode().value());
		} finally {
			server.stop(0);
		}
	}

	@Test
	void unavailableScopeReturnsConflictWithoutCallingModel() {
		PlanningSourceResolver resolver = (authUid, scope) -> PlanningSourceResolver.ResolvedScope
				.unavailable("该资料范围已不可用，请重新选择。");
		PlanningService service = new PlanningService("http://127.0.0.1:1", "test", "test", resolver);
		ResponseStatusException error = assertThrows(ResponseStatusException.class,
				() -> service.respond(AUTH_UID, "想去看西湖", Map.of(),
						Map.of("mode", "category", "id", 7, "name", "杭州")));
		assertEquals(409, error.getStatusCode().value());
		assertEquals("该资料范围已不可用，请重新选择。", error.getReason());
	}

	private static final UUID AUTH_UID = UUID.fromString("44444444-4444-4444-8444-444444444444");

	private static PlanningSourceResolver availableResolver(
			List<PlanningSourceResolver.NoteMaterial> notes) {
		return new PlanningSourceResolver() {
			@Override
			public ResolvedScope resolve(java.util.UUID authUid, Map<String, Object> scope) {
				return ResolvedScope.available(notes, null);
			}

			@Override
			public java.util.Set<Long> publiclyAvailable(java.util.Collection<Long> noteIds) {
				return new java.util.HashSet<>(noteIds);
			}
		};
	}

	private static PlanningSourceResolver.NoteMaterial westsLakeNote() {
		return new PlanningSourceResolver.NoteMaterial(1L, "西湖清晨，从断桥走到苏堤", "杭州",
				"清晨六点半的西湖几乎没有人，沿白堤慢慢走，湖面有薄雾。适合不带目的地地走一段。",
				List.of("西湖", "散步", "晨间"));
	}

	private static PlanningSourceResolver.NoteMaterial longjingNote() {
		return new PlanningSourceResolver.NoteMaterial(2L, "龙井村的茶山轻徒步", "杭州",
				"从龙井村沿茶山小路往上走，坡度不陡，适合半天。中午吃一碗片儿川，再喝一杯当季龙井。",
				List.of("龙井", "茶山", "徒步"));
	}

	private static PlanningSourceResolver.NoteMaterial suzhouNote() {
		return new PlanningSourceResolver.NoteMaterial(4L, "平江路清晨散步", "苏州市",
				"早上九点前很安静，河边的评弹声和扫地声比游客更早。沿小桥和旧宅慢慢走。",
				List.of("平江路", "晨间", "散步"));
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

	private static String plan(String reply, String dayPlans, String... tips) {
		return "{\"reply\":" + JSON.writeValueAsString(reply) + ",\"dayPlans\":" + dayPlans
				+ ",\"tips\":" + JSON.writeValueAsString(List.of(tips)) + "}";
	}

	private static com.sun.net.httpserver.HttpHandler statefulPlanHandler(String first, String second) {
		AtomicInteger calls = new AtomicInteger();
		return exchange -> {
			exchange.getRequestBody().readAllBytes();
			respond(exchange, 200, calls.incrementAndGet() == 1 ? first : second);
		};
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

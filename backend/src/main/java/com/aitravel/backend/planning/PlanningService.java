package com.aitravel.backend.planning;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class PlanningService {

	static final String DEFAULT_URL = "https://new-api.zxzt123.com/v1/chat/completions";
	static final String DEFAULT_MODEL = "glm-5.3-flash";
	private static final String UNAVAILABLE = "规划服务暂不可用，请稍后重试";
	private static final List<String> CONDITION_FIELDS = List.of(
			"destination", "days", "transport", "date", "budget", "interests");
	private static final Set<String> SCOPE_MODES = Set.of("normal", "category", "selected");
	private static final Pattern WEATHER_INTENT = Pattern.compile("天气|气温|温度|下雨|下雪|晴天|阴天|风力|刮风");
	private static final Pattern PLANNING_INTENT = Pattern.compile(
			"规划|行程|安排|攻略|想去|去玩|预算|交通|步行|自驾|高铁|飞机|出发");
	private static final Pattern CONFIRMATION_INTENT = Pattern.compile("冲突|矛盾|不一致|无法同时|请确认|需要确认");

	private final String url;
	private final String model;
	private final String key;
	private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	private final JsonMapper json = JsonMapper.builder().build();

	public PlanningService(String url, String model, String key) {
		this.url = normalizeUrl(url);
		this.model = model == null ? "" : model.trim();
		this.key = key == null ? "" : key.trim();
	}

	@Autowired
	public PlanningService(@Value("${PLANNING_LLM_URL:" + DEFAULT_URL + "}") String url,
			@Value("${PLANNING_LLM_MODEL:" + DEFAULT_MODEL + "}") String model,
			@Value("${PLANNING_LLM_API_KEY:}") String key,
			@Value("${GPTnewapiKEY:}") String teamKey) {
		this.url = url == null || url.isBlank() ? DEFAULT_URL : normalizeUrl(url);
		this.model = model == null || model.isBlank() ? DEFAULT_MODEL : model.trim();
		this.key = key == null || key.isBlank()
				? (teamKey == null ? "" : teamKey.trim()) : key.trim();
	}

	public Response respond(String message, Map<String, Object> conditions, Map<String, Object> scope) {
		String text = message == null ? "" : message.trim();
		if (text.isEmpty()) {
			throw new IllegalArgumentException("请先输入旅行需求");
		}
		if (text.length() > 2000) {
			throw new IllegalArgumentException("旅行需求最多 2000 字");
		}
		Map<String, Object> existing = normalizeConditions(conditions);
		validateScope(scope);
		if (!"normal".equals(scope.get("mode"))) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "收藏资料规划正在准备中，请切换普通规划");
		}
		if (url.isBlank() || model.isBlank() || key.isBlank()) {
			throw unavailable();
		}
		try {
			String payload = json.writeValueAsString(Map.of(
					"model", model,
					"temperature", 0.2,
					"response_format", Map.of("type", "json_object"),
					"messages", List.of(
							Map.of("role", "system", "content", systemPrompt()),
							Map.of("role", "user", "content", json.writeValueAsString(
									Map.of("message", text, "conditions", existing))))));
			HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20))
					.header("Authorization", "Bearer " + key).header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(payload)).build();
			HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() < 200 || response.statusCode() >= 300) {
				throw new IllegalStateException();
			}
			JsonNode content = json.readTree(response.body())
					.path("choices").path(0).path("message").path("content");
			if (!content.isTextual()) {
				throw new IllegalStateException();
			}
			JsonNode result = json.readTree(stripCodeFence(content.asText()));
			if (result == null || !result.isObject()) {
				throw new IllegalStateException();
			}
			JsonNode replyNode = result.path("reply");
			if (!replyNode.isTextual()) {
				throw new IllegalStateException();
			}
			String modelReply = replyNode.asText().trim();
			if (modelReply.isEmpty() || modelReply.length() > 1000) {
				throw new IllegalStateException();
			}
			JsonNode conditionsNode = result.path("conditions");
			Map<String, Object> extracted = readConditions(conditionsNode);
			boolean outOfRangeDays = isDaysOutOfRange(conditionsNode.path("days"));
			JsonNode confirmNode = result.path("needsConfirmation");
			if (!confirmNode.isMissingNode() && !confirmNode.isNull() && !confirmNode.isBoolean()) {
				throw new IllegalStateException();
			}
			boolean needsConfirmation = confirmNode.isBoolean() && confirmNode.asBoolean();
			boolean weatherOnly = WEATHER_INTENT.matcher(text).find() && !PLANNING_INTENT.matcher(text).find();
			if (weatherOnly) {
				return new Response(modelReply, existing);
			}
			Map<String, Object> merged = new LinkedHashMap<>();
			for (String field : CONDITION_FIELDS) {
				Object value = extracted.get(field);
				if ("days".equals(field) && outOfRangeDays) {
					merged.put(field, null);
					continue;
				}
				merged.put(field, value != null ? value : existing.get(field));
			}
			String reply;
			if (needsConfirmation || CONFIRMATION_INTENT.matcher(modelReply).find()) {
				reply = modelReply;
			} else if (merged.get("destination") == null) {
				reply = "你想去哪个目的地？";
			} else if (merged.get("days") == null) {
				reply = "打算旅行几天？首版支持 1–7 天。";
			} else if (merged.get("transport") == null) {
				reply = "你希望使用什么交通方式？也可以选择步行和公共交通。";
			} else {
				reply = "旅行条件已记录，行程生成正在准备中，请稍后重试。";
			}
			return new Response(reply, merged);
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw unavailable();
		} catch (Exception exception) {
			throw unavailable();
		}
	}

	private static String systemPrompt() {
		return "你是旅行需求提取助手。只返回一个 JSON 对象，不要输出 Markdown 或额外文字。"
				+ "格式：{\"reply\":\"给用户的简短中文回复\",\"needsConfirmation\":false,\"conditions\":{"
				+ "\"destination\":string|null,\"days\":1到7的整数|null,\"transport\":string|null,"
				+ "\"date\":string|null,\"budget\":string|null,\"interests\":string|null}}。"
				+ "conditions 必须包含全部六个字段，未知为 null，不要编造用户未明确提供的信息。"
				+ "结合输入中的已有 conditions，用户本轮只补充一个字段时保留其他已确认条件；用户明确修改时更新。"
				+ "单城市、1 到 7 天，交通方式可以是步行和公共交通；只在明确提及时提取日期、预算和兴趣。"
				+ "不要生成行程，不要编造实时天气；只问天气时 reply 说明实时天气暂不可用，缺城市则请用户补充完整城市名。"
				+ "节假日等模糊日期先说明你的理解并请用户确认；日期、天数或交通方式有冲突时指出具体冲突并请求确认；"
				+ "需要用户确认或澄清时 needsConfirmation 为 true，否则为 false。"
				+ "缺目的地、天数、交通方式时在 reply 中按该顺序只询问一项。";
	}

	private static boolean isSmallIntegral(Object value) {
		return value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long;
	}

	private static Map<String, Object> normalizeConditions(Map<String, Object> input) {
		if (input == null || input.size() > CONDITION_FIELDS.size()) {
			throw new IllegalArgumentException("旅行条件格式不正确");
		}
		Map<String, Object> normalized = new LinkedHashMap<>();
		for (String field : CONDITION_FIELDS) {
			normalized.put(field, null);
		}
		for (Map.Entry<String, Object> entry : input.entrySet()) {
			String field = entry.getKey();
			Object value = entry.getValue();
			if (!CONDITION_FIELDS.contains(field)) {
				throw new IllegalArgumentException("旅行条件格式不正确");
			}
			if (value == null) {
				continue;
			}
			if ("days".equals(field)) {
				if (!isSmallIntegral(value)) {
					throw new IllegalArgumentException("旅行天数需为 1–7 天");
				}
				long days = ((Number) value).longValue();
				if (days < 1 || days > 7) {
					throw new IllegalArgumentException("旅行天数需为 1–7 天");
				}
				normalized.put(field, (int) days);
			} else if (value instanceof String string) {
				if (string.length() > 300) {
					throw new IllegalArgumentException("旅行条件格式不正确");
				}
				String trimmed = string.trim();
				normalized.put(field, trimmed.isEmpty() ? null : trimmed);
			} else if (value instanceof Number number) {
				String string = number.toString();
				if (string.length() > 300) {
					throw new IllegalArgumentException("旅行条件格式不正确");
				}
				normalized.put(field, string);
			} else {
				throw new IllegalArgumentException("旅行条件格式不正确");
			}
		}
		return normalized;
	}

	private static void validateScope(Map<String, Object> scope) {
		if (scope == null || scope.size() > 3 || !(scope.get("mode") instanceof String mode)
				|| !SCOPE_MODES.contains(mode)) {
			throw new IllegalArgumentException("资料范围格式不正确");
		}
		if ("normal".equals(mode)) {
			if (scope.size() != 1) {
				throw new IllegalArgumentException("资料范围格式不正确");
			}
			return;
		}
		if ("category".equals(mode)) {
			if (scope.size() != 3 || !(scope.get("name") instanceof String name)
					|| name.isBlank() || name.codePointCount(0, name.length()) > 20 || !scope.containsKey("id")) {
				throw new IllegalArgumentException("资料范围格式不正确");
			}
			Object id = scope.get("id");
			if (id != null && (!isSmallIntegral(id) || ((Number) id).longValue() < 1)) {
				throw new IllegalArgumentException("资料范围格式不正确");
			}
			return;
		}
		if (scope.size() != 2 || !(scope.get("ids") instanceof List<?> ids)
				|| ids.isEmpty() || ids.size() > 10) {
			throw new IllegalArgumentException("手选资料范围为 1–10 篇");
		}
		Set<Long> seen = new java.util.HashSet<>();
		for (Object id : ids) {
			if (!isSmallIntegral(id) || ((Number) id).longValue() < 1 || !seen.add(((Number) id).longValue())) {
				throw new IllegalArgumentException("资料范围格式不正确");
			}
		}
	}

	private static Map<String, Object> readConditions(JsonNode data) {
		if (data == null || !data.isObject()) {
			throw new IllegalStateException();
		}
		Map<String, Object> extracted = new LinkedHashMap<>();
		for (String field : CONDITION_FIELDS) {
			JsonNode value = data.path(field);
			if (value.isMissingNode() || value.isNull()) {
				extracted.put(field, null);
				continue;
			}
			if ("days".equals(field)) {
				if (!value.isIntegralNumber()) {
					throw new IllegalStateException();
				}
				if (isDaysOutOfRange(value)) {
					extracted.put(field, null);
				} else {
					extracted.put(field, value.asInt());
				}
			} else {
				if (!value.isTextual() || value.asText().length() > 300) {
					throw new IllegalStateException();
				}
				String text = value.asText().trim();
				extracted.put(field, text.isEmpty() ? null : text);
			}
		}
		return extracted;
	}

	private static boolean isDaysOutOfRange(JsonNode value) {
		if (value == null || value.isMissingNode() || value.isNull() || !value.isIntegralNumber()) {
			return false;
		}
		try {
			java.math.BigInteger days = new java.math.BigInteger(value.asText());
			return days.compareTo(java.math.BigInteger.ONE) < 0
					|| days.compareTo(java.math.BigInteger.valueOf(7)) > 0;
		} catch (NumberFormatException exception) {
			return true;
		}
	}

	private static String stripCodeFence(String content) {
		String trimmed = content.trim();
		if (trimmed.startsWith("```")) {
			int firstLineEnd = trimmed.indexOf('\n');
			if (firstLineEnd >= 0) {
				trimmed = trimmed.substring(firstLineEnd + 1);
			} else {
				int space = trimmed.indexOf(' ', 3);
				trimmed = space > 0 ? trimmed.substring(space + 1) : trimmed.substring(3);
			}
			if (trimmed.endsWith("```")) {
				trimmed = trimmed.substring(0, trimmed.length() - 3);
			}
		}
		return trimmed.trim();
	}

	private static String normalizeUrl(String url) {
		if (url == null || url.isBlank()) {
			return "";
		}
		String value = url.trim();
		while (value.endsWith("/")) {
			value = value.substring(0, value.length() - 1);
		}
		return value.endsWith("/v1") ? value + "/chat/completions" : value;
	}

	private static ResponseStatusException unavailable() {
		return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE);
	}

	public record Response(String reply, Map<String, Object> conditions) { }
}

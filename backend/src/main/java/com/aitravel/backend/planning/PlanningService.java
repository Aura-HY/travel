package com.aitravel.backend.planning;

import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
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
	private static final String NO_MATCH_REPLY = "所选资料里没有找到相关内容";
	private static final String DEFAULT_TIP = "出发前请核验开放时间、票价与交通信息。";
	private static final List<String> CONDITION_FIELDS = List.of(
			"destination", "days", "transport", "date", "budget", "interests");
	private static final Set<String> SCOPE_MODES = Set.of("normal", "category", "selected");
	private static final Pattern WEATHER_INTENT = Pattern.compile("天气|气温|温度|下雨|下雪|晴天|阴天|风力|刮风");
	private static final Pattern PLANNING_INTENT = Pattern.compile(
			"规划|行程|安排|攻略|想去|去玩|预算|交通|步行|自驾|高铁|飞机|出发");
	private static final Pattern CONFIRMATION_INTENT = Pattern.compile("冲突|矛盾|不一致|无法同时|请确认|需要确认");
	private static final Pattern PLANNING_ACTION = Pattern.compile(
			"规划|行程|安排|计划|生成|攻略|想去|去.{0,8}玩|第[一二两三四五六七\\d]+天|调整|改一下");
	private static final Pattern PLANNING_STRONG = Pattern.compile(
			"规划|行程|计划|生成|攻略|想去|去.{0,8}玩|第[一二两三四五六七\\d]+天|调整|改一下");
	private static final Pattern PLANNING_DURATION = Pattern.compile("(?:[一二两三四五六七\\d]+)\\s*天|几天");
	private static final Pattern QUESTION_INTENT = Pattern.compile("[?？]|哪|怎么|如何|什么|是否|吗|多少|为什么|有没有|推荐");

	private final String url;
	private final String model;
	private final String key;
	private final PlanningSourceResolver sourceResolver;
	private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	private final JsonMapper json = JsonMapper.builder().build();

	public PlanningService(String url, String model, String key) {
		this(url, model, key, (authUid, scope) -> PlanningSourceResolver.ResolvedScope.normal());
	}

	public PlanningService(String url, String model, String key, PlanningSourceResolver sourceResolver) {
		this.url = normalizeUrl(url);
		this.model = model == null ? "" : model.trim();
		this.key = key == null ? "" : key.trim();
		this.sourceResolver = sourceResolver;
	}

	@Autowired
	public PlanningService(@Value("${PLANNING_LLM_URL:" + DEFAULT_URL + "}") String url,
			@Value("${PLANNING_LLM_MODEL:" + DEFAULT_MODEL + "}") String model,
			@Value("${PLANNING_LLM_API_KEY:}") String key,
			@Value("${GPTnewapiKEY:}") String teamKey,
			PlanningSourceResolver sourceResolver) {
		this(url == null || url.isBlank() ? DEFAULT_URL : url,
				model == null || model.isBlank() ? DEFAULT_MODEL : model,
				key == null || key.isBlank() ? (teamKey == null ? "" : teamKey) : key,
				sourceResolver);
	}

	public Response respond(String message, Map<String, Object> conditions, Map<String, Object> scope) {
		return respond(null, message, conditions, scope);
	}

	public Response respond(UUID authUid, String message, Map<String, Object> conditions, Map<String, Object> scope) {
		return respond(authUid, message, conditions, scope, null);
	}

	public Response respond(UUID authUid, String message, Map<String, Object> conditions,
			Map<String, Object> scope, String preference) {
		String text = message == null ? "" : message.trim();
		if (text.isEmpty()) {
			throw new IllegalArgumentException("请先输入旅行需求");
		}
		if (text.length() > 2000) {
			throw new IllegalArgumentException("旅行需求最多 2000 字");
		}
		Map<String, Object> existing = normalizeConditions(conditions);
		validateScope(scope);
		PlanningSourceResolver.ResolvedScope resolved;
		try {
			resolved = sourceResolver.resolve(authUid, scope);
		}
		catch (Exception exception) {
			throw unavailable();
		}
		if (resolved == null) {
			throw unavailable();
		}
		if (resolved.unavailable()) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, resolved.message());
		}
		if (url.isBlank() || model.isBlank() || key.isBlank()) {
			throw unavailable();
		}
		boolean favoriteScope = !"normal".equals(scope.get("mode"));
		String preferenceText = preference == null ? "" : preference.trim();
		boolean weatherOnly = WEATHER_INTENT.matcher(text).find() && !PLANNING_INTENT.matcher(text).find();
		if (weatherOnly) {
			return messageResponse("实时天气查询暂不可用，建议出行前查看天气应用，并据此调整室内外安排。",
					existing, resolved.notice());
		}
		boolean explicitPlan = explicitPlanningIntent(text);
		if (favoriteScope && QUESTION_INTENT.matcher(text).find() && !explicitPlan) {
			try {
				Map<String, Object> questionConditions = new LinkedHashMap<>(existing);
				String mentionedCity = mentionedCity(resolved.notes(), text);
				if (mentionedCity != null) {
					questionConditions.put("destination", mentionedCity);
				}
				List<PlanningSourceResolver.NoteMaterial> candidates = matchNotes(
						resolved.notes(), questionConditions, text, false);
				if (candidates.isEmpty()) {
					return noMatchResponse(questionConditions, resolved.notice());
				}
				JsonNode answer = callChat(answerPrompt(),
						planRequestPayload(text, questionConditions, candidates, preferenceText));
				return readAnswerResponse(answer, questionConditions, candidates, resolved.notice(), authUid, scope);
			}
			catch (InterruptedException exception) {
				Thread.currentThread().interrupt();
				throw unavailable();
			}
			catch (ResponseStatusException exception) {
				throw exception;
			}
			catch (Exception exception) {
				throw unavailable();
			}
		}
		try {
			JsonNode result = callChat(systemPrompt(),
					Map.of("message", text, "conditions", existing, "preference", preferenceText));
			String modelReply = requiredText(result.path("reply"), 1000);
			JsonNode conditionsNode = result.path("conditions");
			Map<String, Object> extracted = readConditions(conditionsNode);
			boolean outOfRangeDays = isDaysOutOfRange(conditionsNode.path("days"));
			JsonNode confirmNode = result.path("needsConfirmation");
			if (!confirmNode.isMissingNode() && !confirmNode.isNull() && !confirmNode.isBoolean()) {
				throw new IllegalStateException();
			}
			boolean needsConfirmation = confirmNode.isBoolean() && confirmNode.asBoolean();
			Map<String, Object> merged = mergeConditions(existing, extracted, outOfRangeDays);
			if (favoriteScope) {
				String mentioned = mentionedCity(resolved.notes(), text);
				if (mentioned != null) {
					merged.put("destination", mentioned);
				}
			}
			if (needsConfirmation || CONFIRMATION_INTENT.matcher(modelReply).find()) {
				return messageResponse(modelReply, merged, resolved.notice());
			}
			boolean complete = requiredConditionsComplete(merged);
			if (!favoriteScope) {
				if (!complete) {
					return messageResponse(nextQuestion(merged), merged, resolved.notice());
				}
				JsonNode generated = callChat(planPrompt(merged, false),
						planRequestPayload(text, merged, List.of(), preferenceText));
				return readPlanResponse(generated, merged, List.of(), false, null, authUid, scope);
			}
			if (!complete && explicitPlan) {
				return messageResponse(nextQuestion(merged), merged, resolved.notice());
			}
			boolean questionMode = QUESTION_INTENT.matcher(text).find();
			boolean planMode = complete && (!questionMode || explicitPlan);
			List<PlanningSourceResolver.NoteMaterial> candidates = matchNotes(
					resolved.notes(), merged, text, planMode);
			if (candidates.isEmpty()) {
				return noMatchResponse(merged, resolved.notice());
			}
			if (planMode) {
				JsonNode generated = callChat(planPrompt(merged, true),
						planRequestPayload(text, merged, candidates, preferenceText));
				return readPlanResponse(generated, merged, candidates, true, resolved.notice(), authUid, scope);
			}
			JsonNode answer = callChat(answerPrompt(),
					planRequestPayload(text, merged, candidates, preferenceText));
			return readAnswerResponse(answer, merged, candidates, resolved.notice(), authUid, scope);
		}
		catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw unavailable();
		}
		catch (ResponseStatusException exception) {
			throw exception;
		}
		catch (Exception exception) {
			throw unavailable();
		}
	}

	private JsonNode callChat(String systemPrompt, Map<String, Object> userPayload) throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("model", model);
		body.put("temperature", 0.2);
		body.put("response_format", Map.of("type", "json_object"));
		body.put("messages", List.of(
				Map.of("role", "system", "content", systemPrompt),
				Map.of("role", "user", "content", json.writeValueAsString(userPayload))));
		HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(40))
				.header("Authorization", "Bearer " + key).header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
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
		return result;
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
				+ "缺目的地、天数、交通方式时在 reply 中按该顺序只询问一项。"
				+ "输入中的 preference 是用户长期偏好，仅作参考；本轮明确条件优先于长期偏好。";
	}

	private static String answerPrompt() {
		return "你是基于收藏资料回答旅行问题的助手。只能使用本轮候选资料中的事实，不得编造资料或引用。"
				+ "只返回 JSON 对象：{\"reply\":\"简短中文回答（不超过300字）\",\"citedNoteIds\":[1,2]}。"
				+ "规则：citedNoteIds 是整数数组，只能包含本轮候选资料中的 noteId，且仅在实际支持 reply 时引用；"
				+ "若候选资料不足以回答，明确说明资料不足并可给简短通用补充建议，但不要编造引用；"
				+ "不得输出候选资料以外的 noteId；只回答问题，不要生成逐日行程。"
				+ "输入中的 preference 是长期偏好，仅作参考；本轮明确条件优先。";
	}

	private static String planPrompt(Map<String, Object> conditions, boolean favoriteScope) {
		int days = ((Number) conditions.get("days")).intValue();
		return "你是旅行规划助手，首版只支持单城市 1–7 天。根据用户 conditions 生成逐日行程。"
				+ "只返回 JSON 对象：{\"reply\":\"行程概述\",\"dayPlans\":[{\"day\":1,\"items\":["
				+ "{\"title\":\"地点或活动\",\"detail\":\"简要安排\",\"noteId\":1或null}]}],"
				+ "\"tips\":[\"出发前核验开放时间、票价与交通信息\"]}。"
				+ "规则：必须覆盖第 1 天到第 " + days + " 天，每天 1–5 项，day 不重复；"
				+ "items 的 title 1–80 字、detail 不超过 500 字；tips 2–3 条，必须包含出发前核验开放时间/票价/交通的提示；"
				+ (favoriteScope
						? "来自候选资料的安排必须把 noteId 填为对应候选 noteId；通用行程补充把 noteId 设为 null；"
								+ "严禁使用候选资料以外的 noteId；候选资料不足时明确说明并只给通用补充建议；"
						: "这是普通规划，所有 items 的 noteId 必须为 null，内容为通用补充建议；")
				+ "不得编造候选资料、引用、实时票价或营业时间。"
				+ "输入中的 preference 是长期偏好，仅作参考；本轮明确条件优先。";
	}

	private static Map<String, Object> planRequestPayload(String message, Map<String, Object> conditions,
			List<PlanningSourceResolver.NoteMaterial> candidates, String preference) {
		List<Map<String, Object>> materials = new ArrayList<>();
		for (PlanningSourceResolver.NoteMaterial note : candidates) {
			Map<String, Object> material = new LinkedHashMap<>();
			material.put("noteId", note.id());
			material.put("title", note.title());
			material.put("city", note.city());
			material.put("tags", note.tags());
			material.put("content", truncate(note.content(), 600));
			materials.add(material);
		}
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("message", message);
		payload.put("conditions", conditions);
		payload.put("preference", preference == null ? "" : preference);
		payload.put("candidates", materials);
		return payload;
	}

	private Response readAnswerResponse(JsonNode result, Map<String, Object> conditions,
			List<PlanningSourceResolver.NoteMaterial> candidates, String scopeNotice,
			UUID authUid, Map<String, Object> scope) {
		String reply = requiredText(result.path("reply"), 1000);
		Map<Long, PlanningSourceResolver.NoteMaterial> allowed = byId(candidates);
		IdSelection selection = readIds(result.path("citedNoteIds"), allowed.keySet());
		SourceRevalidation revalidation = revalidateSources(authUid, scope, toSources(selection.ids(), allowed));
		List<Source> sources = revalidation.sources();
		String notice = scopeNotice;
		if (selection.dropped()) {
			notice = appendNotice(notice, "模型引用了不在当前资料范围的笔记，已忽略。");
		}
		if (revalidation.withdrawn()) {
			notice = appendNotice(notice, "部分引用的笔记在生成过程中已不可用，请重试。");
		}
		if (revalidation.scopeChanged()) {
			notice = appendNotice(notice, "资料范围在生成过程中发生变化，下一轮将按最新范围匹配。");
		}
		if (sources.isEmpty()) {
			notice = appendNotice(notice, "所选资料未直接支持本轮回答，以下内容为通用补充建议。");
		}
		return new Response(reply, conditions, "answer", sources, null, List.of(), notice, List.of());
	}

	private Response readPlanResponse(JsonNode result, Map<String, Object> conditions,
			List<PlanningSourceResolver.NoteMaterial> candidates, boolean favoriteScope, String scopeNotice,
			UUID authUid, Map<String, Object> scope) {
		String reply = requiredText(result.path("reply"), 1000);
		int days = ((Number) conditions.get("days")).intValue();
		JsonNode daysNode = result.path("dayPlans");
		if (!daysNode.isArray()) {
			throw new IllegalStateException();
		}
		Map<Long, PlanningSourceResolver.NoteMaterial> allowed = byId(candidates);
		Map<Integer, DayPlan> plansByDay = new TreeMap<>();
		boolean dropped = false;
		for (JsonNode dayNode : daysNode) {
			JsonNode dayValue = dayNode.path("day");
			Integer day = readStrictInt(dayValue);
			if (day == null) {
				throw new IllegalStateException();
			}
			if (day < 1 || day > days || plansByDay.containsKey(day)) {
				throw new IllegalStateException();
			}
			JsonNode itemsNode = dayNode.path("items");
			if (!itemsNode.isArray() || itemsNode.size() == 0) {
				throw new IllegalStateException();
			}
			if (itemsNode.size() > 5) {
				throw new IllegalStateException();
			}
			List<PlanItem> items = new ArrayList<>();
			for (JsonNode itemNode : itemsNode) {
				String title = requiredText(itemNode.path("title"), 80);
				JsonNode detailNode = itemNode.path("detail");
				String detail = "";
				if (!detailNode.isMissingNode() && !detailNode.isNull()) {
					if (!detailNode.isTextual() || detailNode.asText().trim().length() > 500) {
						throw new IllegalStateException();
					}
					detail = detailNode.asText().trim();
				}
				Long noteId = null;
				JsonNode noteIdNode = itemNode.path("noteId");
				if (!noteIdNode.isMissingNode() && !noteIdNode.isNull()) {
					Long candidateId = readStrictLong(noteIdNode);
					if (candidateId == null) {
						throw new IllegalStateException();
					}
					if (allowed.containsKey(candidateId)) {
						noteId = candidateId;
					}
					else {
						dropped = true;
					}
				}
				items.add(new PlanItem(title, detail, noteId));
			}
			plansByDay.put(day, new DayPlan(day, List.copyOf(items)));
		}
		if (plansByDay.size() != days) {
			throw new IllegalStateException();
		}
		List<DayPlan> dayPlans = new ArrayList<>();
		Set<Long> citedIds = new LinkedHashSet<>();
		for (int day = 1; day <= days; day++) {
			DayPlan dayPlan = plansByDay.get(day);
			if (dayPlan == null) {
				throw new IllegalStateException();
			}
			dayPlans.add(dayPlan);
			for (PlanItem item : dayPlan.items()) {
				if (item.noteId() != null) {
					citedIds.add(item.noteId());
				}
			}
		}
		SourceRevalidation revalidation = revalidateSources(authUid, scope, toSources(citedIds, allowed));
		List<Source> sources = revalidation.sources();
		List<String> tips = readTips(result.path("tips"));
		String notice = scopeNotice;
		if (!favoriteScope) {
			notice = appendNotice(notice, "当前为普通规划，以下内容为通用补充建议。");
		}
		if (dropped) {
			notice = appendNotice(notice, "模型引用了不在当前资料范围的笔记，已忽略并标为补充建议。");
		}
		if (revalidation.withdrawn()) {
			notice = appendNotice(notice, "部分引用的笔记在生成过程中已不可用，请重试。");
		}
		if (revalidation.scopeChanged()) {
			notice = appendNotice(notice, "资料范围在生成过程中发生变化，下一轮将按最新范围匹配。");
		}
		if (favoriteScope && sources.isEmpty()) {
			notice = appendNotice(notice, "本轮未直接引用所选资料，以下为通用补充建议。");
		}
		Plan plan = new Plan(asString(conditions.get("destination")), days,
				asString(conditions.get("transport")), List.copyOf(dayPlans));
		return new Response(reply, conditions, "itinerary", sources, plan, tips, notice, List.of());
	}

	private Response noMatchResponse(Map<String, Object> conditions, String scopeNotice) {
		return new Response(NO_MATCH_REPLY, conditions, "no_match", List.of(), null, List.of(), scopeNotice,
				List.of(new Option("change_scope", "更改资料范围"),
						new Option("adjust_question", "调整问法"),
						new Option("switch_normal", "切换普通规划")));
	}

	private Response messageResponse(String reply, Map<String, Object> conditions, String scopeNotice) {
		return new Response(reply, conditions, "message", List.of(), null, List.of(), scopeNotice, List.of());
	}

	private static Map<String, Object> mergeConditions(Map<String, Object> existing,
			Map<String, Object> extracted, boolean outOfRangeDays) {
		Map<String, Object> merged = new LinkedHashMap<>();
		for (String field : CONDITION_FIELDS) {
			if ("days".equals(field) && outOfRangeDays) {
				merged.put(field, null);
				continue;
			}
			Object value = extracted.get(field);
			merged.put(field, value != null ? value : existing.get(field));
		}
		return merged;
	}

	private static boolean requiredConditionsComplete(Map<String, Object> conditions) {
		return conditions.get("destination") != null
				&& conditions.get("days") != null
				&& conditions.get("transport") != null;
	}

	private static String nextQuestion(Map<String, Object> conditions) {
		if (conditions.get("destination") == null) {
			return "你想去哪个目的地？";
		}
		if (conditions.get("days") == null) {
			return "打算旅行几天？首版支持 1–7 天。";
		}
		if (conditions.get("transport") == null) {
			return "你希望使用什么交通方式？也可以选择步行和公共交通。";
		}
		return "请补充旅行需求。";
	}

	private static List<PlanningSourceResolver.NoteMaterial> matchNotes(
			List<PlanningSourceResolver.NoteMaterial> notes, Map<String, Object> conditions,
			String message, boolean allowCityFallback) {
		String destination = normalizePlace(asString(conditions.get("destination")));
		List<PlanningSourceResolver.NoteMaterial> cityNotes = new ArrayList<>();
		for (PlanningSourceResolver.NoteMaterial note : notes) {
			if (destination == null || cityMatches(note.city(), destination)) {
				cityNotes.add(note);
			}
		}
		if (cityNotes.isEmpty()) {
			return List.of();
		}
		String query = message + " " + nullToEmpty(asString(conditions.get("transport"))) + " "
				+ nullToEmpty(asString(conditions.get("interests"))) + " "
				+ nullToEmpty(asString(conditions.get("budget")));
		Set<String> queryBigrams = bigrams(normalizeForMatch(query));
		List<ScoredNote> scored = new ArrayList<>();
		int index = 0;
		for (PlanningSourceResolver.NoteMaterial note : cityNotes) {
			String title = normalizeForMatch(note.title());
			String tags = normalizeForMatch(String.join("", note.tags()));
			String body = normalizeForMatch(note.content());
			String city = normalizeForMatch(note.city());
			int score = 0;
			for (String gram : queryBigrams) {
				if (title.contains(gram)) {
					score += 4;
				}
				if (tags.contains(gram)) {
					score += 3;
				}
				if (body.contains(gram)) {
					score += 1;
				}
				if (city.contains(gram)) {
					score += 2;
				}
			}
			if (score > 0 || (allowCityFallback && destination != null)) {
				scored.add(new ScoredNote(note, score, index));
			}
			index++;
		}
		scored.sort(Comparator.comparingInt(ScoredNote::score).reversed()
				.thenComparingInt(ScoredNote::index));
		List<PlanningSourceResolver.NoteMaterial> result = new ArrayList<>();
		for (ScoredNote item : scored) {
			if (result.size() >= 3) {
				break;
			}
			result.add(item.note());
		}
		return result;
	}

	private static Set<String> bigrams(String value) {
		Set<String> grams = new LinkedHashSet<>();
		if (value.isEmpty()) {
			return grams;
		}
		if (value.length() == 1) {
			grams.add(value);
			return grams;
		}
		for (int index = 0; index + 1 < value.length(); index++) {
			grams.add(value.substring(index, index + 2));
		}
		return grams;
	}

	private static boolean explicitPlanningIntent(String text) {
		boolean question = QUESTION_INTENT.matcher(text).find();
		return PLANNING_STRONG.matcher(text).find()
				|| PLANNING_DURATION.matcher(text).find()
				|| (PLANNING_ACTION.matcher(text).find() && !question);
	}

	private static String normalizeForMatch(String value) {
		return value == null ? "" : value.toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{IsHan}A-Za-z0-9]", "");
	}

	private static String mentionedCity(List<PlanningSourceResolver.NoteMaterial> notes, String message) {
		String normalizedMessage = normalizeForMatch(message);
		String matched = null;
		for (PlanningSourceResolver.NoteMaterial note : notes) {
			String city = normalizeForMatch(normalizePlace(note.city()));
			if (!city.isEmpty() && normalizedMessage.contains(city)
					&& (matched == null || city.length() > matched.length())) {
				matched = normalizePlace(note.city());
			}
		}
		return matched;
	}

	private static String normalizePlace(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		if (trimmed.endsWith("市")) {
			trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
		}
		return trimmed.isEmpty() ? null : trimmed;
	}

	private static boolean cityMatches(String city, String destination) {
		String normalizedCity = normalizePlace(city);
		return normalizedCity != null
				&& (normalizedCity.contains(destination) || destination.contains(normalizedCity));
	}

	private static Map<Long, PlanningSourceResolver.NoteMaterial> byId(
			List<PlanningSourceResolver.NoteMaterial> notes) {
		Map<Long, PlanningSourceResolver.NoteMaterial> result = new LinkedHashMap<>();
		for (PlanningSourceResolver.NoteMaterial note : notes) {
			result.put(note.id(), note);
		}
		return result;
	}

	private SourceRevalidation revalidateSources(UUID authUid, Map<String, Object> scope, List<Source> sources) {
		if (sources.isEmpty() || authUid == null) {
			return new SourceRevalidation(sources, false, false);
		}
		List<Long> ids = sources.stream().map(Source::noteId).toList();
		Set<Long> published;
		try {
			published = sourceResolver.publiclyAvailable(ids);
		}
		catch (Exception exception) {
			List<Source> unchecked = new ArrayList<>();
			for (Source source : sources) {
				unchecked.add(new Source(source.noteId(), source.title(), source.city(), false));
			}
			return new SourceRevalidation(unchecked, true, false);
		}
		Set<Long> inScope = new HashSet<>();
		boolean scopeUnknown = false;
		try {
			PlanningSourceResolver.ResolvedScope current = sourceResolver.resolve(authUid, scope);
			if (current != null && !current.unavailable()) {
				for (PlanningSourceResolver.NoteMaterial note : current.notes()) {
					inScope.add(note.id());
				}
			}
			else if (current == null) {
				scopeUnknown = true;
			}
		}
		catch (Exception exception) {
			scopeUnknown = true;
		}
		boolean withdrawn = false;
		boolean scopeChanged = false;
		List<Source> checked = new ArrayList<>();
		for (Source source : sources) {
			boolean available = published.contains(source.noteId());
			checked.add(new Source(source.noteId(), source.title(), source.city(), available));
			if (!available) {
				withdrawn = true;
			}
			else if (scopeUnknown || !inScope.contains(source.noteId())) {
				scopeChanged = true;
			}
		}
		return new SourceRevalidation(checked, withdrawn, scopeChanged);
	}

	private static List<Source> toSources(Set<Long> ids,
			Map<Long, PlanningSourceResolver.NoteMaterial> allowed) {
		List<Source> result = new ArrayList<>();
		for (Long id : ids) {
			PlanningSourceResolver.NoteMaterial note = allowed.get(id);
			if (note != null) {
				result.add(new Source(note.id(), note.title(), note.city(), true));
			}
		}
		return result;
	}

	private static Integer readStrictInt(JsonNode node) {
		Long value = readStrictLong(node);
		if (value == null || value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
			return null;
		}
		return value.intValue();
	}

	private static Long readStrictLong(JsonNode node) {
		if (node == null || !node.isIntegralNumber()) {
			return null;
		}
		try {
			BigInteger value = new BigInteger(node.asText());
			if (value.bitLength() > 63) {
				return null;
			}
			return value.longValue();
		}
		catch (NumberFormatException exception) {
			return null;
		}
	}

	private static IdSelection readIds(JsonNode node, Set<Long> allowed) {
		if (node == null || node.isMissingNode() || node.isNull()) {
			return new IdSelection(Set.of(), false);
		}
		if (!node.isArray()) {
			throw new IllegalStateException();
		}
		Set<Long> ids = new LinkedHashSet<>();
		boolean dropped = false;
		for (JsonNode item : node) {
			Long id = readStrictLong(item);
			if (id == null) {
				throw new IllegalStateException();
			}
			if (allowed.contains(id)) {
				ids.add(id);
			}
			else {
				dropped = true;
			}
		}
		return new IdSelection(ids, dropped);
	}

	private static List<String> readTips(JsonNode node) {
		if (node == null || node.isMissingNode() || node.isNull()) {
			return List.of(DEFAULT_TIP);
		}
		if (!node.isArray() || node.size() > 5) {
			throw new IllegalStateException();
		}
		List<String> tips = new ArrayList<>();
		for (JsonNode item : node) {
			if (!item.isTextual()) {
				throw new IllegalStateException();
			}
			String tip = item.asText().trim();
			if (tip.isEmpty() || tip.length() > 200) {
				throw new IllegalStateException();
			}
			tips.add(tip);
		}
		return tips.isEmpty() ? List.of(DEFAULT_TIP) : List.copyOf(tips);
	}

	private static String requiredText(JsonNode node, int maxLength) {
		if (node == null || !node.isTextual()) {
			throw new IllegalStateException();
		}
		String text = node.asText().trim();
		if (text.isEmpty() || text.length() > maxLength) {
			throw new IllegalStateException();
		}
		return text;
	}

	private static String appendNotice(String first, String second) {
		if (first == null || first.isBlank()) {
			return second;
		}
		if (second == null || second.isBlank()) {
			return first;
		}
		return first + " " + second;
	}

	private static String truncate(String value, int maxLength) {
		if (value == null) {
			return "";
		}
		return value.length() <= maxLength ? value : value.substring(0, maxLength) + "…";
	}

	private static String asString(Object value) {
		return value == null ? null : value.toString();
	}

	private static String nullToEmpty(String value) {
		return value == null ? "" : value;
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
			}
			else if (value instanceof String string) {
				if (string.length() > 300) {
					throw new IllegalArgumentException("旅行条件格式不正确");
				}
				String trimmed = string.trim();
				normalized.put(field, trimmed.isEmpty() ? null : trimmed);
			}
			else if (value instanceof Number number) {
				String string = number.toString();
				if (string.length() > 300) {
					throw new IllegalArgumentException("旅行条件格式不正确");
				}
				normalized.put(field, string);
			}
			else {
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
		Set<Long> seen = new HashSet<>();
		for (Object id : ids) {
			if (!isSmallIntegral(id) || ((Number) id).longValue() < 1
					|| !seen.add(((Number) id).longValue())) {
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
				}
				else {
					extracted.put(field, value.asInt());
				}
			}
			else {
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
			BigInteger days = new BigInteger(value.asText());
			return days.compareTo(BigInteger.ONE) < 0 || days.compareTo(BigInteger.valueOf(7)) > 0;
		}
		catch (NumberFormatException exception) {
			return true;
		}
	}

	private static String stripCodeFence(String content) {
		String trimmed = content.trim();
		if (trimmed.startsWith("```")) {
			int firstLineEnd = trimmed.indexOf('\n');
			if (firstLineEnd >= 0) {
				trimmed = trimmed.substring(firstLineEnd + 1);
			}
			else {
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

	private record ScoredNote(PlanningSourceResolver.NoteMaterial note, int score, int index) {
	}

	private record IdSelection(Set<Long> ids, boolean dropped) {
	}

	private record SourceRevalidation(List<Source> sources, boolean withdrawn, boolean scopeChanged) {
	}

	public record Source(Long noteId, String title, String city, boolean available) {
	}

	public record Plan(String destination, int days, String transport, List<DayPlan> dayPlans) {
	}

	public record DayPlan(int day, List<PlanItem> items) {
	}

	public record PlanItem(String title, String detail, Long noteId) {
	}

	public record Option(String id, String label) {
	}

	public record Response(String reply, Map<String, Object> conditions, String kind, List<Source> sources,
			Plan plan, List<String> tips, String notice, List<Option> options,
			Long sessionId, String title, boolean usedPreference) {

		public Response(String reply, Map<String, Object> conditions) {
			this(reply, conditions, "message", List.of(), null, List.of(), null, List.of(), null, null, false);
		}

		public Response(String reply, Map<String, Object> conditions, String kind, List<Source> sources,
				Plan plan, List<String> tips, String notice, List<Option> options) {
			this(reply, conditions, kind, sources, plan, tips, notice, options, null, null, false);
		}

		public Response withHistory(Long sessionId, String title, boolean usedPreference) {
			return new Response(reply, conditions, kind, sources, plan, tips, notice, options,
					sessionId, title, usedPreference);
		}
	}
}

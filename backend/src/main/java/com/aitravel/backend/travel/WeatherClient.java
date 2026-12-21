package com.aitravel.backend.travel;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 天气客户端：默认和风天气（QWeather），未配置时回退 OpenWeather，再不可用则降级。
 * Key/Host 全部来自环境变量（沿用 Android 项目的 QWeather/OpenWeather 接入方式）。
 */
@Service
public class WeatherClient {

	private final String provider;
	private final String qweatherHost;
	private final String qweatherKey;
	private final String openweatherBase;
	private final String openweatherKey;
	private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	private final JsonMapper json = JsonMapper.builder().build();

	@Autowired
	public WeatherClient(@Value("${WEATHER_PROVIDER:qweather}") String provider,
			@Value("${QWEATHER_API_HOST:devapi.qweather.com}") String qweatherHost,
			@Value("${QWEATHER_API_KEY:}") String qweatherKey,
			@Value("${OPENWEATHER_BASE_URL:https://api.openweathermap.org/data/2.5}") String openweatherBase,
			@Value("${OPENWEATHER_API_KEY:}") String openweatherKey) {
		this.provider = provider == null ? "qweather" : provider;
		this.qweatherHost = qweatherHost == null ? "devapi.qweather.com" : qweatherHost;
		this.qweatherKey = qweatherKey == null ? "" : qweatherKey.trim();
		this.openweatherBase = openweatherBase == null ? "https://api.openweathermap.org/data/2.5" : openweatherBase;
		this.openweatherKey = openweatherKey == null ? "" : openweatherKey.trim();
	}

	public WeatherResponse forecast(String city, int days) {
		String normalizedCity = city == null ? "" : city.trim();
		if (normalizedCity.isEmpty()) {
			return new WeatherResponse("", false, null, List.of(), "请先提供城市");
		}
		int safeDays = Math.max(1, Math.min(7, days));
		if ("openweather".equalsIgnoreCase(provider)) {
			return openWeather(normalizedCity, safeDays);
		}
		return qweather(normalizedCity, safeDays);
	}

	private WeatherResponse qweather(String city, int days) {
		if (qweatherKey.isEmpty() || qweatherHost.isEmpty()) {
			return unavailable(city, "实时天气暂不可用，请出行前通过天气应用查询。");
		}
		try {
			String locationId = lookupLocationId(city);
			if (locationId == null) {
				return unavailable(city, "未找到该城市，实时天气暂不可用。");
			}
			WeatherResponse.CurrentWeather current = fetchCurrent(locationId, city);
			List<WeatherResponse.DailyWeather> forecast = fetchForecast(locationId, city);
			return new WeatherResponse(city, true, current, forecast, null);
		}
		catch (Exception exception) {
			return unavailable(city, "天气查询失败，可稍后重试。");
		}
	}

	private WeatherResponse openWeather(String city, int days) {
		if (openweatherKey.isEmpty()) {
			return unavailable(city, "实时天气暂不可用，请出行前通过天气应用查询。");
		}
		try {
			WeatherResponse.CurrentWeather current = fetchOpenWeatherCurrent(city);
			List<WeatherResponse.DailyWeather> forecast = fetchOpenWeatherForecast(city, days);
			return new WeatherResponse(city, true, current, forecast, null);
		}
		catch (Exception exception) {
			return unavailable(city, "天气查询失败，可稍后重试。");
		}
	}

	private String host() {
		return qweatherHost.startsWith("http") ? qweatherHost : "https://" + qweatherHost;
	}

	private String lookupLocationId(String city) throws Exception {
		String url = host() + "/geo/v2/city/lookup?location="
				+ URLEncoder.encode(city, StandardCharsets.UTF_8) + "&key=" + qweatherKey;
		JsonNode root = getJson(url);
		if (!"200".equals(root.path("code").asText())) {
			return null;
		}
		JsonNode locations = root.path("location");
		return locations.isArray() && !locations.isEmpty()
				? locations.get(0).path("id").asText() : null;
	}

	private WeatherResponse.CurrentWeather fetchCurrent(String locationId, String city) throws Exception {
		String url = host() + "/v7/weather/now?location=" + locationId + "&key=" + qweatherKey;
		JsonNode now = getJson(url).path("now");
		return new WeatherResponse.CurrentWeather(
				text(now, "text"), intOrNull(now, "temp"), intOrNull(now, "humidity"),
				intOrNull(now, "windSpeed"), text(now, "windDir"), text(now, "obsTime"));
	}

	private List<WeatherResponse.DailyWeather> fetchForecast(String locationId, String city) throws Exception {
		String url = host() + "/v7/weather/3d?location=" + locationId + "&key=" + qweatherKey;
		JsonNode daily = getJson(url).path("daily");
		List<WeatherResponse.DailyWeather> result = new ArrayList<>();
		if (daily.isArray()) {
			for (JsonNode day : daily) {
				result.add(new WeatherResponse.DailyWeather(text(day, "fxDate"),
						intOrNull(day, "tempMax"), intOrNull(day, "tempMin"), text(day, "textDay")));
			}
		}
		return result;
	}

	private WeatherResponse.CurrentWeather fetchOpenWeatherCurrent(String city) throws Exception {
		String url = openweatherBase + "/weather?q=" + URLEncoder.encode(city, StandardCharsets.UTF_8)
				+ "&appid=" + openweatherKey + "&units=metric";
		JsonNode root = getJson(url);
		JsonNode main = root.path("main");
		JsonNode wind = root.path("wind");
		String condition = root.path("weather").isArray() && !root.path("weather").isEmpty()
				? root.path("weather").get(0).path("main").asText() : "未知";
		return new WeatherResponse.CurrentWeather(condition, intOrNull(main, "temp"),
				intOrNull(main, "humidity"), windInt(wind, "speed"), null, null);
	}

	private List<WeatherResponse.DailyWeather> fetchOpenWeatherForecast(String city, int days) throws Exception {
		String url = openweatherBase + "/forecast?q=" + URLEncoder.encode(city, StandardCharsets.UTF_8)
				+ "&appid=" + openweatherKey + "&units=metric&cnt=" + (days * 8);
		JsonNode list = getJson(url).path("list");
		java.util.Map<String, int[]> group = new java.util.LinkedHashMap<>();
		java.util.Map<String, String> condition = new java.util.LinkedHashMap<>();
		if (list.isArray()) {
			for (JsonNode item : list) {
				String date = item.path("dt_txt").asText().split(" ")[0];
				int max = intOrNull(item.path("main"), "temp_max");
				int min = intOrNull(item.path("main"), "temp_min");
				int[] range = group.computeIfAbsent(date, key -> new int[] { Integer.MIN_VALUE, Integer.MAX_VALUE });
				range[0] = Math.max(range[0], max);
				range[1] = Math.min(range[1], min);
				String text = item.path("weather").isArray() && !item.path("weather").isEmpty()
						? item.path("weather").get(0).path("main").asText() : "未知";
				condition.putIfAbsent(date, text);
			}
		}
		List<WeatherResponse.DailyWeather> result = new ArrayList<>();
		for (java.util.Map.Entry<String, int[]> entry : group.entrySet()) {
			result.add(new WeatherResponse.DailyWeather(entry.getKey(),
					entry.getValue()[0], entry.getValue()[1], condition.get(entry.getKey())));
		}
		return result;
	}

	private JsonNode getJson(String url) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
				.GET().build();
		HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() < 200 || response.statusCode() >= 300) {
			throw new IllegalStateException("weather upstream " + response.statusCode());
		}
		JsonNode node = json.readTree(response.body());
		if (node == null || !node.isObject()) {
			throw new IllegalStateException("weather response not json");
		}
		return node;
	}

	private static WeatherResponse unavailable(String city, String notice) {
		return new WeatherResponse(city, false, null, List.of(), notice);
	}

	private static String text(JsonNode node, String field) {
		JsonNode value = node.path(field);
		return value.isMissingNode() || value.isNull() ? null : value.asText();
	}

	private static Integer intOrNull(JsonNode node, String field) {
		JsonNode value = node.path(field);
		if (value.isIntegralNumber()) {
			return value.asInt();
		}
		if (value.isTextual()) {
			try {
				return Integer.parseInt(value.asText());
			}
			catch (NumberFormatException exception) {
				return null;
			}
		}
		return null;
	}

	private static Integer windInt(JsonNode node, String field) {
		JsonNode value = node.path(field);
		if (value.isNumber()) {
			return value.asInt();
		}
		if (value.isTextual()) {
			try {
				return Integer.parseInt(value.asText());
			}
			catch (NumberFormatException exception) {
				return null;
			}
		}
		return null;
	}
}

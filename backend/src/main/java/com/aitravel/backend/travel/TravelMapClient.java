package com.aitravel.backend.travel;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 高德地图 Web API 客户端（沿用 Android 项目 AMap 的 Web API 接入）。
 * 提供地理编码与步行/驾车/公交路线耗时；Key 来自环境变量，缺失时降级返回不可用。
 */
@Service
public class TravelMapClient {

	private final String key;
	private final String baseUrl;
	private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	private final JsonMapper json = JsonMapper.builder().build();

	@Autowired
	public TravelMapClient(@Value("${AMAP_WEB_API_KEY:}") String key,
			@Value("${AMAP_BASE_URL:https://restapi.amap.com/v3}") String baseUrl) {
		this.key = key == null ? "" : key.trim();
		this.baseUrl = baseUrl == null || baseUrl.isBlank() ? "https://restapi.amap.com/v3" : baseUrl.trim();
	}

	public MapPoint geocode(String address, String city) {
		if (key.isEmpty() || address == null || address.isBlank()) {
			return null;
		}
		try {
			String url = baseUrl + "/geocode/geo?key=" + key + "&address="
					+ URLEncoder.encode(address.trim(), StandardCharsets.UTF_8)
					+ (city == null || city.isBlank() ? "" : "&city=" + URLEncoder.encode(city.trim(), StandardCharsets.UTF_8));
			JsonNode root = getJson(url);
			if (!"1".equals(root.path("status").asText())) {
				return null;
			}
			JsonNode geocodes = root.path("geocodes");
			if (!geocodes.isArray() || geocodes.isEmpty()) {
				return null;
			}
			String location = geocodes.get(0).path("location").asText();
			String[] parts = location.split(",");
			if (parts.length != 2) {
				return null;
			}
			return new MapPoint(Double.parseDouble(parts[1]), Double.parseDouble(parts[0]));
		}
		catch (Exception exception) {
			return null;
		}
	}

	public RouteInfo route(double originLat, double originLng, double destLat, double destLng,
			String mode, String city) {
		if (key.isEmpty()) {
			return null;
		}
		String path = switch (mode == null ? "" : mode) {
			case "driving" -> "/direction/driving";
			case "transit" -> "/direction/transit/integrated";
			default -> "/direction/walking";
		};
		try {
			String origin = originLng + "," + originLat;
			String destination = destLng + "," + destLat;
			String url = baseUrl + path + "?key=" + key + "&origin=" + origin + "&destination=" + destination;
			if ("/direction/transit/integrated".equals(path)) {
				url += "&city=" + URLEncoder.encode(city == null ? "北京" : city, StandardCharsets.UTF_8) + "&strategy=0";
			}
			JsonNode root = getJson(url);
			if (!"1".equals(root.path("status").asText())) {
				return null;
			}
			JsonNode route = root.path("route");
			JsonNode first = route.path("paths").isArray() && !route.path("paths").isEmpty()
					? route.path("paths").get(0)
					: route.path("transits").isArray() && !route.path("transits").isEmpty()
							? route.path("transits").get(0) : null;
			if (first == null || !first.has("duration")) {
				return null;
			}
			Integer durationSeconds = intField(first.path("duration"));
			if (durationSeconds == null) {
				return null;
			}
			int durationMinutes = durationSeconds / 60;
			Long distanceMeters = longField(first.path("distance"));
			return new RouteInfo(distanceMeters == null ? 0 : distanceMeters, durationMinutes);
		}
		catch (Exception exception) {
			return null;
		}
	}

	public boolean configured() {
		return !key.isEmpty();
	}

	private static Integer intField(JsonNode node) {
		if (node.isIntegralNumber()) {
			return node.asInt();
		}
		if (node.isNumber()) {
			return (int) Math.round(node.asDouble());
		}
		if (node.isTextual()) {
			try {
				return Integer.parseInt(node.asText());
			}
			catch (NumberFormatException exception) {
				return null;
			}
		}
		return null;
	}

	private static Long longField(JsonNode node) {
		if (node.isIntegralNumber()) {
			return node.asLong();
		}
		if (node.isNumber()) {
			return Math.round(node.asDouble());
		}
		if (node.isTextual()) {
			try {
				return Long.parseLong(node.asText());
			}
			catch (NumberFormatException exception) {
				return null;
			}
		}
		return null;
	}

	private JsonNode getJson(String url) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
				.GET().build();
		HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() < 200 || response.statusCode() >= 300) {
			throw new IllegalStateException("map upstream " + response.statusCode());
		}
		JsonNode node = json.readTree(response.body());
		if (node == null || !node.isObject()) {
			throw new IllegalStateException("map response not json");
		}
		return node;
	}

	public record MapPoint(double latitude, double longitude) {
	}

	public record RouteInfo(long distanceMeters, int durationMinutes) {
	}
}

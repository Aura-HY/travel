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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.nio.ByteBuffer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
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
			if ("/direction/driving".equals(path)) url += "&extensions=all";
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
			List<List<MapPoint>> geometry = routeGeometry(first, "transit".equals(mode));
			return new RouteInfo(distanceMeters == null ? 0 : distanceMeters, durationMinutes, geometry);
		}
		catch (Exception exception) {
			return null;
		}
	}

	public boolean configured() {
		return !key.isEmpty();
	}

	private List<List<MapPoint>> routeGeometry(JsonNode route, boolean transit) {
		List<List<MapPoint>> paths = new ArrayList<>();
		try {
			if (!transit) appendSteps(route.path("steps"), paths);
			else {
				JsonNode segments = route.path("segments");
				if (!segments.isArray()) return List.of();
				for (JsonNode segment : segments) {
					int before = paths.size();
					JsonNode walking = segment.path("walking"), walkingSteps = walking.path("steps");
					if (walkingSteps.isArray() && !walkingSteps.isEmpty()) appendSteps(walkingSteps, paths);
					else if (walking.isObject() && !walking.isEmpty() && !"0".equals(walking.path("distance").asText())) return List.of();
					JsonNode bus = segment.path("bus"), buslines = bus.path("buslines");
					if (buslines.isArray() && !buslines.isEmpty()) appendPolyline(buslines.get(0).path("polyline"), paths);
					else if (bus.isObject() && !bus.isEmpty()) return List.of();
					if (segment.path("railway").isObject() || segment.path("taxi").isObject()) return List.of();
					if (paths.size() == before) return List.of();
				}
			}
			return paths;
		} catch (IllegalArgumentException ignored) { return List.of(); }
	}

	private void appendSteps(JsonNode steps, List<List<MapPoint>> paths) {
		if (!steps.isArray() || steps.isEmpty()) throw new IllegalArgumentException();
		for (JsonNode step : steps) appendPolyline(step.path("polyline"), paths);
	}

	private void appendPolyline(JsonNode value, List<List<MapPoint>> paths) {
		if (!value.isTextual() || paths.size() >= 200) throw new IllegalArgumentException();
		String[] pairs = value.asText().split(";", -1);
		if (pairs.length < 2 || pairs.length > 2000 || paths.stream().mapToInt(List::size).sum() + pairs.length > 4000) throw new IllegalArgumentException();
		List<MapPoint> points = new ArrayList<>();
		for (String pair : pairs) {
			String[] parts = pair.split(",", -1);
			if (parts.length != 2) throw new IllegalArgumentException();
			double lng = Double.parseDouble(parts[0]), lat = Double.parseDouble(parts[1]);
			MapPoint point = new MapPoint(lat, lng);
			if (!validPoint(point)) throw new IllegalArgumentException();
			points.add(point);
		}
		paths.add(points);
	}

	public byte[] staticMap(List<MapPoint> markers, List<List<MapPoint>> geometry, int selected) {
		if (key.isEmpty() || markers == null || markers.isEmpty() || markers.size() > 8 || geometry == null || geometry.size() > 4) return null;
		if (selected < 0 || selected >= markers.size()) return null;
		if (markers.stream().anyMatch(point -> !validPoint(point)) || geometry.stream().anyMatch(path -> path == null || path.size() < 2 || path.size() > 100 || path.stream().anyMatch(point -> !validPoint(point)))) return null;
		try {
			StringBuilder markerValue = new StringBuilder();
			for (int i = 0; i < markers.size(); i++) {
				if (i > 0) markerValue.append('|');
				markerValue.append(i == selected ? "mid,0x1F2A30," : "mid,0xA9CA62,").append(i + 1).append(':').append(formatPoint(markers.get(i)));
			}
			StringBuilder pathValue = new StringBuilder();
			for (List<MapPoint> path : geometry) {
				if (!pathValue.isEmpty()) pathValue.append('|');
				pathValue.append("5,0x459AC8,1,,:");
				for (int i = 0; i < path.size(); i++) {
					if (i > 0) pathValue.append(';');
					pathValue.append(formatPoint(path.get(i)));
				}
			}
			String url = baseUrl + "/staticmap?key=" + URLEncoder.encode(key, StandardCharsets.UTF_8)
					+ "&size=600*360&markers=" + URLEncoder.encode(markerValue.toString(), StandardCharsets.UTF_8)
					+ (geometry.isEmpty() ? "" : "&paths=" + URLEncoder.encode(pathValue.toString(), StandardCharsets.UTF_8));
			if (url.length() > 8000) return null;
			HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).GET().build();
			CompletableFuture<HttpResponse<byte[]>> pending = client.sendAsync(request, info -> new LimitedImageBody());
			try {
				HttpResponse<byte[]> response = pending.get(12, TimeUnit.SECONDS);
				String type = response.headers().firstValue("content-type").orElse("").toLowerCase();
				if (response.statusCode() != 200 || !type.startsWith("image/png")) return null;
				byte[] image = response.body();
				return image.length >= 8 && image[0] == (byte) 0x89 && image[1] == 0x50
						&& image[2] == 0x4e && image[3] == 0x47 ? image : null;
			} finally { if (!pending.isDone()) pending.cancel(true); }
		} catch (Exception ignored) { return null; }
	}

	private static final class LimitedImageBody implements HttpResponse.BodySubscriber<byte[]> {
		private final CompletableFuture<byte[]> result = new CompletableFuture<>();
		private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		private Flow.Subscription subscription;
		@Override public CompletionStage<byte[]> getBody() { return result; }
		@Override public void onSubscribe(Flow.Subscription value) { subscription = value; value.request(1); }
		@Override public void onNext(List<ByteBuffer> buffers) {
			for (ByteBuffer buffer : buffers) {
				if (buffer.remaining() > 2 * 1024 * 1024 - bytes.size()) {
					subscription.cancel(); result.completeExceptionally(new IOException("地图图片过大")); return;
				}
				byte[] chunk = new byte[buffer.remaining()]; buffer.get(chunk); bytes.writeBytes(chunk);
			}
			subscription.request(1);
		}
		@Override public void onError(Throwable error) { result.completeExceptionally(error); }
		@Override public void onComplete() { result.complete(bytes.toByteArray()); }
	}

	private boolean validPoint(MapPoint point) {
		return point != null && Double.isFinite(point.latitude()) && Math.abs(point.latitude()) <= 90
				&& Double.isFinite(point.longitude()) && Math.abs(point.longitude()) <= 180;
	}

	private String formatPoint(MapPoint point) {
		return String.format(java.util.Locale.ROOT, "%.6f,%.6f", point.longitude(), point.latitude());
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

	public record RouteInfo(long distanceMeters, int durationMinutes, List<List<MapPoint>> geometry) {
	}
}

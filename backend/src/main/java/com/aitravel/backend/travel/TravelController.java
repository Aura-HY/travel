package com.aitravel.backend.travel;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

@RestController
@RequestMapping("/api/travel")
public class TravelController {

	private final TravelMapClient mapClient;
	private final MapRateLimiter mapRateLimiter;

	public TravelController(TravelMapClient mapClient, MapRateLimiter mapRateLimiter) {
		this.mapClient = mapClient;
		this.mapRateLimiter = mapRateLimiter;
	}

	@GetMapping("/geocode")
	public Map<String, Object> geocode(@RequestParam String address, @RequestParam(required = false) String city) {
		TravelMapClient.MapPoint point = mapClient.geocode(address, city);
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("available", point != null);
		body.put("latitude", point == null ? null : point.latitude());
		body.put("longitude", point == null ? null : point.longitude());
		body.put("notice", point == null ? "地图服务未配置或定位失败，可稍后重试。" : null);
		return body;
	}

	@GetMapping("/route")
	public Map<String, Object> route(@RequestParam double originLat, @RequestParam double originLng,
			@RequestParam double destLat, @RequestParam double destLng,
			@RequestParam(defaultValue = "walking") String mode,
			@RequestParam(required = false) String city) {
		TravelMapClient.RouteInfo info = mapClient.route(originLat, originLng, destLat, destLng, mode, city);
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("available", info != null);
		body.put("distanceMeters", info == null ? 0L : info.distanceMeters());
		body.put("durationMinutes", info == null ? -1 : info.durationMinutes());
		body.put("geometry", info == null ? List.of() : info.geometry());
		body.put("notice", info == null ? "路线查询暂不可用，可换交通方式或重试。" : null);
		return body;
	}

	@PostMapping("/map")
	public ResponseEntity<byte[]> map(@RequestBody MapRequest request, @AuthenticationPrincipal Jwt jwt) {
		try {
			if (!mapRateLimiter.allow(jwt.getSubject())) return ResponseEntity.status(429).build();
		} catch (org.springframework.dao.DataAccessException unavailable) { return ResponseEntity.status(503).build(); }
		byte[] image = mapClient.staticMap(request.markers(), request.geometry(), request.selected());
		if (image == null) return ResponseEntity.status(503).build();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG).body(image);
	}

	public record MapRequest(List<TravelMapClient.MapPoint> markers, List<List<TravelMapClient.MapPoint>> geometry, int selected) { }
}

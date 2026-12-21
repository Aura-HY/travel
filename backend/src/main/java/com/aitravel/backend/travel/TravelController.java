package com.aitravel.backend.travel;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/travel")
public class TravelController {

	private final TravelMapClient mapClient;

	public TravelController(TravelMapClient mapClient) {
		this.mapClient = mapClient;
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
		body.put("notice", info == null ? "路线查询暂不可用，可换交通方式或重试。" : null);
		return body;
	}
}

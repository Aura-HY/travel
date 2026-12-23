package com.aitravel.backend.travel;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class TripController {

	private final TripService tripService;

	public TripController(TripService tripService) {
		this.tripService = tripService;
	}

	@PostMapping("/trips")
	public TripDto save(@AuthenticationPrincipal Jwt jwt, @RequestBody TripSaveRequest request) {
		return tripService.save(uid(jwt), email(jwt), request);
	}

	@GetMapping("/trips")
	public List<TripSummaryDto> list(@AuthenticationPrincipal Jwt jwt) {
		return tripService.list(uid(jwt));
	}

	@GetMapping("/trips/{id}")
	public TripDto get(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
		return tripService.get(uid(jwt), id);
	}

	@GetMapping("/trips/{id}/lifecycle")
	public java.util.Map<String, String> lifecycle(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
		return java.util.Map.of("status", tripService.lifecycle(uid(jwt), id));
	}

	@PostMapping("/trips/{id}/lifecycle/{action}")
	public java.util.Map<String, String> lifecycleAction(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable String action) {
		return java.util.Map.of("status", tripService.lifecycle(uid(jwt), id, action));
	}

	@DeleteMapping("/trips/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
		tripService.delete(uid(jwt), id);
	}

	private static UUID uid(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}

	private static String email(Jwt jwt) {
		return jwt.getClaimAsString("email");
	}
}

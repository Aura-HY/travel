package com.aitravel.backend.retro;

import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class RetroController {

	private final RetroService retroService;

	public RetroController(RetroService retroService) {
		this.retroService = retroService;
	}

	@GetMapping("/trips/{tripId}/retro")
	public RetroView get(@AuthenticationPrincipal Jwt jwt, @PathVariable long tripId) {
		return retroService.get(uid(jwt), tripId);
	}

	@PostMapping("/trips/{tripId}/retro/generate")
	public RetroView generate(@AuthenticationPrincipal Jwt jwt, @PathVariable long tripId) {
		return retroService.generate(uid(jwt), email(jwt), tripId);
	}

	private static UUID uid(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}

	private static String email(Jwt jwt) {
		return jwt.getClaimAsString("email");
	}
}

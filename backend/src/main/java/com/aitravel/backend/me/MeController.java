package com.aitravel.backend.me;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
public class MeController {

	private final ProfileService profileService;

	public MeController(ProfileService profileService) {
		this.profileService = profileService;
	}

	@GetMapping
	public MeResponse me(@AuthenticationPrincipal Jwt jwt) {
		return profileService.getOrCreate(userId(jwt), jwt.getClaimAsString("email"));
	}

	@PatchMapping
	public MeResponse updateNickname(@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody UpdateNicknameRequest request) {
		return profileService.updateNickname(userId(jwt), jwt.getClaimAsString("email"), request.nickname());
	}

	private static UUID userId(Jwt jwt) {
		try {
			return UUID.fromString(jwt.getSubject());
		}
		catch (IllegalArgumentException | NullPointerException exception) {
			throw new IllegalStateException("令牌缺少有效的用户标识", exception);
		}
	}
}

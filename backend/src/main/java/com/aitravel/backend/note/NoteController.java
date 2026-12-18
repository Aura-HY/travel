package com.aitravel.backend.note;

import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.aitravel.backend.me.ProfileService;

/**
 * 发现页公开接口（访客可读，D-004：由后端统一访问数据库）。
 */
@RestController
@RequestMapping("/api/notes")
public class NoteController {

	private final NoteQueryService noteQueryService;
	private final ProfileService profileService;

	public NoteController(NoteQueryService noteQueryService, ProfileService profileService) {
		this.noteQueryService = noteQueryService;
		this.profileService = profileService;
	}

	@GetMapping
	public NotePage list(
			@RequestParam(required = false) String city,
			@RequestParam(required = false) String keyword,
			@RequestParam(defaultValue = "1") int page,
			@RequestParam(defaultValue = "12") int size) {
		return noteQueryService.findPublished(city, keyword, page, size);
	}

	@GetMapping("/{id}")
	public NoteDetail detail(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
		Long userId = null;
		if (jwt != null && jwt.getSubject() != null) {
			userId = profileService.findIdByAuthUid(UUID.fromString(jwt.getSubject())).orElse(null);
		}
		return noteQueryService.getPublishedDetail(id, userId);
	}

	@GetMapping("/locations")
	public List<NoteLocation> locations() {
		return noteQueryService.locations();
	}
}

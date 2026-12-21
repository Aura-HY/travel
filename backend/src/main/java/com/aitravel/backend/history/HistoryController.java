package com.aitravel.backend.history;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/history")
public class HistoryController {

	private final HistoryService historyService;

	public HistoryController(HistoryService historyService) {
		this.historyService = historyService;
	}

	@GetMapping("/sessions")
	public List<HistorySessionSummary> list(@AuthenticationPrincipal Jwt jwt) {
		return historyService.list(uid(jwt));
	}

	@GetMapping("/sessions/{id}")
	public HistorySession get(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
		return historyService.get(uid(jwt), id);
	}

	@DeleteMapping("/sessions/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
		historyService.delete(uid(jwt), id);
	}

	@GetMapping("/preferences")
	public Preference preference(@AuthenticationPrincipal Jwt jwt) {
		return historyService.getPreference(uid(jwt));
	}

	@PutMapping("/preferences")
	public Preference savePreference(@AuthenticationPrincipal Jwt jwt, @RequestBody PreferenceRequest request) {
		return historyService.savePreference(uid(jwt), email(jwt), request.content(), request.enabled());
	}

	private static UUID uid(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}

	private static String email(Jwt jwt) {
		return jwt.getClaimAsString("email");
	}

	public record PreferenceRequest(String content, boolean enabled) {
	}
}

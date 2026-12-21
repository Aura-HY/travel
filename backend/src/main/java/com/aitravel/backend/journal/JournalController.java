package com.aitravel.backend.journal;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class JournalController {

	private final JournalService journalService;

	public JournalController(JournalService journalService) {
		this.journalService = journalService;
	}

	@GetMapping("/trips/{tripId}/journal")
	public JournalPageDto list(@AuthenticationPrincipal Jwt jwt, @PathVariable long tripId,
			@RequestParam(required = false) String location,
			@RequestParam(required = false) String type,
			@RequestParam(defaultValue = "1") int page,
			@RequestParam(defaultValue = "20") int size) {
		return journalService.list(uid(jwt), tripId, location, type, page, size);
	}

	@PostMapping("/trips/{tripId}/journal")
	public JournalEntryDto create(@AuthenticationPrincipal Jwt jwt, @PathVariable long tripId,
			@RequestBody CreateJournalRequest request) {
		return journalService.create(uid(jwt), email(jwt), tripId, request);
	}

	@PatchMapping("/journal/{id}")
	public JournalEntryDto update(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
			@RequestBody UpdateJournalRequest request) {
		return journalService.update(uid(jwt), email(jwt), id, request);
	}

	@DeleteMapping("/journal/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
		journalService.delete(uid(jwt), id);
	}

	private static UUID uid(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}

	private static String email(Jwt jwt) {
		return jwt.getClaimAsString("email");
	}
}

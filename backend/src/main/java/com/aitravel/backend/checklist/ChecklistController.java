package com.aitravel.backend.checklist;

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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ChecklistController {

	private final ChecklistService checklistService;

	public ChecklistController(ChecklistService checklistService) {
		this.checklistService = checklistService;
	}

	@GetMapping("/trips/{tripId}/checklist")
	public ChecklistView get(@AuthenticationPrincipal Jwt jwt, @PathVariable long tripId) {
		return checklistService.get(uid(jwt), tripId);
	}

	@PostMapping("/trips/{tripId}/checklist")
	public ChecklistView add(@AuthenticationPrincipal Jwt jwt, @PathVariable long tripId,
			@RequestBody AddChecklistRequest request) {
		return checklistService.add(uid(jwt), tripId, request);
	}

	@PostMapping("/trips/{tripId}/checklist/generate")
	public ChecklistView generate(@AuthenticationPrincipal Jwt jwt, @PathVariable long tripId,
			@RequestBody(required = false) GenerateChecklistRequest request) {
		return checklistService.generate(uid(jwt), email(jwt), tripId,
				request == null ? new GenerateChecklistRequest(null, java.util.List.of(), false) : request);
	}

	@PatchMapping("/trips/{tripId}/checklist/check-all")
	public ChecklistView checkAll(@AuthenticationPrincipal Jwt jwt, @PathVariable long tripId,
			@RequestBody CheckAllRequest request) {
		return checklistService.checkAll(uid(jwt), tripId, request != null && Boolean.TRUE.equals(request.checked()));
	}

	@PatchMapping("/checklist/{itemId}")
	public ChecklistView update(@AuthenticationPrincipal Jwt jwt, @PathVariable long itemId,
			@RequestBody UpdateChecklistRequest request) {
		return checklistService.update(uid(jwt), itemId, request);
	}

	@DeleteMapping("/checklist/{itemId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long itemId) {
		checklistService.delete(uid(jwt), itemId);
	}

	private static UUID uid(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}

	private static String email(Jwt jwt) {
		return jwt.getClaimAsString("email");
	}
}

package com.aitravel.backend.note;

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
@RequestMapping("/api/my/notes")
public class MyNoteController {

	private final NotePublishService publishService;

	public MyNoteController(NotePublishService publishService) {
		this.publishService = publishService;
	}

	@PostMapping
	public NoteDetail publish(@AuthenticationPrincipal Jwt jwt, @RequestBody PublishNoteRequest request) {
		return publishService.publish(uid(jwt), email(jwt), request);
	}

	@GetMapping
	public List<MyNoteDto> mine(@AuthenticationPrincipal Jwt jwt) {
		return publishService.listMine(uid(jwt));
	}

	@PostMapping("/{id}/withdraw")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void withdraw(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
		publishService.withdraw(uid(jwt), id);
	}

	private static UUID uid(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}

	private static String email(Jwt jwt) {
		return jwt.getClaimAsString("email");
	}
}

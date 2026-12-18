package com.aitravel.backend.note;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class NoteInteractionController {

	private final NoteInteractionService interactionService;

	public NoteInteractionController(NoteInteractionService interactionService) {
		this.interactionService = interactionService;
	}

	@PostMapping("/notes/{id}/like")
	public LikeState like(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
		return interactionService.setLiked(id, authUid(jwt), email(jwt), true);
	}

	@DeleteMapping("/notes/{id}/like")
	public LikeState unlike(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
		return interactionService.setLiked(id, authUid(jwt), email(jwt), false);
	}

	@GetMapping("/notes/{id}/comments")
	public CommentPage comments(@PathVariable long id,
			@RequestParam(defaultValue = "1") int page,
			@RequestParam(defaultValue = "20") int size,
			@AuthenticationPrincipal Jwt jwt) {
		return interactionService.comments(id, page, size, jwt == null ? null : authUid(jwt));
	}

	@PostMapping("/notes/{id}/comments")
	public CommentDto addComment(@PathVariable long id, @AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody CommentRequest request) {
		return interactionService.addComment(id, authUid(jwt), email(jwt), request.content());
	}

	@DeleteMapping({"/comments/{commentId}", "/notes/comments/{commentId}"})
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteComment(@PathVariable long commentId, @AuthenticationPrincipal Jwt jwt) {
		interactionService.deleteComment(commentId, authUid(jwt), email(jwt));
	}

	@PostMapping("/favorites")
	public FavoriteState collect(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody FavoriteRequest request) {
		return interactionService.setCollected(request.noteId(), authUid(jwt), email(jwt), true);
	}

	@DeleteMapping("/favorites/{id}")
	public FavoriteState uncollect(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
		return interactionService.setCollected(id, authUid(jwt), email(jwt), false);
	}

	private static UUID authUid(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}

	private static String email(Jwt jwt) {
		return jwt.getClaimAsString("email");
	}

	public record CommentRequest(@NotNull(message = "评论需为 1–300 字") String content) {
	}

	public record FavoriteRequest(@NotNull(message = "请选择笔记") @Positive(message = "笔记标识不正确") Long noteId) {
	}
}

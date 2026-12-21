package com.aitravel.backend.note;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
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
public class FavoriteController {

	private final FavoriteService favoriteService;

	public FavoriteController(FavoriteService favoriteService) {
		this.favoriteService = favoriteService;
	}

	@GetMapping("/favorite-categories")
	public FavoriteCatalog catalog(@AuthenticationPrincipal Jwt jwt) {
		return favoriteService.catalog(authUid(jwt));
	}

	@GetMapping("/favorites")
	public FavoritePage list(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(defaultValue = "all") String category,
			@RequestParam(defaultValue = "1") int page,
			@RequestParam(defaultValue = "12") int size) {
		return favoriteService.list(authUid(jwt), category, page, size);
	}

	@PostMapping("/favorite-categories")
	public FavoriteCategory create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CategoryRequest request) {
		return favoriteService.createCategory(authUid(jwt), email(jwt), request.name());
	}

	@PatchMapping("/favorite-categories/{id}")
	public FavoriteCategory rename(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
			@Valid @RequestBody CategoryRequest request) {
		return favoriteService.renameCategory(authUid(jwt), email(jwt), id, request.name());
	}

	@DeleteMapping("/favorite-categories/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
		favoriteService.deleteCategory(authUid(jwt), email(jwt), id);
	}

	@PatchMapping("/favorites/{noteId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void move(@AuthenticationPrincipal Jwt jwt, @PathVariable long noteId,
			@Valid @RequestBody MoveRequest request) {
		favoriteService.moveFavorite(authUid(jwt), email(jwt), noteId, request.categoryId());
	}

	private static UUID authUid(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}

	private static String email(Jwt jwt) {
		return jwt.getClaimAsString("email");
	}

	public record CategoryRequest(@NotNull(message = "分类名称需为 1–20 字") String name) {
	}

	// Null 代表未分类；省略字段则不是明确的移动操作。
	public record MoveRequest(@JsonProperty(value = "categoryId", required = true)
			@Positive(message = "分类标识不正确") Long categoryId) {
	}
}

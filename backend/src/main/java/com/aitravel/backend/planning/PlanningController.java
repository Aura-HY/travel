package com.aitravel.backend.planning;

import com.aitravel.backend.history.HistoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/planning")
public class PlanningController {

	private final PlanningService service;
	private final HistoryService historyService;

	public PlanningController(PlanningService service, HistoryService historyService) {
		this.service = service;
		this.historyService = historyService;
	}

	@PostMapping("/messages")
	public PlanningService.Response send(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Request request) {
		UUID authUid = UUID.fromString(jwt.getSubject());
		String email = jwt.getClaimAsString("email");
		String preference = historyService.preferenceContent(authUid);
		PlanningService.Response response = service.respond(authUid, request.message(),
				request.conditions(), request.scope(), preference);
		HistoryService.SavedSession saved = historyService.record(authUid, email, request.sessionId(),
				request.message(), request.conditions(), response);
		return response.withHistory(saved.id(), saved.title(), !preference.isBlank());
	}

	public record Request(@NotBlank(message = "请先输入旅行需求")
			@Size(max = 2000, message = "旅行需求最多 2000 字") String message,
			@NotNull(message = "旅行条件不能为空") Map<String, Object> conditions,
			@NotNull(message = "资料范围不能为空") Map<String, Object> scope,
			Long sessionId) { }
}

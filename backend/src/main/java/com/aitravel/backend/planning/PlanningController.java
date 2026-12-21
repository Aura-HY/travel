package com.aitravel.backend.planning;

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

	public PlanningController(PlanningService service) {
		this.service = service;
	}

	@PostMapping("/messages")
	public PlanningService.Response send(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Request request) {
		return service.respond(UUID.fromString(jwt.getSubject()), request.message(),
				request.conditions(), request.scope());
	}

	public record Request(@NotBlank(message = "请先输入旅行需求")
			@Size(max = 2000, message = "旅行需求最多 2000 字") String message,
			@NotNull(message = "旅行条件不能为空") Map<String, Object> conditions,
			@NotNull(message = "资料范围不能为空") Map<String, Object> scope) { }
}

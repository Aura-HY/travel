package com.aitravel.backend.ledger;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class LedgerController {

	private final LedgerService ledgerService;

	public LedgerController(LedgerService ledgerService) {
		this.ledgerService = ledgerService;
	}

	@GetMapping("/trips/{tripId}/ledger")
	public LedgerView get(@AuthenticationPrincipal Jwt jwt, @PathVariable long tripId) {
		return ledgerService.get(uid(jwt), tripId);
	}

	@PostMapping("/trips/{tripId}/ledger")
	public LedgerView add(@AuthenticationPrincipal Jwt jwt, @PathVariable long tripId,
			@RequestBody AddLedgerRequest request) {
		return ledgerService.add(uid(jwt), email(jwt), tripId, request);
	}

	@PostMapping("/trips/{tripId}/ledger/parse")
	public LedgerView parse(@AuthenticationPrincipal Jwt jwt, @PathVariable long tripId,
			@RequestBody ParseLedgerRequest request) {
		return ledgerService.parse(uid(jwt), email(jwt), tripId, request.text());
	}

	@PutMapping("/trips/{tripId}/ledger/budget")
	public LedgerView budget(@AuthenticationPrincipal Jwt jwt, @PathVariable long tripId,
			@RequestBody BudgetRequest request) {
		return ledgerService.setBudget(uid(jwt), tripId, request.amount());
	}

	@PatchMapping("/ledger/{entryId}/confirm")
	public LedgerEntryDto confirm(@AuthenticationPrincipal Jwt jwt, @PathVariable long entryId,
			@RequestBody(required = false) ConfirmLedgerRequest request) {
		BigDecimal amount = request == null ? null : request.amount();
		return ledgerService.confirm(uid(jwt), email(jwt), entryId, amount);
	}

	@DeleteMapping("/ledger/{entryId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long entryId) {
		ledgerService.delete(uid(jwt), entryId);
	}

	private static UUID uid(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}

	private static String email(Jwt jwt) {
		return jwt.getClaimAsString("email");
	}
}

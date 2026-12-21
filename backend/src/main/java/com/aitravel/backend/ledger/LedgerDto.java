package com.aitravel.backend.ledger;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

record LedgerEntryDto(long id, Long tripId, BigDecimal amount, String category, String note,
		LocalDate occurredOn, boolean confirmed, Instant createdAt) {
}

record CategoryStat(String category, BigDecimal total, int count) {
}

record DayStat(LocalDate date, BigDecimal total) {
}

record LedgerView(long tripId, List<LedgerEntryDto> entries, BigDecimal total, BigDecimal budget,
		String warning, BigDecimal remaining, List<CategoryStat> byCategory, List<DayStat> byDay) {
}

record AddLedgerRequest(BigDecimal amount, String category, String note, LocalDate occurredOn) {
}

record ParseLedgerRequest(String text) {
}

record ConfirmLedgerRequest(BigDecimal amount) {
}

record BudgetRequest(BigDecimal amount) {
}

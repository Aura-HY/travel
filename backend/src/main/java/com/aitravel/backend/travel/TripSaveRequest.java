package com.aitravel.backend.travel;

import java.util.List;

public record TripSaveRequest(
		String destination,
		Integer days,
		String transport,
		String title,
		List<String> tips,
		List<DayPlanInput> dayPlans,
		List<SourceInput> sources) {

	public record DayPlanInput(Integer day, List<ItemInput> items) {
	}

	public record ItemInput(String title, String detail, Long noteId) {
	}

	public record SourceInput(Long noteId, String title, String city) {
	}
}

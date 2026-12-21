package com.aitravel.backend.checklist;

import java.math.BigDecimal;
import java.util.List;

record ChecklistItemDto(long id, String category, String name, int quantity, boolean checked) {
}

record ChecklistGroupDto(String category, List<ChecklistItemDto> items) {
}

record ChecklistView(long tripId, List<ChecklistGroupDto> groups, int total, int checked,
		BigDecimal progress) {
}

record AddChecklistRequest(String category, String name, Integer quantity) {
}

record GenerateChecklistRequest(String season, List<String> scenes, boolean keepChecked) {
}

record UpdateChecklistRequest(Boolean checked, String name, Integer quantity) {
}

record CheckAllRequest(Boolean checked) {
}

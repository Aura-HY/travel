package com.aitravel.backend.planning;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 将前端资料范围解析为当前用户仍收藏且公开可用的规划资料。 */
public interface PlanningSourceResolver {

	ResolvedScope resolve(UUID authUid, Map<String, Object> scope);

	record NoteMaterial(Long id, String title, String city, String content, List<String> tags) {
	}

	record ResolvedScope(boolean unavailable, String message, List<NoteMaterial> notes, String notice) {

		public static ResolvedScope normal() {
			return new ResolvedScope(false, null, List.of(), null);
		}

		public static ResolvedScope unavailable(String message) {
			return new ResolvedScope(true, message, List.of(), null);
		}

		public static ResolvedScope available(List<NoteMaterial> notes, String notice) {
			return new ResolvedScope(false, null, List.copyOf(notes), notice);
		}
	}
}

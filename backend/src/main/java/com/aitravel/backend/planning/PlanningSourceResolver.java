package com.aitravel.backend.planning;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 将前端资料范围解析为当前用户仍收藏且公开可用的规划资料。 */
public interface PlanningSourceResolver {

	ResolvedScope resolve(UUID authUid, Map<String, Object> scope);

	/** 引用的原文是否仍公开可读（撤回/草稿为不可用；仅取消收藏或移出分类仍可读）。 */
	default Set<Long> publiclyAvailable(Collection<Long> noteIds) {
		return noteIds == null ? Set.of() : Set.copyOf(noteIds);
	}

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

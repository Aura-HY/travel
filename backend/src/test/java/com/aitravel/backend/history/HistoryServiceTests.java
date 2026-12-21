package com.aitravel.backend.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.aitravel.backend.me.ProfileService;
import com.aitravel.backend.planning.PlanningService;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class HistoryServiceTests {

	@Autowired
	private HistoryService historyService;

	@Autowired
	private ProfileService profileService;

	@Test
	void recordsListsReadsAndDeletesOwnedSessions() {
		UUID authUid = UUID.randomUUID();
		String email = "history-" + authUid + "@example.com";
		profileService.getOrCreate(authUid, email);
		PlanningService.Response response = new PlanningService.Response(
				"打算旅行几天？", Map.of("destination", "杭州"));

		HistoryService.SavedSession saved = historyService.record(authUid, email, null,
				"想去杭州", Map.of("destination", "杭州"), response);
		assertTrue(saved.id() > 0);
		assertEquals(1, historyService.list(authUid).size());
		HistorySession session = historyService.get(authUid, saved.id());
		assertEquals(2, session.messages().size());
		assertEquals("user", session.messages().get(0).role());
		assertEquals("assistant", session.messages().get(1).role());
		assertEquals("打算旅行几天？", session.messages().get(1).payload().get("reply"));

		HistoryService.SavedSession updated = historyService.record(authUid, email, saved.id(),
				"两天", Map.of("destination", "杭州", "days", 2), response);
		assertEquals(saved.id(), updated.id());
		assertEquals(4, historyService.get(authUid, saved.id()).messages().size());

		UUID other = UUID.randomUUID();
		String otherEmail = "history-other-" + other + "@example.com";
		profileService.getOrCreate(other, otherEmail);
		assertThrows(HistoryNotFoundException.class, () -> historyService.get(other, saved.id()));
		assertThrows(HistoryNotFoundException.class, () -> historyService.delete(other, saved.id()));

		historyService.delete(authUid, saved.id());
		assertTrue(historyService.list(authUid).isEmpty());
	}

	@Test
	void savesAndLoadsPreferencesPerAccount() {
		UUID authUid = UUID.randomUUID();
		String email = "pref-" + authUid + "@example.com";
		profileService.getOrCreate(authUid, email);
		UUID other = UUID.randomUUID();
		profileService.getOrCreate(other, "pref-other-" + other + "@example.com");

		assertFalse(historyService.getPreference(authUid).enabled());
		assertEquals("喜欢步行和公共交通", historyService.savePreference(
				authUid, email, "  喜欢步行和公共交通  ", true).content());
		assertEquals("喜欢步行和公共交通", historyService.preferenceContent(authUid));
		assertEquals("", historyService.preferenceContent(other));

		historyService.savePreference(authUid, email, "喜欢步行和公共交通", false);
		assertEquals("", historyService.preferenceContent(authUid));
		assertThrows(IllegalArgumentException.class,
				() -> historyService.savePreference(authUid, email, "", true));
	}
}

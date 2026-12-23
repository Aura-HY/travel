package com.aitravel.backend.journal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.aitravel.backend.me.MeResponse;
import com.aitravel.backend.me.ProfileService;
import com.aitravel.backend.note.LocalImageStorage;
import com.aitravel.backend.note.UploadController;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.oauth2.jwt.Jwt;
import java.time.Instant;

@SpringBootTest
@Transactional
class JournalServiceTests {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ProfileService profileService;

	@TempDir
	Path tempDir;

	private LocalImageStorage storage;
	private JournalService journalService;

	@BeforeEach
	void setUp() {
		storage = new LocalImageStorage(tempDir);
		journalService = new JournalService(jdbcTemplate, profileService, storage);
	}

	@Test
	void protectsPrivateAndHistoricalImagesByOwner() {
		UUID owner = UUID.randomUUID();
		UUID other = UUID.randomUUID();
		String email = "images-" + owner + "@example.com";
		MeResponse user = profileService.getOrCreate(owner, email);
		MeResponse otherUser = profileService.getOrCreate(other, "other-" + other + "@example.com");
		long tripId = createTrip(user.id());
		long otherTripId = createTrip(otherUser.id());
		String image = storage.storePrivate(new MockMultipartFile("file", "a.png", "image/png", new byte[] { 1 }), owner);
		String filename = image.substring(image.lastIndexOf('/') + 1);
		UploadController controller = new UploadController(storage, jdbcTemplate);
		assertEquals(200, controller.downloadPrivate(filename, jwt(owner)).getStatusCode().value());
		assertEquals(404, controller.downloadPrivate(filename, jwt(other)).getStatusCode().value());
		assertThrows(IllegalArgumentException.class, () -> journalService.create(other, "other@example.com", otherTripId,
				new CreateJournalRequest("越权", List.of(image), null, null, null)));
		String legacy = storage.store(new MockMultipartFile("file", "old.png", "image/png", new byte[] { 2 }));
		JournalEntryDto entry = journalService.create(owner, email, tripId,
				new CreateJournalRequest("历史记录", List.of(), null, null, null));
		jdbcTemplate.update("insert into public.journal_images (entry_id, image_url, sort_order) values (?, ?, 0)", entry.id(), legacy);
		String legacyName = legacy.substring(legacy.lastIndexOf('/') + 1);
		jdbcTemplate.update("insert into public.travel_note_image (note_id, image_url, sort_order) values (1, ?, 0)", legacy);
		jdbcTemplate.update("insert into public.travel_note_image (note_id, image_url, sort_order) values (1, ?, 1)", "/api/uploads/" + legacyName.toUpperCase());
		assertEquals(404, controller.download(legacyName).getStatusCode().value());
		assertEquals(200, controller.downloadPrivate(legacyName, jwt(owner)).getStatusCode().value());
		assertEquals(404, controller.downloadPrivate(legacyName, jwt(other)).getStatusCode().value());
		assertEquals(404, controller.download(legacyName.toUpperCase()).getStatusCode().value());
		assertEquals(null, storage.path(legacyName + "."));
		journalService.delete(owner, entry.id());
		assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject("select exists(select 1 from public.private_journal_image_urls where image_url = lower(?))", Boolean.class, legacy.toUpperCase()));
		assertEquals(404, controller.download(legacyName).getStatusCode().value());
		assertEquals(404, controller.download(legacyName.toUpperCase()).getStatusCode().value());
	}

	private Jwt jwt(UUID uid) {
		return Jwt.withTokenValue("test").header("alg", "none").subject(uid.toString())
				.issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
	}

	@Test
	void createsFiltersAndDeletesEntries() {
		UUID authUid = UUID.randomUUID();
		String email = "journal-" + authUid + "@example.com";
		MeResponse user = profileService.getOrCreate(authUid, email);
		long tripId = createTrip(user.id());
		String image = storage.storePrivate(new MockMultipartFile("file", "a.png", "image/png", new byte[] { 1 }), authUid);

		JournalEntryDto entry = journalService.create(authUid, email, tripId,
				new CreateJournalRequest("西湖边吃了一碗片儿川", List.of(image), "2026-12-21T08:30:00Z", "杭州", "自动"));
		assertEquals("美食", entry.type());
		assertEquals("杭州", entry.location());
		assertEquals(List.of(image), entry.images());
		assertEquals("美食", entry.elements().get("type"));
		assertEquals("杭州", entry.elements().get("location"));
		assertEquals(1, entry.elements().get("imageCount"));

		JournalEntryDto second = journalService.create(authUid, email, tripId,
				new CreateJournalRequest("灵隐寺非常安静", List.of(), "2026-12-21T10:00:00Z", "杭州", "景点"));
		JournalPageDto page = journalService.list(authUid, tripId, null, null, 1, 20);
		assertEquals(2, page.items().size());
		assertEquals(second.id(), page.items().get(0).id());
		assertEquals(1, journalService.list(authUid, tripId, "杭州", "美食", 1, 20).items().size());
		assertTrue(journalService.list(authUid, tripId, "苏州", null, 1, 20).items().isEmpty());
		assertTrue(journalService.list(authUid, tripId, null, "交通", 1, 20).items().isEmpty());

		UUID other = UUID.randomUUID();
		profileService.getOrCreate(other, "journal-other-" + other + "@example.com");
		journalService.delete(authUid, entry.id());
		assertEquals(1, journalService.list(authUid, tripId, null, null, 1, 20).items().size());
		assertThrows(IllegalArgumentException.class, () -> journalService.delete(other, second.id()));
	}

	@Test
	void rejectsEmptyAndTooManyImages() {
		UUID authUid = UUID.randomUUID();
		String email = "journal-invalid-" + authUid + "@example.com";
		MeResponse user = profileService.getOrCreate(authUid, email);
		long tripId = createTrip(user.id());
		assertThrows(IllegalArgumentException.class, () -> journalService.create(authUid, email, tripId,
				new CreateJournalRequest(" ", List.of(), null, null, null)));
		String image = storage.storePrivate(new MockMultipartFile("file", "a.png", "image/png", new byte[] { 1 }), authUid);
		List<String> tooMany = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			tooMany.add(image);
		}
		assertThrows(IllegalArgumentException.class, () -> journalService.create(authUid, email, tripId,
				new CreateJournalRequest("", tooMany, null, null, null)));
		assertThrows(IllegalArgumentException.class, () -> journalService.create(authUid, email, tripId,
				new CreateJournalRequest("x".repeat(1001), List.of(), null, null, null)));
		assertThrows(IllegalArgumentException.class, () -> journalService.create(authUid, email, tripId,
				new CreateJournalRequest("测试", List.of(), "not-a-time", null, null)));
		assertThrows(IllegalArgumentException.class, () -> journalService.create(authUid, email, tripId,
				new CreateJournalRequest("测试", List.of(), null, null, "不存在")));
	}

	@Test
	void infersElementsSupportsEditingPaginationAndIsolatesOwners() {
		UUID authUid = UUID.randomUUID();
		String email = "journal-edit-" + authUid + "@example.com";
		MeResponse user = profileService.getOrCreate(authUid, email);
		long tripId = createTrip(user.id());

		JournalEntryDto created = journalService.create(authUid, email, tripId,
				new CreateJournalRequest("昨天在西湖边散步，风景很好", List.of(), null, null, "自动"));
		assertEquals("景点", created.type());
		assertEquals("西湖", created.location());
		assertEquals("西湖", created.elements().get("location"));
		assertTrue(created.occurredAt().isBefore(java.time.Instant.now().minusSeconds(20 * 3600)));

		JournalEntryDto updated = journalService.update(authUid, email, created.id(),
				new UpdateJournalRequest("今天在灵隐寺慢慢走", null, "", "交通"));
		assertEquals("交通", updated.type());
		assertEquals("灵隐寺", updated.location());
		assertTrue(updated.content().contains("灵隐寺"));

		UUID other = UUID.randomUUID();
		String otherEmail = "journal-other-" + other + "@example.com";
		profileService.getOrCreate(other, otherEmail);
		assertThrows(IllegalArgumentException.class,
				() -> journalService.update(other, otherEmail, created.id(), new UpdateJournalRequest("越权", null, null, null)));
		assertThrows(IllegalArgumentException.class, () -> journalService.delete(other, created.id()));
		assertThrows(com.aitravel.backend.travel.TripNotFoundException.class,
				() -> journalService.create(other, otherEmail, tripId,
						new CreateJournalRequest("越权", List.of(), null, null, null)));

		for (int i = 0; i < 20; i++) {
			jdbcTemplate.update("""
					insert into public.journal_entries (user_id, trip_id, content, occurred_at, type, elements)
					values (?, ?, ?, now() - (? * interval '1 minute'), '其他', '{}'::jsonb)
					""", user.id(), tripId, "分页记录" + i, i + 1);
		}
		JournalPageDto firstPage = journalService.list(authUid, tripId, null, null, 1, 20);
		assertEquals(20, firstPage.items().size());
		assertTrue(firstPage.hasMore());
		JournalPageDto secondPage = journalService.list(authUid, tripId, null, null, 2, 20);
		assertEquals(1, secondPage.items().size());
		assertTrue(!secondPage.hasMore());
	}

	@Test
	void infersCommonLocationPhrasesWithoutSwallowingPrefixes() {
		UUID authUid = UUID.randomUUID();
		String email = "journal-location-" + authUid + "@example.com";
		MeResponse user = profileService.getOrCreate(authUid, email);
		long tripId = createTrip(user.id());

		JournalEntryDto museum = journalService.create(authUid, email, tripId,
				new CreateJournalRequest("下午去了博物馆", List.of(), null, null, "自动"));
		assertEquals("博物馆", museum.location());
		JournalEntryDto park = journalService.create(authUid, email, tripId,
				new CreateJournalRequest("今天在公园散步", List.of(), null, null, "自动"));
		assertEquals("公园", park.location());
		JournalEntryDto hotel = journalService.create(authUid, email, tripId,
				new CreateJournalRequest("和朋友去了酒店", List.of(), null, null, "自动"));
		assertEquals("酒店", hotel.location());
	}

	private long createTrip(long userId) {
		Long id = jdbcTemplate.queryForObject("""
				insert into public.trips (user_id, dedupe_key, title, destination, days, transport, content)
				values (?, ?, '测试行程', '杭州', 2, '步行', '{"dayPlans":[]}'::jsonb)
				returning id
				""", Long.class, userId, "journal-" + UUID.randomUUID());
		return id == null ? 0 : id;
	}
}

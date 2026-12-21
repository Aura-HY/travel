package com.aitravel.backend.note;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.aitravel.backend.me.ProfileService;
import java.nio.file.Path;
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

@SpringBootTest
@Transactional
class NotePublishServiceTests {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ProfileService profileService;

	@Autowired
	private NoteQueryService noteQueryService;

	@TempDir
	Path tempDir;

	private LocalImageStorage storage;
	private NotePublishService publishService;

	@BeforeEach
	void setUp() {
		storage = new LocalImageStorage(tempDir);
		publishService = new NotePublishService(jdbcTemplate, profileService, storage, noteQueryService);
	}

	@Test
	void publishesListsAndWithdrawsOwnNote() {
		UUID authUid = UUID.randomUUID();
		String email = "publish-" + authUid + "@example.com";
		profileService.getOrCreate(authUid, email);
		String image = upload("cover.png", "image/png");

		NoteDetail detail = publishService.publish(authUid, email,
				new PublishNoteRequest("杭州", "周末西湖慢走", "从断桥走到苏堤，清晨人少。",
						List.of("西湖", "散步"), List.of(image)));

		assertTrue(detail.id() > 0);
		assertEquals("杭州", detail.city());
		assertEquals("周末西湖慢走", detail.title());
		assertEquals(1, detail.images().size());
		assertEquals(image, detail.images().get(0));
		assertEquals(1, publishService.listMine(authUid).size());
		assertEquals(detail.id(), publishService.listMine(authUid).get(0).id());

		UUID other = UUID.randomUUID();
		profileService.getOrCreate(other, "publish-other-" + other + "@example.com");
		assertThrows(NoteNotFoundException.class, () -> publishService.withdraw(other, detail.id()));
		assertEquals(1, publishService.listMine(authUid).size());

		publishService.withdraw(authUid, detail.id());
		assertTrue(publishService.listMine(authUid).isEmpty());
		assertThrows(NoteNotFoundException.class, () -> noteQueryService.getPublishedDetail(detail.id(), null));
	}

	@Test
	void rejectsInvalidFieldsAndMissingImages() {
		UUID authUid = UUID.randomUUID();
		String email = "publish-invalid-" + authUid + "@example.com";
		profileService.getOrCreate(authUid, email);
		String image = upload("cover.jpg", "image/jpeg");

		assertThrows(IllegalArgumentException.class, () -> publishService.publish(authUid, email,
				new PublishNoteRequest("", "标题", "正文", List.of(), List.of(image))));
		assertThrows(IllegalArgumentException.class, () -> publishService.publish(authUid, email,
				new PublishNoteRequest("杭州", "标题", "正文", List.of(), List.of())));
		assertThrows(IllegalArgumentException.class, () -> publishService.publish(authUid, email,
				new PublishNoteRequest("杭州", "标题", "正文", List.of(), List.of("/api/uploads/missing.png"))));
		assertThrows(IllegalArgumentException.class, () -> publishService.publish(authUid, email,
				new PublishNoteRequest("杭州", "标题", "正文",
						List.of("1", "2", "3", "4", "5", "6"), List.of(image))));
	}

	private String upload(String name, String type) {
		return storage.store(new MockMultipartFile("file", name, type, new byte[] { 1, 2, 3 }));
	}
}

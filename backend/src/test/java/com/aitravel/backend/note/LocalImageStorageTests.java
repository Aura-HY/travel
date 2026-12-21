package com.aitravel.backend.note;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

class LocalImageStorageTests {

	@TempDir
	Path tempDir;

	@Test
	void storesValidImageAndResolvesOnlySafePaths() {
		LocalImageStorage storage = new LocalImageStorage(tempDir);
		MockMultipartFile file = new MockMultipartFile("file", "cover.png", "image/png",
				new byte[] { 1, 2, 3, 4 });
		String url = storage.store(file);
		assertTrue(url.startsWith("/api/uploads/"));
		assertTrue(url.endsWith(".png"));
		assertTrue(storage.existsUrl(url));
		assertNotNull(storage.path(url.substring("/api/uploads/".length())));
		assertNull(storage.path("../escape.png"));
		assertNull(storage.path("sub/dir.png"));
	}

	@Test
	void rejectsInvalidTypeEmptyAndOversizedFiles() {
		LocalImageStorage storage = new LocalImageStorage(tempDir);
		assertThrows(IllegalArgumentException.class, () -> storage.store(
				new MockMultipartFile("file", "a.txt", "text/plain", new byte[] { 1 })));
		assertThrows(IllegalArgumentException.class, () -> storage.store(
				new MockMultipartFile("file", "empty.png", "image/png", new byte[0])));
		byte[] tooBig = new byte[(int) LocalImageStorage.MAX_BYTES + 1];
		assertThrows(IllegalArgumentException.class, () -> storage.store(
				new MockMultipartFile("file", "big.png", "image/png", tooBig)));
	}

	@Test
	void savesMatchingExtensionForWebp() throws Exception {
		LocalImageStorage storage = new LocalImageStorage(tempDir);
		String url = storage.store(new MockMultipartFile("file", "a.webp", "image/webp", new byte[] { 9 }));
		assertTrue(url.endsWith(".webp"));
		Path path = storage.path(url.substring("/api/uploads/".length()));
		assertTrue(Files.isRegularFile(path));
	}
}

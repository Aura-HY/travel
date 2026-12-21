package com.aitravel.backend.note;

import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

@RestController
public class UploadController {

	private final LocalImageStorage storage;

	public UploadController(LocalImageStorage storage) {
		this.storage = storage;
	}

	@PostMapping(value = "/api/uploads/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public Map<String, String> upload(@RequestParam("file") MultipartFile file) {
		return Map.of("url", storage.store(file));
	}

	@GetMapping("/api/uploads/{filename:.+}")
	public ResponseEntity<FileSystemResource> download(@PathVariable String filename) {
		Path path = storage.path(filename);
		if (path == null || !Files.isRegularFile(path)) {
			return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
		}
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(storage.contentType(path)))
				.body(new FileSystemResource(path));
	}
}

package com.aitravel.backend.note;

import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.CacheControl;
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
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

@RestController
public class UploadController {

	private final LocalImageStorage storage;
	private final JdbcTemplate jdbc;

	public UploadController(LocalImageStorage storage, JdbcTemplate jdbc) {
		this.storage = storage;
		this.jdbc = jdbc;
	}

	@PostMapping(value = "/api/uploads/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public Map<String, String> upload(@RequestParam("file") MultipartFile file) {
		return Map.of("url", storage.store(file));
	}

	@GetMapping("/api/uploads/{filename:.+}")
	public ResponseEntity<FileSystemResource> download(@PathVariable String filename) {
		String url = "/api/uploads/" + filename;
		Boolean visible = jdbc.queryForObject("""
				select exists(select 1 from public.travel_note_image i join public.travel_note n on n.id = i.note_id
				where i.image_url = ? and n.status = 'published')
				and not exists(select 1 from public.private_journal_image_urls where image_url = lower(?))
				""", Boolean.class, url, url);
		if (!Boolean.TRUE.equals(visible)) return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
		Path path = storage.path(filename);
		if (path == null || !Files.isRegularFile(path)) {
			return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
		}
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(storage.contentType(path)))
				.body(new FileSystemResource(path));
	}

	@PostMapping(value = "/api/journal/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public Map<String, String> uploadPrivate(@RequestParam("file") MultipartFile file, @AuthenticationPrincipal Jwt jwt) {
		return Map.of("url", storage.storePrivate(file, UUID.fromString(jwt.getSubject())));
	}

	@GetMapping("/api/journal/images/{filename:.+}")
	public ResponseEntity<FileSystemResource> downloadPrivate(@PathVariable String filename, @AuthenticationPrincipal Jwt jwt) {
		UUID uid = UUID.fromString(jwt.getSubject());
		Path path = storage.privatePath(uid, filename);
		if (path == null || !Files.isRegularFile(path)) {
			Boolean owned = jdbc.queryForObject("""
					select exists(select 1 from public.journal_images i
					join public.journal_entries j on j.id = i.entry_id
					join public.users u on u.id = j.user_id
					where lower(i.image_url) = lower(?) and u.auth_uid = ?)
					""", Boolean.class, "/api/uploads/" + filename, uid);
			if (!Boolean.TRUE.equals(owned)) return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
			path = storage.path(filename);
		}
		if (path == null || !Files.isRegularFile(path)) return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(storage.contentType(path))).body(new FileSystemResource(path));
	}
}

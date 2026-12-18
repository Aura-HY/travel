package com.aitravel.backend.note;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 发现页公开接口（访客可读，D-004：由后端统一访问数据库）。
 */
@RestController
@RequestMapping("/api/notes")
public class NoteController {

	private final NoteQueryService noteQueryService;

	public NoteController(NoteQueryService noteQueryService) {
		this.noteQueryService = noteQueryService;
	}

	@GetMapping
	public NotePage list(
			@RequestParam(required = false) String city,
			@RequestParam(required = false) String keyword,
			@RequestParam(defaultValue = "1") int page,
			@RequestParam(defaultValue = "12") int size) {
		return noteQueryService.findPublished(city, keyword, page, size);
	}

	@GetMapping("/{id}")
	public NoteDetail detail(@PathVariable long id) {
		return noteQueryService.getPublishedDetail(id);
	}

	@GetMapping("/locations")
	public List<NoteLocation> locations() {
		return noteQueryService.locations();
	}
}

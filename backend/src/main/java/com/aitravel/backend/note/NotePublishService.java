package com.aitravel.backend.note;

import com.aitravel.backend.me.MeResponse;
import com.aitravel.backend.me.ProfileService;
import java.sql.Array;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** NOTE-3 发布/撤回：只允许当前登录用户发布与撤回自己的笔记；图片由本地存储返回 URL。 */
@Service
public class NotePublishService {

	private static final int MAX_TAGS = 5;
	private static final int MAX_IMAGES = 6;

	private final JdbcTemplate jdbcTemplate;
	private final ProfileService profileService;
	private final LocalImageStorage imageStorage;
	private final NoteQueryService noteQueryService;

	public NotePublishService(JdbcTemplate jdbcTemplate, ProfileService profileService,
			LocalImageStorage imageStorage, NoteQueryService noteQueryService) {
		this.jdbcTemplate = jdbcTemplate;
		this.profileService = profileService;
		this.imageStorage = imageStorage;
		this.noteQueryService = noteQueryService;
	}

	@Transactional
	public NoteDetail publish(UUID authUid, String email, PublishNoteRequest request) {
		ValidatedNote note = validate(request);
		MeResponse user = profileService.getOrCreate(authUid, email);
		KeyHolder keyHolder = new GeneratedKeyHolder();
		jdbcTemplate.update(connection -> {
			PreparedStatement statement = connection.prepareStatement("""
					insert into public.travel_note
					  (user_id, title, content, tags, location, status, published_at, author_name, source)
					values (?, ?, ?, ?, ?, 'published', now(), ?, 'user')
					""", new String[] { "id" });
			statement.setLong(1, user.id());
			statement.setString(2, note.title());
			statement.setString(3, note.content());
			Array tags = connection.createArrayOf("text", note.tags().toArray());
			statement.setArray(4, tags);
			statement.setString(5, note.city());
			statement.setString(6, user.nickname());
			return statement;
		}, keyHolder);
		Number key = keyHolder.getKey();
		if (key == null) {
			throw new IllegalStateException("笔记发布失败");
		}
		long noteId = key.longValue();
		int order = 0;
		for (String image : note.images()) {
			jdbcTemplate.update("""
					insert into public.travel_note_image (note_id, image_url, sort_order) values (?, ?, ?)
					""", noteId, image, order++);
		}
		return noteQueryService.getPublishedDetail(noteId, user.id());
	}

	@Transactional(readOnly = true)
	public List<MyNoteDto> listMine(UUID authUid) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			return List.of();
		}
		return jdbcTemplate.query("""
				select n.id, n.title, n.location,
				       coalesce(n.published_at, n.created_at) as created_at,
				       (select i.image_url from public.travel_note_image i where i.note_id = n.id
				        order by i.sort_order, i.id limit 1) as cover_image_url
				from public.travel_note n
				where n.user_id = ? and n.status = 'published'
				order by coalesce(n.published_at, n.created_at) desc, n.id desc
				""", (rs, rowNum) -> {
			Timestamp createdAt = rs.getTimestamp("created_at");
			return new MyNoteDto(rs.getLong("id"), rs.getString("title"), rs.getString("location"),
					createdAt == null ? Instant.now() : createdAt.toInstant(), rs.getString("cover_image_url"));
		}, userId);
	}

	@Transactional
	public void withdraw(UUID authUid, long noteId) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			throw new NoteNotFoundException("笔记不存在或无权撤回");
		}
		int changed = jdbcTemplate.update("""
				update public.travel_note
				set status = 'draft', published_at = null, updated_at = now()
				where id = ? and user_id = ? and status = 'published'
				""", noteId, userId);
		if (changed == 0) {
			throw new NoteNotFoundException("笔记不存在或无权撤回");
		}
	}

	private ValidatedNote validate(PublishNoteRequest request) {
		if (request == null) {
			throw new IllegalArgumentException("请填写笔记内容");
		}
		String city = trim(request.city());
		if (city.isEmpty() || codePoints(city) > 20) {
			throw new IllegalArgumentException("城市需为 1–20 字");
		}
		String title = trim(request.title());
		if (title.isEmpty() || codePoints(title) > 40) {
			throw new IllegalArgumentException("标题需为 1–40 字");
		}
		String content = trim(request.content());
		if (content.isEmpty() || codePoints(content) > 2000) {
			throw new IllegalArgumentException("正文需为 1–2000 字");
		}
		List<String> tags = new ArrayList<>();
		Set<String> seenTags = new LinkedHashSet<>();
		if (request.tags() != null) {
			if (request.tags().size() > MAX_TAGS) {
				throw new IllegalArgumentException("标签最多 5 个");
			}
			for (String raw : request.tags()) {
				String tag = trim(raw);
				if (tag.isEmpty() || codePoints(tag) > 12) {
					throw new IllegalArgumentException("每个标签需为 1–12 字");
				}
				if (seenTags.add(tag)) {
					tags.add(tag);
				}
			}
		}
		List<String> images = request.images() == null ? List.of() : request.images();
		if (images.isEmpty() || images.size() > MAX_IMAGES) {
			throw new IllegalArgumentException("请上传 1–6 张图片");
		}
		for (String image : images) {
			Boolean isPrivate = jdbcTemplate.queryForObject("select exists(select 1 from public.private_journal_image_urls where image_url = lower(?))", Boolean.class, image);
			if (!imageStorage.existsUrl(image) || Boolean.TRUE.equals(isPrivate)) {
				throw new IllegalArgumentException("图片尚未上传完成或已失效，请重试");
			}
		}
		return new ValidatedNote(city, title, content, tags, List.copyOf(images));
	}

	private static String trim(String value) {
		return value == null ? "" : value.trim();
	}

	private static int codePoints(String value) {
		return value.codePointCount(0, value.length());
	}

	private record ValidatedNote(String city, String title, String content, List<String> tags,
			List<String> images) {
	}
}

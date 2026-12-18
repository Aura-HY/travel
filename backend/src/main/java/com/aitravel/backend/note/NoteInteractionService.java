package com.aitravel.backend.note;

import com.aitravel.backend.me.MeResponse;
import com.aitravel.backend.me.ProfileService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 笔记互动：点赞、评论与收藏。真实用户经 Supabase JWT sub → users.auth_uid 映射；
 * 虚拟作者不参与互动。
 */
@Service
public class NoteInteractionService {

	private final JdbcTemplate jdbcTemplate;
	private final ProfileService profileService;

	public NoteInteractionService(JdbcTemplate jdbcTemplate, ProfileService profileService) {
		this.jdbcTemplate = jdbcTemplate;
		this.profileService = profileService;
	}

	@Transactional
	public LikeState setLiked(long noteId, UUID authUid, String email, boolean liked) {
		MeResponse user = profileService.getOrCreate(authUid, email);
		requirePublished(noteId, true);

		int changed;
		if (liked) {
			changed = jdbcTemplate.update(
					"insert into public.note_likes (user_id, note_id) values (?, ?) on conflict do nothing",
					user.id(), noteId);
			if (changed > 0) {
				jdbcTemplate.update(
						"update public.travel_note set liked_count = liked_count + 1 where id = ?", noteId);
			}
		}
		else {
			changed = jdbcTemplate.update(
					"delete from public.note_likes where user_id = ? and note_id = ?", user.id(), noteId);
			if (changed > 0) {
				jdbcTemplate.update(
						"update public.travel_note set liked_count = greatest(liked_count - 1, 0) where id = ?", noteId);
			}
		}
		int count = jdbcTemplate.queryForObject(
				"select liked_count from public.travel_note where id = ?", Integer.class, noteId);
		return new LikeState(liked, count);
	}

	@Transactional
	public FavoriteState setCollected(long noteId, UUID authUid, String email, boolean collected) {
		MeResponse user = profileService.getOrCreate(authUid, email);
		requirePublished(noteId, true);

		int changed;
		if (collected) {
			changed = jdbcTemplate.update("""
					insert into public.note_favorites (user_id, note_id)
					values (?, ?) on conflict do nothing
					""", user.id(), noteId);
			if (changed > 0) {
				jdbcTemplate.update(
						"update public.travel_note set collected_count = collected_count + 1 where id = ?", noteId);
			}
		}
		else {
			changed = jdbcTemplate.update(
					"delete from public.note_favorites where user_id = ? and note_id = ?", user.id(), noteId);
			if (changed > 0) {
				jdbcTemplate.update(
						"update public.travel_note set collected_count = greatest(collected_count - 1, 0) where id = ?", noteId);
			}
		}
		int count = jdbcTemplate.queryForObject(
				"select collected_count from public.travel_note where id = ?", Integer.class, noteId);
		return new FavoriteState(collected, count);
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public CommentPage comments(long noteId, int page, int size, UUID authUid) {
		if (page < 1) {
			throw new IllegalArgumentException("页码必须大于等于 1");
		}
		int safeSize = size <= 0 ? 20 : Math.min(size, 20);
		int totalCount = requirePublished(noteId, false);
		Long currentUserId = authUid == null ? null : profileService.findIdByAuthUid(authUid).orElse(null);

		List<CommentDto> rows = jdbcTemplate.query("""
				select c.id, c.user_id, c.content, c.created_at, coalesce(u.nickname, '旅行者') as author_nickname
				from public.note_comments c
				left join public.users u on u.id = c.user_id
				where c.note_id = ?
				order by c.created_at desc, c.id desc
				limit ? offset ?
				""", (rs, rowNum) -> mapComment(rs, currentUserId), noteId,
				safeSize + 1, (long) (page - 1) * safeSize);

		boolean hasMore = rows.size() > safeSize;
		if (hasMore) {
			rows = rows.subList(0, safeSize);
		}
		return new CommentPage(rows, page, safeSize, hasMore, totalCount);
	}

	@Transactional
	public CommentDto addComment(long noteId, UUID authUid, String email, String rawContent) {
		String content = rawContent == null ? "" : rawContent.replaceAll("(?U)^[\\s\\uFEFF]+|[\\s\\uFEFF]+$", "");
		if (content.isEmpty() || content.indexOf(0) >= 0 || content.codePointCount(0, content.length()) > 300) {
			throw new IllegalArgumentException("评论需为 1–300 字");
		}
		MeResponse user = profileService.getOrCreate(authUid, email);
		requirePublished(noteId, true);

		CommentDto comment = jdbcTemplate.queryForObject("""
				insert into public.note_comments (note_id, user_id, content)
				values (?, ?, ?) returning id, created_at
				""", (rs, rowNum) -> new CommentDto(rs.getLong("id"), user.nickname(),
					content, rs.getTimestamp("created_at").toInstant(), true), noteId, user.id(), content);
		jdbcTemplate.update(
				"update public.travel_note set comment_count = comment_count + 1 where id = ?", noteId);
		return comment;
	}

	@Transactional
	public void deleteComment(long commentId, UUID authUid, String email) {
		MeResponse user = profileService.getOrCreate(authUid, email);
		Long noteId = jdbcTemplate.query(
				"select note_id from public.note_comments where id = ? and user_id = ?",
				(rs, rowNum) -> rs.getLong("note_id"), commentId, user.id())
				.stream().findFirst()
				.orElseThrow(() -> new NoteNotFoundException("评论不存在或无权删除"));
		requirePublished(noteId, true);
		int deleted = jdbcTemplate.update(
				"delete from public.note_comments where id = ? and user_id = ?", commentId, user.id());
		if (deleted == 0) {
			throw new NoteNotFoundException("评论不存在或无权删除");
		}
		jdbcTemplate.update(
				"update public.travel_note set comment_count = greatest(comment_count - 1, 0) where id = ?", noteId);
	}

	// Serialize writes on the note row so status, interaction records and aggregate counts agree.
	private int requirePublished(long noteId, boolean lockForWrite) {
		String sql = "select comment_count from public.travel_note where id = ? and status = 'published'";
		return jdbcTemplate.query(sql + (lockForWrite ? " for update" : ""),
				(rs, rowNum) -> rs.getInt("comment_count"), noteId)
				.stream().findFirst().orElseThrow(() -> new NoteNotFoundException("该笔记已不可用"));
	}

	private CommentDto mapComment(ResultSet rs, Long currentUserId) throws SQLException {
		java.sql.Timestamp createdAt = rs.getTimestamp("created_at");
		long userId = rs.getLong("user_id");
		return new CommentDto(
				rs.getLong("id"),
				rs.getString("author_nickname"),
				rs.getString("content"),
				createdAt == null ? Instant.now() : createdAt.toInstant(),
				currentUserId != null && currentUserId == userId);
	}
}

package com.aitravel.backend.note;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 公开笔记查询（发现页），数据来自云端既有表：
 * travel_note + users（作者）+ travel_note_image（封面）。
 * 只返回 published；地点字段为 location；关键词匹配标题/正文/地点/标签。
 */
@Service
public class NoteQueryService {

	private static final int DEFAULT_SIZE = 12;
	private static final int MAX_SIZE = 20;
	private static final int MAX_KEYWORD_LENGTH = 50;
	private static final int MAX_LOCATIONS = 30;

	private final JdbcTemplate jdbcTemplate;

	public NoteQueryService(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Transactional(readOnly = true)
	public NotePage findPublished(String city, String keyword, int page, int size) {
		if (page < 1) {
			throw new IllegalArgumentException("页码必须大于等于 1");
		}
		int safeSize = size <= 0 ? DEFAULT_SIZE : size;
		if (safeSize > MAX_SIZE) {
			throw new IllegalArgumentException("每页最多 20 篇笔记");
		}

		String normalizedCity = trimToNull(city);
		String normalizedKeyword = trimToNull(keyword);
		if (normalizedKeyword != null && normalizedKeyword.length() > MAX_KEYWORD_LENGTH) {
			throw new IllegalArgumentException("关键词最多 50 字");
		}

		StringBuilder where = new StringBuilder("n.status = 'published'");
		List<Object> params = new ArrayList<>();
		if (normalizedCity != null) {
			where.append(" and n.location = ?");
			params.add(normalizedCity);
		}
		if (normalizedKeyword != null) {
			String like = "%" + normalizedKeyword + "%";
			where.append("""
					 and (n.title ilike ? or n.content ilike ? or n.location ilike ?
					      or array_to_string(n.tags, ' ') ilike ?)
					""");
			params.add(like);
			params.add(like);
			params.add(like);
			params.add(like);
		}

		String sql = """
				select n.id,
				       coalesce(nullif(u.nickname, ''), nullif(n.author_name, ''), '旅行者') as author_nickname,
				       n.location,
				       n.title,
				       n.tags,
				       n.liked_count,
				       coalesce(n.published_at, n.created_at) as created_at,
				       (select i.image_url
				          from public.travel_note_image i
				         where i.note_id = n.id
				         order by i.sort_order, i.id
				         limit 1) as cover_image_url
				from public.travel_note n
				left join public.users u on u.id = n.user_id
				where %s
				order by coalesce(n.published_at, n.created_at) desc, n.id desc
				limit ? offset ?
				""".formatted(where);

		List<Object> queryParams = new ArrayList<>(params);
		queryParams.add(safeSize + 1);
		queryParams.add((page - 1) * safeSize);

		List<NoteSummary> rows = jdbcTemplate.query(sql, NoteQueryService::mapSummaryRow, queryParams.toArray());
		boolean hasMore = rows.size() > safeSize;
		if (hasMore) {
			rows = new ArrayList<>(rows.subList(0, safeSize));
		}
		return new NotePage(rows, page, safeSize, hasMore);
	}

	@Transactional(readOnly = true)
	public List<NoteLocation> locations() {
		return jdbcTemplate.query("""
				select location, count(*) as note_count
				from public.travel_note
				where status = 'published' and location is not null and location <> ''
				group by location
				order by note_count desc, location
				limit ?
				""", (rs, rowNum) -> new NoteLocation(rs.getString("location"), rs.getLong("note_count")), MAX_LOCATIONS);
	}

	@Transactional(readOnly = true)
	public NoteDetail getPublishedDetail(long id, Long currentUserId) {
		List<NoteDetail> notes = jdbcTemplate.query("""
				select n.id,
				       coalesce(nullif(u.nickname, ''), nullif(n.author_name, ''), '旅行者') as author_nickname,
				       u.avatar_url,
				       n.location,
				       n.title,
				       n.content,
				       n.tags,
				       n.liked_count,
				       n.comment_count,
				       n.collected_count,
				       exists(select 1 from public.note_likes l where l.note_id = n.id and l.user_id = ?) as liked,
				       f.note_id is not null as collected,
				       f.category_id,
				       c.name as category_name,
				       coalesce(n.published_at, n.created_at) as created_at
				from public.travel_note n
				left join public.users u on u.id = n.user_id
				left join public.note_favorites f on f.note_id = n.id and f.user_id = ?
				left join public.favorite_categories c on c.user_id = f.user_id and c.id = f.category_id
				where n.id = ? and n.status = 'published'
				""", (rs, rowNum) -> {
			Array tagArray = rs.getArray("tags");
			List<String> tags = tagArray == null ? List.of() : Arrays.asList((String[]) tagArray.getArray());
			java.sql.Timestamp createdAt = rs.getTimestamp("created_at");
			return new NoteDetail(
					rs.getLong("id"),
					rs.getString("author_nickname"),
					rs.getString("avatar_url"),
					rs.getString("location"),
					rs.getString("title"),
					rs.getString("content"),
					List.of(),
					tags,
					rs.getInt("liked_count"),
					rs.getInt("comment_count"),
					rs.getInt("collected_count"),
					rs.getBoolean("liked"),
					rs.getBoolean("collected"),
					rs.getObject("category_id", Long.class),
					rs.getString("category_name"),
					createdAt == null ? Instant.now() : createdAt.toInstant());
		}, currentUserId, currentUserId, id);

		if (notes.isEmpty()) {
			throw new NoteNotFoundException("该笔记已不可用");
		}
		NoteDetail detail = notes.get(0);
		List<String> images = jdbcTemplate.query(
				"select image_url from public.travel_note_image where note_id = ? order by sort_order, id",
				(rs, rowNum) -> rs.getString("image_url"), id);
		return new NoteDetail(detail.id(), detail.authorNickname(), detail.authorAvatarUrl(), detail.city(),
				detail.title(), detail.body(), images, detail.tags(), detail.likeCount(),
				detail.commentCount(), detail.collectedCount(), detail.liked(), detail.collected(),
				detail.categoryId(), detail.categoryName(), detail.createdAt());
	}

	static NoteSummary mapSummaryRow(ResultSet rs, int rowNum) throws SQLException {
		Long id = rs.getLong("id");
		Array tagArray = rs.getArray("tags");
		List<String> tags = tagArray == null
				? List.of()
				: Arrays.asList((String[]) tagArray.getArray());
		java.sql.Timestamp createdAt = rs.getTimestamp("created_at");
		return new NoteSummary(
				id,
				rs.getString("author_nickname"),
				rs.getString("location"),
				rs.getString("title"),
				rs.getString("cover_image_url"),
				tags,
				rs.getInt("liked_count"),
				createdAt == null ? Instant.now() : createdAt.toInstant());
	}

	private static String trimToNull(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}
}

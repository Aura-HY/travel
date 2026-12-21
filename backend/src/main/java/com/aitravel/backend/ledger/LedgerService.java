package com.aitravel.backend.ledger;

import com.aitravel.backend.me.ProfileService;
import com.aitravel.backend.travel.TripNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** BOOK-1 账本：一句话识别、手动记账、待确认、预算预警与统计；条目按用户与行程隔离。 */
@Service
public class LedgerService {

	private static final List<String> CATEGORIES = List.of("餐饮", "交通", "住宿", "门票", "购物", "其他");
	private static final Pattern AMOUNT = Pattern.compile("\\d+(?:\\.\\d{1,2})?");
	private static final Pattern INVALID_DECIMAL = Pattern.compile("\\d+\\.\\d{3,}");
	private static final Pattern QUANTITY = Pattern.compile(
			"\\d+(?:\\.\\d+)?(?:个月|小时|分钟|公里|公斤|个|杯|份|人|张|件|碗|瓶|次|天|晚|只|斤|克|盒|包|支|双|套|位|间|片|根|条|袋|本|米|岁|周)");
	private static final Pattern DATE_WORD = Pattern.compile("今天|昨天|前天");
	private static final Pattern DATE_MD = Pattern.compile("(\\d{1,2})月(\\d{1,2})[日号]?");
	private static final Pattern PUNCTUATION = Pattern.compile("[，,。;；\\n]+");
	private static final BigDecimal MAX_AMOUNT = new BigDecimal("100000000");

	private final JdbcTemplate jdbcTemplate;
	private final ProfileService profileService;

	public LedgerService(JdbcTemplate jdbcTemplate, ProfileService profileService) {
		this.jdbcTemplate = jdbcTemplate;
		this.profileService = profileService;
	}

	@Transactional(readOnly = true)
	public LedgerView get(UUID authUid, long tripId) {
		long userId = requireTrip(authUid, tripId);
		List<LedgerEntryDto> entries = jdbcTemplate.query("""
				select id, trip_id, amount, category, note, occurred_on, confirmed, created_at
				from public.ledger_entries
				where user_id = ? and trip_id = ?
				order by occurred_on desc, id desc
				""", LedgerService::mapEntry, userId, tripId);
		BigDecimal budget = budget(userId, tripId);
		BigDecimal total = BigDecimal.ZERO;
		Map<String, BigDecimal> categoryTotals = new LinkedHashMap<>();
		Map<String, Integer> categoryCounts = new LinkedHashMap<>();
		Map<LocalDate, BigDecimal> dayTotals = new LinkedHashMap<>();
		for (LedgerEntryDto entry : entries) {
			if (!entry.confirmed()) {
				continue;
			}
			total = total.add(entry.amount());
			categoryTotals.merge(entry.category(), entry.amount(), BigDecimal::add);
			categoryCounts.merge(entry.category(), 1, Integer::sum);
			dayTotals.merge(entry.occurredOn(), entry.amount(), BigDecimal::add);
		}
		List<CategoryStat> byCategory = new ArrayList<>();
		for (String category : CATEGORIES) {
			if (categoryTotals.containsKey(category)) {
				byCategory.add(new CategoryStat(category, categoryTotals.get(category),
						categoryCounts.get(category)));
			}
		}
		List<DayStat> byDay = new ArrayList<>();
		for (Map.Entry<LocalDate, BigDecimal> item : dayTotals.entrySet()) {
			byDay.add(new DayStat(item.getKey(), item.getValue()));
		}
		byDay.sort((a, b) -> b.date().compareTo(a.date()));
		String warning = null;
		if (budget.compareTo(BigDecimal.ZERO) > 0) {
			if (total.compareTo(budget) >= 0) {
				warning = "100";
			}
			else if (total.multiply(BigDecimal.valueOf(100))
					.compareTo(budget.multiply(BigDecimal.valueOf(80))) >= 0) {
				warning = "80";
			}
		}
		BigDecimal remaining = budget.subtract(total).max(BigDecimal.ZERO);
		return new LedgerView(tripId, entries, money(total), money(budget), warning, money(remaining),
				byCategory, byDay);
	}

	@Transactional
	public LedgerView add(UUID authUid, String email, long tripId, AddLedgerRequest request) {
		long userId = requireTrip(authUid, tripId);
		BigDecimal amount = validateAmount(request.amount());
		String category = validateCategory(request.category());
		String note = validateNote(request.note());
		LocalDate occurredOn = request.occurredOn() == null ? LocalDate.now() : request.occurredOn();
		jdbcTemplate.update("""
				insert into public.ledger_entries (user_id, trip_id, amount, category, note, occurred_on, confirmed)
				values (?, ?, ?, ?, ?, ?, true)
				""", userId, tripId, amount, category, note, occurredOn);
		return get(authUid, tripId);
	}

	@Transactional
	public LedgerView parse(UUID authUid, String email, long tripId, String text) {
		long userId = requireTrip(authUid, tripId);
		String input = text == null ? "" : text.trim();
		if (input.isEmpty() || input.codePointCount(0, input.length()) > 200) {
			throw new IllegalArgumentException("一句话记账需为 1–200 字");
		}
		List<String> segments = splitSegments(input);
		if (segments.size() > 10) {
			throw new IllegalArgumentException("一句话最多记 10 笔，请拆分后重试");
		}
		LocalDate today = LocalDate.now();
		for (String segment : segments) {
			String working = segment;
			LocalDate occurredOn = today;
			Matcher dateWord = DATE_WORD.matcher(working);
			if (dateWord.find()) {
				occurredOn = switch (dateWord.group()) {
					case "昨天" -> today.minusDays(1);
					case "前天" -> today.minusDays(2);
					default -> today;
				};
				working = (working.substring(0, dateWord.start()) + working.substring(dateWord.end())).trim();
			}
			else {
				Matcher dateMd = DATE_MD.matcher(working);
				if (dateMd.find()) {
					try {
						occurredOn = LocalDate.of(today.getYear(), Integer.parseInt(dateMd.group(1)),
								Integer.parseInt(dateMd.group(2)));
						working = (working.substring(0, dateMd.start()) + working.substring(dateMd.end())).trim();
					}
					catch (RuntimeException ignored) {
						// 非法日期不猜测，保留在备注中。
					}
				}
			}
			if (!hasMeaningfulContent(working)) {
				continue;
			}
			if (INVALID_DECIMAL.matcher(working).find()) {
				throw new IllegalArgumentException("金额最多保留两位小数");
			}
			String amountSource = blankQuantities(working);
			Matcher matcher = AMOUNT.matcher(amountSource);
			int amountStart = -1;
			int amountEnd = -1;
			String chosen = null;
			int unitStart = -1;
			int unitEnd = -1;
			String unitChosen = null;
			int candidateCount = 0;
			while (matcher.find()) {
				String after = amountSource.substring(matcher.end());
				if (after.startsWith("年") || after.startsWith("月") || after.startsWith("日") || after.startsWith("号")) {
					continue;
				}
				candidateCount++;
				chosen = matcher.group();
				amountStart = matcher.start();
				amountEnd = matcher.end();
				String rest = after.stripLeading();
				if (!rest.isEmpty() && "元块钱".indexOf(rest.charAt(0)) >= 0) {
					int unitOffset = after.indexOf(rest.charAt(0));
					unitChosen = chosen;
					unitStart = amountStart;
					unitEnd = matcher.end() + unitOffset + 1;
				}
			}
			if (candidateCount > 1) {
				// 同一片段出现多个金额且无分隔，无法判断归属：保留整段待确认。
				chosen = null;
				unitChosen = null;
			}
			if (unitChosen != null) {
				chosen = unitChosen;
				amountStart = unitStart;
				amountEnd = unitEnd;
			}
			BigDecimal amount = null;
			String note;
			if (chosen != null) {
				amount = new BigDecimal(chosen).setScale(2, RoundingMode.HALF_UP);
				if (amount.compareTo(BigDecimal.ZERO) <= 0 || amount.compareTo(MAX_AMOUNT) > 0) {
					throw new IllegalArgumentException("金额需大于 0 且不超过 1 亿");
				}
				note = (working.substring(0, amountStart) + working.substring(amountEnd))
						.replaceAll("^[元块钱¥￥\\s，,。;；:：]+|[元块钱¥￥\\s，,。;；:：]+$", "").trim();
			}
			else {
				note = working.trim();
			}
			if (note.codePointCount(0, note.length()) > 100) {
				throw new IllegalArgumentException("单笔备注最多 100 字");
			}
			String category = inferCategory(segment);
			boolean confirmed = amount != null;
			jdbcTemplate.update("""
					insert into public.ledger_entries (user_id, trip_id, amount, category, note, occurred_on, confirmed, created_at)
					values (?, ?, ?, ?, ?, ?, ?, now())
					""", userId, tripId, amount == null ? BigDecimal.ZERO.setScale(2) : amount,
					category, note, occurredOn, confirmed);
		}
		return get(authUid, tripId);
	}

	private static List<String> splitSegments(String input) {
		List<String> segments = new ArrayList<>();
		for (String raw : PUNCTUATION.split(input)) {
			String chunk = raw.trim();
			if (chunk.isEmpty()) {
				continue;
			}
			String[] tokens = chunk.split("\\s+");
			if (tokens.length <= 1) {
				segments.add(chunk);
				continue;
			}
			StringBuilder current = new StringBuilder(tokens[0]);
			for (int i = 1; i < tokens.length; i++) {
				String next = tokens[i];
				boolean accHasAmount = hasAmountToken(current.toString());
				boolean nextHasDigit = next.chars().anyMatch(Character::isDigit);
				if (accHasAmount && (nextHasDigit || remainingHasDigit(tokens, i + 1))) {
					segments.add(current.toString().trim());
					current = new StringBuilder(next);
				}
				else {
					current.append(' ').append(next);
				}
			}
			String tail = current.toString().trim();
			if (!tail.isEmpty()) {
				segments.add(tail);
			}
		}
		return segments;
	}

	private static boolean remainingHasDigit(String[] tokens, int from) {
		for (int i = from; i < tokens.length; i++) {
			if (tokens[i].chars().anyMatch(Character::isDigit)) {
				return true;
			}
		}
		return false;
	}

	private static boolean hasAmountToken(String text) {
		String stripped = DATE_WORD.matcher(text).replaceAll(" ");
		stripped = DATE_MD.matcher(stripped).replaceAll(" ");
		String source = blankQuantities(stripped);
		Matcher matcher = AMOUNT.matcher(source);
		while (matcher.find()) {
			String after = source.substring(matcher.end());
			if (!(after.startsWith("年") || after.startsWith("月") || after.startsWith("日") || after.startsWith("号"))) {
				return true;
			}
		}
		return false;
	}

	private static boolean hasMeaningfulContent(String text) {
		return !blankQuantities(text).replaceAll("[\\s，,。;；:：]+", "").isEmpty();
	}

	private static String blankQuantities(String input) {
		Matcher matcher = QUANTITY.matcher(input);
		StringBuilder builder = new StringBuilder(input.length());
		int cursor = 0;
		while (matcher.find()) {
			builder.append(input, cursor, matcher.start());
			builder.append(" ".repeat(Math.max(1, matcher.end() - matcher.start())));
			cursor = matcher.end();
		}
		builder.append(input, cursor, input.length());
		return builder.toString();
	}

	@Transactional
	public LedgerView setBudget(UUID authUid, long tripId, BigDecimal amount) {
		long userId = requireTrip(authUid, tripId);
		if (amount == null || amount.compareTo(BigDecimal.ZERO) < 0 || amount.compareTo(MAX_AMOUNT) > 0) {
			throw new IllegalArgumentException("预算需为 0–1 亿");
		}
		jdbcTemplate.update("""
				insert into public.trip_budgets (trip_id, user_id, amount)
				values (?, ?, ?)
				on conflict (trip_id) do update set amount = excluded.amount, updated_at = now()
				""", tripId, userId, amount.setScale(2, RoundingMode.HALF_UP));
		return get(authUid, tripId);
	}

	@Transactional
	public LedgerEntryDto confirm(UUID authUid, String email, long entryId, BigDecimal amount) {
		long userId = profileService.getOrCreate(authUid, email).id();
		List<LedgerEntryDto> rows = jdbcTemplate.query("""
				select id, trip_id, amount, category, note, occurred_on, confirmed, created_at
				from public.ledger_entries where id = ? and user_id = ?
				""", LedgerService::mapEntry, entryId, userId);
		if (rows.isEmpty()) {
			throw new IllegalArgumentException("账单不存在或无权操作");
		}
		LedgerEntryDto current = rows.get(0);
		BigDecimal finalAmount = amount == null ? current.amount() : validateAmount(amount);
		if (finalAmount.compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalArgumentException("请填写确认金额");
		}
		jdbcTemplate.update("update public.ledger_entries set amount = ?, confirmed = true where id = ? and user_id = ?",
				finalAmount, entryId, userId);
		return new LedgerEntryDto(current.id(), current.tripId(), finalAmount, current.category(),
				current.note(), current.occurredOn(), true, current.createdAt());
	}

	@Transactional
	public void delete(UUID authUid, long entryId) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		int changed = userId == null ? 0 : jdbcTemplate.update(
				"delete from public.ledger_entries where id = ? and user_id = ?", entryId, userId);
		if (changed == 0) {
			throw new IllegalArgumentException("账单不存在或无权操作");
		}
	}

	private long requireTrip(UUID authUid, long tripId) {
		Long userId = profileService.findIdByAuthUid(authUid).orElse(null);
		if (userId == null) {
			throw new TripNotFoundException("行程不存在或已删除");
		}
		Integer count = jdbcTemplate.queryForObject("""
				select count(*) from public.trips where id = ? and user_id = ?
				""", Integer.class, tripId, userId);
		if (count == null || count == 0) {
			throw new TripNotFoundException("行程不存在或已删除");
		}
		return userId;
	}

	private BigDecimal budget(long userId, long tripId) {
		List<BigDecimal> rows = jdbcTemplate.query("""
				select amount from public.trip_budgets where trip_id = ? and user_id = ?
				""", (rs, rowNum) -> rs.getBigDecimal("amount"), tripId, userId);
		return rows.isEmpty() ? BigDecimal.ZERO.setScale(2) : money(rows.get(0));
	}

	private static LedgerEntryDto mapEntry(ResultSet rs, int rowNum) throws SQLException {
		Date date = rs.getDate("occurred_on");
		Timestamp created = rs.getTimestamp("created_at");
		return new LedgerEntryDto(rs.getLong("id"), rs.getObject("trip_id", Long.class),
				money(rs.getBigDecimal("amount")), rs.getString("category"), rs.getString("note"),
				(date == null ? LocalDate.now() : date.toLocalDate()), rs.getBoolean("confirmed"),
				created == null ? Instant.now() : created.toInstant());
	}

	private static BigDecimal validateAmount(BigDecimal amount) {
		if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0 || amount.compareTo(MAX_AMOUNT) > 0) {
			throw new IllegalArgumentException("金额需大于 0 且不超过 1 亿");
		}
		return amount.setScale(2, RoundingMode.HALF_UP);
	}

	private static String validateCategory(String value) {
		String category = value == null ? "" : value.trim();
		if (!CATEGORIES.contains(category)) {
			throw new IllegalArgumentException("请选择正确的消费分类");
		}
		return category;
	}

	private static String validateNote(String value) {
		String note = value == null ? "" : value.trim();
		if (note.codePointCount(0, note.length()) > 100) {
			throw new IllegalArgumentException("备注最多 100 字");
		}
		return note;
	}

	private static String inferCategory(String segment) {
		if (matches(segment, "午饭", "早饭", "早餐", "午餐", "晚餐", "吃饭", "饭", "咖啡", "奶茶", "饮", "吃")) {
			return "餐饮";
		}
		if (matches(segment, "打车", "地铁", "公交", "高铁", "机票", "火车", "车票", "加油", "停车", "交通")) {
			return "交通";
		}
		if (matches(segment, "酒店", "民宿", "住宿", "房费")) {
			return "住宿";
		}
		if (matches(segment, "门票", "景区", "博物馆", "景点")) {
			return "门票";
		}
		if (matches(segment, "购物", "超市", "纪念品", "买")) {
			return "购物";
		}
		return "其他";
	}

	private static boolean matches(String text, String... keywords) {
		for (String keyword : keywords) {
			if (text.contains(keyword)) {
				return true;
			}
		}
		return false;
	}

	private static BigDecimal money(BigDecimal value) {
		return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
	}
}

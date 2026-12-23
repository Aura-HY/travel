package com.aitravel.backend.retro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.aitravel.backend.me.MeResponse;
import com.aitravel.backend.me.ProfileService;
import com.aitravel.backend.travel.TripNotFoundException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class RetroServiceTests {

	@Autowired
	private RetroService retroService;

	@Autowired
	private ProfileService profileService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void generatesStableRetroDetectsUpdatesAndDeletedEntries() {
		UUID authUid = UUID.randomUUID();
		String email = "retro-" + authUid + "@example.com";
		MeResponse user = profileService.getOrCreate(authUid, email);
		long tripId = createTrip(user.id());
		jdbcTemplate.update("""
				insert into public.ledger_entries (user_id, trip_id, amount, category, note, occurred_on, confirmed)
				values (?, ?, 100, '餐饮', '午饭', current_date, true),
				       (?, ?, 50, '交通', '打车', current_date, true),
				       (?, ?, 999, '购物', '未确认', current_date, false)
				""", user.id(), tripId, user.id(), tripId, user.id(), tripId);
		jdbcTemplate.update("""
				insert into public.checklist_items (user_id, trip_id, category, name, quantity, checked)
				values (?, ?, '证件', '身份证', 1, true),
				       (?, ?, '电子', '充电器', 1, false),
				       (?, ?, '衣物', '外套', 1, true)
				""", user.id(), tripId, user.id(), tripId, user.id(), tripId);
		long entryId = jdbcTemplate.queryForObject("""
				insert into public.journal_entries (user_id, trip_id, content, occurred_at, location, type, elements)
				values (?, ?, '西湖边吃了一碗片儿川，味道很好', now(), '杭州', '美食', '{}'::jsonb)
				returning id
				""", Long.class, user.id(), tripId);
		jdbcTemplate.update("insert into public.journal_images (entry_id, image_url, sort_order) values (?, ?, 0)",
				entryId, "/api/uploads/a.png");
		jdbcTemplate.update("""
				insert into public.journal_entries (user_id, trip_id, content, occurred_at, location, type, elements)
				values (?, ?, '灵隐寺很安静', now(), '杭州', '景点', '{}'::jsonb)
				""", user.id(), tripId);

		RetroView generated = retroService.generate(authUid, email, tripId);
		assertTrue(generated.exists());
		assertTrue(generated.content().length() >= 300 && generated.content().length() <= 800);
		assertTrue(generated.content().contains("西湖边吃了一碗片儿川"));
		assertFalse(generated.content().contains("愿每一次记录都让旅行更有温度，也期待下一次重新出发。"));
		assertEquals(new BigDecimal("150.00"), new BigDecimal(generated.stats().get("ledgerTotal").toString()).setScale(2));
		assertEquals(2, generated.stats().get("ledgerCount"));
		assertEquals(3, generated.stats().get("checklistTotal"));
		assertEquals(2, generated.stats().get("checklistChecked"));
		assertEquals(2, generated.stats().get("journalCount"));
		assertFalse(generated.outdated());
		assertFalse(generated.selectedEntries().isEmpty());

		jdbcTemplate.update("""
				insert into public.ledger_entries (user_id, trip_id, amount, category, note, occurred_on, confirmed)
				values (?, ?, 20, '餐饮', '咖啡', current_date, true)
				""", user.id(), tripId);
		RetroView stale = retroService.get(authUid, tripId);
		assertTrue(stale.outdated());
		assertEquals(generated.content(), stale.content());
		RetroView refreshed = retroService.generate(authUid, email, tripId);
		assertFalse(refreshed.outdated());
		assertEquals(new BigDecimal("170.00"), new BigDecimal(refreshed.stats().get("ledgerTotal").toString()).setScale(2));

		jdbcTemplate.update("delete from public.journal_entries where id = ?", entryId);
		RetroView afterDelete = retroService.get(authUid, tripId);
		assertTrue(afterDelete.selectedEntries().stream().anyMatch(entry -> entry.entryId() == entryId
				&& entry.deleted() && entry.imageUrls().isEmpty()));
		UUID other = UUID.randomUUID();
		profileService.getOrCreate(other, "retro-other-" + other + "@example.com");
		assertThrows(TripNotFoundException.class, () -> retroService.get(other, tripId));
	}

	private long createTrip(long userId) {
		Long id = jdbcTemplate.queryForObject("""
				insert into public.trips (user_id, dedupe_key, title, destination, days, transport, content)
				values (?, ?, '测试行程', '杭州', 2, '步行', '{"dayPlans":[]}'::jsonb)
				returning id
				""", Long.class, userId, "retro-" + UUID.randomUUID());
		return id == null ? 0 : id;
	}
}

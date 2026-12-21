package com.aitravel.backend.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.aitravel.backend.me.MeResponse;
import com.aitravel.backend.me.ProfileService;
import com.aitravel.backend.travel.TripNotFoundException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class LedgerServiceTests {

	@Autowired
	private LedgerService ledgerService;

	@Autowired
	private ProfileService profileService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void parsesSentenceConfirmsPendingAndWarnsBudget() {
		UUID authUid = UUID.randomUUID();
		String email = "ledger-" + authUid + "@example.com";
		MeResponse user = profileService.getOrCreate(authUid, email);
		long tripId = createTrip(user.id());

		LedgerView parsed = ledgerService.parse(authUid, email, tripId, "午饭58，打车20");
		assertEquals(2, parsed.entries().size());
		assertEquals(new BigDecimal("78.00"), parsed.total());
		assertTrue(parsed.entries().stream().allMatch(LedgerEntryDto::confirmed));
		assertEquals("餐饮", parsed.byCategory().stream().filter(c -> c.category().equals("餐饮"))
				.findFirst().orElseThrow().category());
		assertEquals(new BigDecimal("58.00"), parsed.byCategory().stream()
				.filter(c -> c.category().equals("餐饮")).findFirst().orElseThrow().total());
		assertEquals(new BigDecimal("20.00"), parsed.byCategory().stream()
				.filter(c -> c.category().equals("交通")).findFirst().orElseThrow().total());

		LedgerView fuzzy = ledgerService.parse(authUid, email, tripId, "买点纪念品");
		LedgerEntryDto pending = fuzzy.entries().stream().filter(entry -> !entry.confirmed()).findFirst().orElseThrow();
		assertEquals(new BigDecimal("78.00"), fuzzy.total());
		ledgerService.confirm(authUid, email, pending.id(), new BigDecimal("30"));
		LedgerView confirmed = ledgerService.get(authUid, tripId);
		assertEquals(new BigDecimal("108.00"), confirmed.total());
		assertTrue(confirmed.entries().stream().allMatch(LedgerEntryDto::confirmed));

		assertNull(ledgerService.setBudget(authUid, tripId, new BigDecimal("150")).warning());
		assertEquals("80", ledgerService.setBudget(authUid, tripId, new BigDecimal("130")).warning());
		assertEquals("100", ledgerService.setBudget(authUid, tripId, new BigDecimal("100")).warning());

		UUID other = UUID.randomUUID();
		profileService.getOrCreate(other, "ledger-other-" + other + "@example.com");
		assertThrows(TripNotFoundException.class, () -> ledgerService.get(other, tripId));
	}

	@Test
	void addsManualEntryAndRejectsInvalidInput() {
		UUID authUid = UUID.randomUUID();
		String email = "ledger-manual-" + authUid + "@example.com";
		MeResponse user = profileService.getOrCreate(authUid, email);
		long tripId = createTrip(user.id());

		LedgerView view = ledgerService.add(authUid, email, tripId,
				new AddLedgerRequest(new BigDecimal("12.5"), "餐饮", "早餐", null));
		assertEquals(new BigDecimal("12.50"), view.total());
		assertThrows(IllegalArgumentException.class, () -> ledgerService.add(authUid, email, tripId,
				new AddLedgerRequest(BigDecimal.ZERO, "餐饮", "x", null)));
		assertThrows(IllegalArgumentException.class, () -> ledgerService.add(authUid, email, tripId,
				new AddLedgerRequest(BigDecimal.ONE, "不存在", "x", null)));
		assertThrows(IllegalArgumentException.class,
				() -> ledgerService.parse(authUid, email, tripId, "a1,b2,c3,d4,e5,f6,g7,h8,i9,j10,k11"));
		LocalDate customDate = LocalDate.of(2026, 12, 1);
		LedgerView dated = ledgerService.add(authUid, email, tripId,
				new AddLedgerRequest(new BigDecimal("8"), "餐饮", "早餐", customDate));
		assertTrue(dated.byDay().stream().anyMatch(day -> day.date().equals(customDate)));
	}

	@Test
	void parsesDatesQuantitiesAndScopesWrites() {
		UUID authUid = UUID.randomUUID();
		String email = "ledger-parse-" + authUid + "@example.com";
		MeResponse user = profileService.getOrCreate(authUid, email);

		long dateTrip = createTrip(user.id());
		LedgerEntryDto dated = ledgerService.parse(authUid, email, dateTrip, "12月20日午饭58").entries().get(0);
		assertEquals(new BigDecimal("58.00"), dated.amount());
		assertEquals("午饭", dated.note());
		assertEquals(LocalDate.of(LocalDate.now().getYear(), 12, 20), dated.occurredOn());
		assertTrue(dated.confirmed());

		long quantityTrip = createTrip(user.id());
		LedgerEntryDto quantity = ledgerService.parse(authUid, email, quantityTrip, "买了3杯奶茶30元").entries().get(0);
		assertEquals(new BigDecimal("30.00"), quantity.amount());
		assertEquals("买了3杯奶茶", quantity.note());
		assertEquals("餐饮", quantity.category());

		long peopleTrip = createTrip(user.id());
		LedgerEntryDto people = ledgerService.parse(authUid, email, peopleTrip, "2人打车20").entries().get(0);
		assertEquals(new BigDecimal("20.00"), people.amount());
		assertEquals("2人打车", people.note());

		long spaceTrip = createTrip(user.id());
		LedgerView spaced = ledgerService.parse(authUid, email, spaceTrip, "午饭58 打车20");
		assertEquals(2, spaced.entries().size());
		assertEquals(new BigDecimal("78.00"), spaced.total());

		long unitSpaceTrip = createTrip(user.id());
		LedgerView unitSpaced = ledgerService.parse(authUid, email, unitSpaceTrip, "午饭58元 打车20元");
		assertEquals(2, unitSpaced.entries().size());
		assertEquals(new BigDecimal("78.00"), unitSpaced.total());
		assertTrue(unitSpaced.entries().stream().allMatch(LedgerEntryDto::confirmed));

		long looseSpaceTrip = createTrip(user.id());
		LedgerView looseSpaced = ledgerService.parse(authUid, email, looseSpaceTrip, "午饭 58 打车 20");
		assertEquals(2, looseSpaced.entries().size());
		assertEquals(new BigDecimal("78.00"), looseSpaced.total());

		long dateTrailTrip = createTrip(user.id());
		LedgerView trailDate = ledgerService.parse(authUid, email, dateTrailTrip, "12月20日 午饭58 打车20");
		assertEquals(2, trailDate.entries().size());
		assertEquals(2, trailDate.entries().stream().filter(LedgerEntryDto::confirmed).count());
		assertTrue(trailDate.entries().stream().allMatch(entry -> entry.occurredOn().getMonthValue() == 12));

		long extraTrip = createTrip(user.id());
		assertEquals(1, ledgerService.parse(authUid, email, extraTrip, "午饭58 2人").entries().size());
		long trailingDateTrip = createTrip(user.id());
		assertEquals(1, ledgerService.parse(authUid, email, trailingDateTrip, "午饭58 12月20日").entries().size());
		long timedTrip = createTrip(user.id());
		LedgerView timed = ledgerService.parse(authUid, email, timedTrip, "门票60，排队1小时");
		assertEquals(new BigDecimal("60.00"), timed.total());
		assertEquals(1, timed.entries().stream().filter(LedgerEntryDto::confirmed).count());
		assertTrue(timed.entries().stream().anyMatch(entry -> entry.category().equals("门票") && entry.confirmed()));

		long bareTrip = createTrip(user.id());
		LedgerEntryDto bare = ledgerService.parse(authUid, email, bareTrip, "58元").entries().get(0);
		assertEquals("", bare.note());

		assertThrows(IllegalArgumentException.class,
				() -> ledgerService.parse(authUid, email, bareTrip, "12.345"));

		UUID other = UUID.randomUUID();
		String otherEmail = "ledger-other-" + other + "@example.com";
		MeResponse otherUser = profileService.getOrCreate(other, otherEmail);
		long otherTrip = createTrip(otherUser.id());
		long entryId = ledgerService.parse(other, otherEmail, otherTrip, "午饭58").entries().get(0).id();
		assertThrows(IllegalArgumentException.class,
				() -> ledgerService.confirm(authUid, email, entryId, new BigDecimal("10")));
		assertThrows(IllegalArgumentException.class, () -> ledgerService.delete(authUid, entryId));
		assertThrows(TripNotFoundException.class,
				() -> ledgerService.setBudget(authUid, otherTrip, new BigDecimal("100")));
	}

	private long createTrip(long userId) {
		Long id = jdbcTemplate.queryForObject("""
				insert into public.trips (user_id, dedupe_key, title, destination, days, transport, content)
				values (?, ?, '测试行程', '杭州', 2, '步行', '{"dayPlans":[]}'::jsonb)
				returning id
				""", Long.class, userId, "ledger-" + UUID.randomUUID());
		return id == null ? 0 : id;
	}
}

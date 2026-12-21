package com.aitravel.backend.checklist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.aitravel.backend.me.MeResponse;
import com.aitravel.backend.me.ProfileService;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class ChecklistServiceTests {

	@Autowired
	private ChecklistService checklistService;

	@Autowired
	private ProfileService profileService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void generatesChecksProgressAndMergesSameName() {
		UUID authUid = UUID.randomUUID();
		String email = "checklist-" + authUid + "@example.com";
		MeResponse user = profileService.getOrCreate(authUid, email);
		long tripId = createTrip(user.id());

		ChecklistView generated = checklistService.generate(authUid, email, tripId,
				new GenerateChecklistRequest("秋", List.of("徒步"), false));
		assertTrue(generated.total() > 10);
		assertEquals(List.of("证件", "衣物", "洗护", "电子", "药品", "其他").stream().sorted().toList(),
				generated.groups().stream().map(ChecklistGroupDto::category).sorted().toList());
		assertTrue(generated.groups().stream().flatMap(group -> group.items().stream())
				.anyMatch(item -> item.name().contains("身份证")));
		assertTrue(generated.groups().stream().flatMap(group -> group.items().stream())
				.anyMatch(item -> item.name().equals("徒步鞋")));

		ChecklistView added = checklistService.add(authUid, tripId,
				new AddChecklistRequest("其他", "雨伞", 2));
		ChecklistItemDto umbrella = added.groups().stream().filter(group -> group.category().equals("其他"))
				.flatMap(group -> group.items().stream()).filter(item -> item.name().equals("雨伞"))
				.findFirst().orElseThrow();
		assertEquals(3, umbrella.quantity());
		assertEquals(generated.total(), added.total());

		ChecklistView checked = checklistService.update(authUid, umbrella.id(),
				new UpdateChecklistRequest(true, null, null));
		assertEquals(1, checked.checked());
		assertEquals(new BigDecimal("100.0").multiply(BigDecimal.valueOf(checked.checked()))
				.divide(BigDecimal.valueOf(checked.total()), 1, java.math.RoundingMode.HALF_UP),
				checked.progress());

		ChecklistView deleted = checklistService.update(authUid, umbrella.id(), new UpdateChecklistRequest(false, "折叠伞", 1));
		assertTrue(deleted.groups().stream().flatMap(group -> group.items().stream())
				.anyMatch(item -> item.name().equals("折叠伞") && item.quantity() == 1));
		checklistService.delete(authUid, umbrella.id());
		assertEquals(generated.total() - 1, checklistService.get(authUid, tripId).total());
	}

	@Test
	void enforcesPerCategoryLimitAndIsolatesOwnership() {
		UUID authUid = UUID.randomUUID();
		String email = "checklist-limit-" + authUid + "@example.com";
		MeResponse user = profileService.getOrCreate(authUid, email);
		long tripId = createTrip(user.id());
		checklistService.generate(authUid, email, tripId, null);
		jdbcTemplate.update("delete from public.checklist_items where trip_id = ?", tripId);
		for (int i = 1; i <= 20; i++) {
			checklistService.add(authUid, tripId, new AddChecklistRequest("其他", "物品" + i, 1));
		}
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> checklistService.add(authUid, tripId, new AddChecklistRequest("其他", "物品21", 1)));
		assertTrue(error.getMessage().contains("20 项"));

		UUID other = UUID.randomUUID();
		profileService.getOrCreate(other, "checklist-other-" + other + "@example.com");
		assertThrows(com.aitravel.backend.travel.TripNotFoundException.class,
				() -> checklistService.get(other, tripId));

		ChecklistItemDto first = checklistService.get(authUid, tripId).groups().stream()
				.flatMap(group -> group.items().stream()).filter(item -> item.name().equals("物品1")).findFirst().orElseThrow();
		ChecklistView mergedEvenAtLimit = checklistService.add(authUid, tripId, new AddChecklistRequest("其他", "物品1", 2));
		assertEquals(3, mergedEvenAtLimit.groups().stream().flatMap(group -> group.items().stream())
				.filter(item -> item.id() == first.id()).findFirst().orElseThrow().quantity());
		assertThrows(IllegalArgumentException.class, () -> checklistService.update(other, first.id(),
				new UpdateChecklistRequest(true, null, null)));
		assertThrows(IllegalArgumentException.class, () -> checklistService.delete(other, first.id()));
	}

	@Test
	void enforcesTotalLimitAndSupportsDestinationPreserveEditAndCheckAll() {
		UUID authUid = UUID.randomUUID();
		String email = "checklist-total-" + authUid + "@example.com";
		MeResponse user = profileService.getOrCreate(authUid, email);
		long tripId = createTrip(user.id());
		ChecklistView generated = checklistService.generate(authUid, email, tripId, null);
		assertTrue(generated.groups().stream().flatMap(group -> group.items().stream())
				.anyMatch(item -> item.name().equals("杭州地图")));
		ChecklistView manual = checklistService.add(authUid, tripId, new AddChecklistRequest("其他", "折叠伞", 2));
		ChecklistItemDto idCard = manual.groups().stream().flatMap(group -> group.items().stream())
				.filter(item -> item.name().equals("身份证")).findFirst().orElseThrow();
		checklistService.update(authUid, idCard.id(), new UpdateChecklistRequest(true, null, null));
		ChecklistView regenerated = checklistService.generate(authUid, email, tripId,
				new GenerateChecklistRequest("冬", List.of("拍照"), true));
		assertTrue(regenerated.groups().stream().flatMap(group -> group.items().stream())
				.anyMatch(item -> item.name().equals("折叠伞")));
		assertTrue(regenerated.groups().stream().flatMap(group -> group.items().stream())
				.anyMatch(item -> item.name().equals("身份证") && item.checked()));
		ChecklistView allChecked = checklistService.checkAll(authUid, tripId, true);
		assertEquals(allChecked.total(), allChecked.checked());
		ChecklistView reset = checklistService.generate(authUid, email, tripId, null);
		assertTrue(reset.groups().stream().flatMap(group -> group.items().stream())
				.noneMatch(item -> item.name().equals("折叠伞")));
		assertEquals(0, reset.checked());

		jdbcTemplate.update("delete from public.checklist_items where trip_id = ?", tripId);
		for (int i = 0; i < 20; i++) {
			checklistService.add(authUid, tripId, new AddChecklistRequest("证件", "证件" + i, 1));
			checklistService.add(authUid, tripId, new AddChecklistRequest("衣物", "衣物" + i, 1));
			checklistService.add(authUid, tripId, new AddChecklistRequest("洗护", "洗护" + i, 1));
			checklistService.add(authUid, tripId, new AddChecklistRequest("电子", "电子" + i, 1));
		}
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> checklistService.add(authUid, tripId, new AddChecklistRequest("药品", "新药品", 1)));
		assertTrue(error.getMessage().contains("80 项"));
		ChecklistView capped = checklistService.generate(authUid, email, tripId,
				new GenerateChecklistRequest("冬", List.of("海边"), true));
		assertEquals(80, capped.total());
		assertTrue(capped.groups().stream().allMatch(group -> group.items().size() <= 20));
	}

	private long createTrip(long userId) {
		Long id = jdbcTemplate.queryForObject("""
				insert into public.trips (user_id, dedupe_key, title, destination, days, transport, content)
				values (?, ?, '测试行程', '杭州', 2, '步行', '{"dayPlans":[]}'::jsonb)
				returning id
				""", Long.class, userId, "checklist-" + UUID.randomUUID());
		return id == null ? 0 : id;
	}
}

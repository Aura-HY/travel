package com.aitravel.backend.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.aitravel.backend.me.MeResponse;
import com.aitravel.backend.me.ProfileService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class TripServiceTests {

	@Autowired
	private TripService tripService;

	@Autowired
	private ProfileService profileService;

	@Test
	void lifecycleTransitionsAreIdempotentAndOwnerScoped() {
		UUID owner = UUID.randomUUID();
		UUID other = UUID.randomUUID();
		String email = "trip-lifecycle-" + owner + "@example.com";
		profileService.getOrCreate(other, "other-" + other + "@example.com");
		TripDto trip = tripService.save(owner, email, request());
		assertEquals("planned", tripService.lifecycle(owner, trip.id()));
		assertThrows(TripNotFoundException.class, () -> tripService.lifecycle(other, trip.id(), "start"));
		assertThrows(IllegalArgumentException.class, () -> tripService.lifecycle(owner, trip.id(), "end"));
		assertEquals("active", tripService.lifecycle(owner, trip.id(), "start"));
		assertEquals("active", tripService.lifecycle(owner, trip.id(), "start"));
		assertEquals("ended", tripService.lifecycle(owner, trip.id(), "end"));
		assertEquals("ended", tripService.lifecycle(owner, trip.id(), "end"));
		assertThrows(IllegalArgumentException.class, () -> tripService.lifecycle(owner, trip.id(), "start"));
	}

	@Test
	void savesListsReadsAndDeletesTripIdempotently() {
		UUID authUid = UUID.randomUUID();
		MeResponse user = profileService.getOrCreate(authUid, "trip-" + authUid + "@example.com");
		TripSaveRequest request = request();

		TripDto first = tripService.save(authUid, "trip-" + authUid + "@example.com", request);
		assertEquals("杭州", first.destination());
		assertEquals(2, first.days());
		assertEquals(2, ((Number) first.plan().get("days")).intValue());
		assertEquals(1, first.sources().size());
		assertTrue(first.sources().get(0).available());

		TripDto again = tripService.save(authUid, "trip-" + authUid + "@example.com", request);
		assertEquals(first.id(), again.id(), "相同稿件重复保存应回到原记录");

		assertEquals(1, tripService.list(authUid).size());
		assertEquals(first.id(), tripService.list(authUid).get(0).id());

		tripService.delete(authUid, first.id());
		assertTrue(tripService.list(authUid).isEmpty());
		assertThrows(TripNotFoundException.class, () -> tripService.get(authUid, first.id()));
	}

	@Test
	void marksWithdrawnSourceAsUnavailableAndIsolatesByOwner() {
		UUID owner = UUID.randomUUID();
		UUID other = UUID.randomUUID();
		profileService.getOrCreate(owner, "trip-owner-" + owner + "@example.com");
		profileService.getOrCreate(other, "trip-other-" + other + "@example.com");

		TripSaveRequest request = new TripSaveRequest("杭州", 1, "步行", null, List.of("核验提示"),
				List.of(new TripSaveRequest.DayPlanInput(1, List.of(
						new TripSaveRequest.ItemInput("西湖", "散步", 1L)))),
				List.of(new TripSaveRequest.SourceInput(1L, "西湖清晨", "杭州"),
						new TripSaveRequest.SourceInput(999999L, "已撤回", "杭州")));
		TripDto saved = tripService.save(owner, "trip-owner-" + owner + "@example.com", request);
		assertEquals(2, saved.sources().size());
		assertTrue(saved.sources().get(0).available());
		assertFalse(saved.sources().get(1).available());
		assertThrows(TripNotFoundException.class, () -> tripService.get(other, saved.id()));
		assertTrue(tripService.list(other).isEmpty());
		assertThrows(TripNotFoundException.class, () -> tripService.delete(other, saved.id()));
		assertEquals(saved.id(), tripService.get(owner, saved.id()).id());
	}

	@Test
	void keepsLongSourceTitleAndRejectsTooManyTips() {
		UUID authUid = UUID.randomUUID();
		String email = "trip-long-" + authUid + "@example.com";
		profileService.getOrCreate(authUid, email);
		String longTitle = "西湖".repeat(40);
		TripSaveRequest request = new TripSaveRequest("杭州", 1, "步行", null, List.of("核验提示"),
				List.of(new TripSaveRequest.DayPlanInput(1, List.of(
						new TripSaveRequest.ItemInput("西湖", "散步", 1L)))),
				List.of(new TripSaveRequest.SourceInput(1L, longTitle, "杭州")));
		TripDto saved = tripService.save(authUid, email, request);
		assertEquals(longTitle, saved.sources().get(0).title());

		TripSaveRequest tooManyTips = new TripSaveRequest("杭州", 1, "步行", null,
				List.of("1", "2", "3", "4", "5", "6"),
				request.dayPlans(), List.of());
		assertThrows(IllegalArgumentException.class, () -> tripService.save(authUid, email, tooManyTips));
	}

	@Test
	void rejectsInvalidPlan() {
		UUID authUid = UUID.randomUUID();
		profileService.getOrCreate(authUid, "trip-invalid-" + authUid + "@example.com");
		String email = "trip-invalid-" + authUid + "@example.com";

		assertThrows(IllegalArgumentException.class, () -> tripService.save(authUid, email,
				new TripSaveRequest("", 2, "步行", null, List.of(), dayPlans(), sources())));
		assertThrows(IllegalArgumentException.class, () -> tripService.save(authUid, email,
				new TripSaveRequest("杭州", 8, "步行", null, List.of(), dayPlans(), sources())));
		assertThrows(IllegalArgumentException.class, () -> tripService.save(authUid, email,
				new TripSaveRequest("杭州", 2, "步行", null, List.of(),
						List.of(new TripSaveRequest.DayPlanInput(1, List.of(
								new TripSaveRequest.ItemInput("西湖", "", null)))),
						sources())));
	}

	private static TripSaveRequest request() {
		return new TripSaveRequest("杭州", 2, "步行和公共交通", null, List.of("出发前核验开放时间与票价。"),
				List.of(
						new TripSaveRequest.DayPlanInput(1, List.of(
								new TripSaveRequest.ItemInput("西湖清晨", "从断桥走到苏堤", 1L),
								new TripSaveRequest.ItemInput("午后休息", "找家咖啡店", null))),
						new TripSaveRequest.DayPlanInput(2, List.of(
								new TripSaveRequest.ItemInput("龙井茶山", "轻徒步", null)))),
				List.of(new TripSaveRequest.SourceInput(1L, "西湖清晨，从断桥走到苏堤", "杭州")));
	}

	private static List<TripSaveRequest.DayPlanInput> dayPlans() {
		return List.of(new TripSaveRequest.DayPlanInput(1, List.of(
				new TripSaveRequest.ItemInput("西湖", "", null))));
	}

	private static List<TripSaveRequest.SourceInput> sources() {
		return List.of();
	}
}

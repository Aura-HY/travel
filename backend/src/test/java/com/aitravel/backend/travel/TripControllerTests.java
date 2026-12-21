package com.aitravel.backend.travel;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class TripControllerTests {

	private static final String TOKEN = "trip-test-token";
	private static final UUID AUTH_UID = UUID.fromString("66666666-6666-4666-8666-666666666666");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private TripService tripService;

	@MockitoBean
	private JwtDecoder jwtDecoder;

	@Test
	void requiresAuthentication() throws Exception {
		mockMvc.perform(get("/api/trips")).andExpect(status().isUnauthorized());
	}

	@Test
	void savesListsAndDeletes() throws Exception {
		mockValidToken();
		TripDto trip = new TripDto(1L, "杭州 2 天行程", "杭州", 2, "步行和公共交通",
				Map.of("destination", "杭州", "days", 2, "transport", "步行和公共交通"),
				List.of(), Instant.now(), Instant.now());
		when(tripService.save(any(UUID.class), anyString(), any())).thenReturn(trip);
		when(tripService.list(any(UUID.class))).thenReturn(List.of(
				new TripSummaryDto(1L, "杭州 2 天行程", "杭州", 2, "步行和公共交通", Instant.now(), 1)));

		mockMvc.perform(post("/api/trips")
				.header("Authorization", "Bearer " + TOKEN)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"destination\":\"杭州\",\"days\":2,\"transport\":\"步行和公共交通\","
						+ "\"dayPlans\":[{\"day\":1,\"items\":[{\"title\":\"西湖\",\"detail\":\"\",\"noteId\":null}]},"
						+ "{\"day\":2,\"items\":[{\"title\":\"龙井\",\"detail\":\"\",\"noteId\":null}]}],\"sources\":[]}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(1))
			.andExpect(jsonPath("$.destination").value("杭州"));

		mockMvc.perform(get("/api/trips").header("Authorization", "Bearer " + TOKEN))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].id").value(1));

		mockMvc.perform(delete("/api/trips/1").header("Authorization", "Bearer " + TOKEN))
			.andExpect(status().isNoContent());
	}

	@Test
	void mapsNotFoundAndValidationErrors() throws Exception {
		mockValidToken();
		when(tripService.get(any(UUID.class), anyLong()))
			.thenThrow(new TripNotFoundException("行程不存在或已删除"));
		when(tripService.save(any(UUID.class), anyString(), any()))
			.thenThrow(new IllegalArgumentException("行程天数需为 1–7 天"));

		mockMvc.perform(get("/api/trips/99").header("Authorization", "Bearer " + TOKEN))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));

		mockMvc.perform(post("/api/trips")
				.header("Authorization", "Bearer " + TOKEN)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"destination\":\"杭州\",\"days\":9,\"transport\":\"步行\",\"dayPlans\":[],\"sources\":[]}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("BAD_REQUEST"));
	}

	private void mockValidToken() {
		Jwt jwt = Jwt.withTokenValue(TOKEN)
			.header("alg", "ES256")
			.subject(AUTH_UID.toString())
			.claim("email", "trip@example.com")
			.claim("aud", "authenticated")
			.issuedAt(Instant.now().minusSeconds(60))
			.expiresAt(Instant.now().plusSeconds(3600))
			.build();
		when(jwtDecoder.decode(anyString())).thenReturn(jwt);
	}
}

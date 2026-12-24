package com.aitravel.backend.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class MapRequestSizeFilterTests {
	@Test
	void rejectsOversizeMapRequestsBeforeParsing() throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/travel/map");
		request.setContent(new byte[32 * 1024 + 1]);
		MockHttpServletResponse response = new MockHttpServletResponse();
		new MapRequestSizeFilter().doFilter(request, response, new MockFilterChain());
		assertEquals(413, response.getStatus());
	}
}

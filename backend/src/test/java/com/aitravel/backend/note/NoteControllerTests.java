package com.aitravel.backend.note;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 发现页公开查询测试：依赖本地 fixture（6 篇笔记、3 个作者、杭州/苏州/泉州）。
 */
@SpringBootTest
@AutoConfigureMockMvc
class NoteControllerTests {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void privateJournalImagesRequireAuthentication() throws Exception {
		mockMvc.perform(get("/api/journal/images/example.png")).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/journal/images")).andExpect(status().isUnauthorized());
	}

	@Test
	void returnsFixtureNotes() throws Exception {
		mockMvc.perform(get("/api/notes"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(6))
			.andExpect(jsonPath("$.hasMore").value(false))
			.andExpect(jsonPath("$.items[0].title").isNotEmpty())
			.andExpect(jsonPath("$.items[0].authorNickname").isNotEmpty())
			.andExpect(jsonPath("$.items[0].tags").isArray())
			.andExpect(jsonPath("$.items[0].coverImageUrl").isNotEmpty());
	}

	@Test
	void filtersByLocationAndIgnoresEmptyKeyword() throws Exception {
		mockMvc.perform(get("/api/notes").param("city", "杭州").param("keyword", "   "))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(3))
			.andExpect(jsonPath("$.items[0].city").value("杭州"))
			.andExpect(jsonPath("$.hasMore").value(false));
	}

	@Test
	void searchesByTitleBodyLocationOrTag() throws Exception {
		mockMvc.perform(get("/api/notes").param("keyword", "西湖"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items[0].title").value(org.hamcrest.Matchers.containsString("西湖")));
	}

	@Test
	void returnsEmptyPageForNoMatch() throws Exception {
		mockMvc.perform(get("/api/notes").param("keyword", "绝对不存在的关键词xyz"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(0))
			.andExpect(jsonPath("$.hasMore").value(false));
	}

	@Test
	void rejectsKeywordLongerThanFiftyCharacters() throws Exception {
		String keyword = "词".repeat(51);
		mockMvc.perform(get("/api/notes").param("keyword", keyword))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("BAD_REQUEST"));
	}

	@Test
	void returnsLocationsForDynamicFilter() throws Exception {
		mockMvc.perform(get("/api/notes/locations"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].location").value("杭州"))
			.andExpect(jsonPath("$[0].count").value(3));
	}

	@Test
	void returnsNoteDetailWithImagesAndAuthor() throws Exception {
		mockMvc.perform(get("/api/notes/1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(1))
			.andExpect(jsonPath("$.title").value(org.hamcrest.Matchers.containsString("西湖")))
			.andExpect(jsonPath("$.body").isNotEmpty())
			.andExpect(jsonPath("$.images").isArray())
			.andExpect(jsonPath("$.images.length()").value(1))
			.andExpect(jsonPath("$.authorNickname").isNotEmpty());
	}

	@Test
	void returnsNotFoundForMissingOrWithdrawnNote() throws Exception {
		mockMvc.perform(get("/api/notes/999999"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("NOTE_NOT_FOUND"));
	}
}

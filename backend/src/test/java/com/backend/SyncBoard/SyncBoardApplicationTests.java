package com.backend.SyncBoard;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@org.springframework.test.context.ActiveProfiles("test")
@AutoConfigureMockMvc
class SyncBoardApplicationTests {
	@Autowired
	private MockMvc mockMvc;

	@Test
	void contextLoads() {
	}

	@Test
	void protectedBoardEndpointReturnsUnauthorizedForMissingOrInvalidToken() throws Exception {
		String activityUrl = "/api/boards/7645d3cd-287c-40c8-9e00-a86049b9f7e6/activity";
		mockMvc.perform(get(activityUrl)).andExpect(status().isUnauthorized());
		mockMvc.perform(get(activityUrl).header("Authorization", "Bearer invalid-token"))
				.andExpect(status().isUnauthorized());
	}

}

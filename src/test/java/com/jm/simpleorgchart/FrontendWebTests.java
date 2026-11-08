package com.jm.simpleorgchart;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.DispatcherType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;


@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class FrontendWebTests extends PostgresIntegrationTest {

	private static final String FRONTEND_TITLE = "<title>Simple Org Chart</title>";

	@Autowired
	private MockMvc mockMvc;

	@Test
	void servesFrontendEntryPointAtRoot() throws Exception {
		mockMvc.perform(get("/").accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk())
				.andExpect(forwardedUrl("index.html"));

		assertPackagedEntryDocument();
	}

	@Test
	void forwardsNestedClientRouteWithQueryToFrontendEntryPoint() throws Exception {
		mockMvc.perform(get("/future/people")
				.queryParam("view", "compact").accept(MediaType.TEXT_HTML))
				.andExpect(status().is3xxRedirection())
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl(
						"/oauth2/authorization/simple-org-chart"));
	}

	@Test
	void preservesBackendNotFoundForApiRoute() throws Exception {
		mockMvc.perform(get("/api/missing").accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(content().string(not(containsString(FRONTEND_TITLE))));
	}

	@Test
	void preservesNotFoundForMissingAsset() throws Exception {
		mockMvc.perform(get("/assets/missing.js"))
				.andExpect(status().isNotFound())
				.andExpect(content().string(not(containsString(FRONTEND_TITLE))));
	}

	private void assertPackagedEntryDocument() throws Exception {
		mockMvc.perform(get("/index.html").with(request -> {
			request.setDispatcherType(DispatcherType.FORWARD);
			return request;
		}).accept(MediaType.TEXT_HTML))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
				.andExpect(content().string(containsString(FRONTEND_TITLE)))
				.andExpect(content().string(containsString("href=\"/favicon.svg\"")))
				.andExpect(content().string(containsString("src=\"/app-config.js\"")));
	}

}

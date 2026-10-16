package com.jm.simpleorgchart.hello;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.jm.simpleorgchart.PostgresIntegrationTest;

@SpringBootTest
@AutoConfigureMockMvc
class HelloControllerTests extends PostgresIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void getHelloReturnsExpectedJson() throws Exception {
		mockMvc.perform(get("/api/hello"))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.*", hasSize(1)))
				.andExpect(jsonPath("$.message").value("Hello, World!"));
	}

	@Test
	void getHelloSupportsJsonAcceptHeader() throws Exception {
		mockMvc.perform(get("/api/hello").accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
	}

	@Test
	void getHelloRejectsXmlAcceptHeader() throws Exception {
		mockMvc.perform(get("/api/hello").accept(MediaType.APPLICATION_XML))
				.andExpect(status().isNotAcceptable());
	}

	@Test
	void postHelloIsNotAllowed() throws Exception {
		mockMvc.perform(post("/api/hello"))
				.andExpect(status().isMethodNotAllowed());
	}

	@Test
	void unknownApiRouteIsNotFound() throws Exception {
		mockMvc.perform(get("/api/unknown"))
				.andExpect(status().isNotFound());
	}
}

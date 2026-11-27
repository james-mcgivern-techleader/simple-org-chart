package com.jm.simpleorgchart.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springdoc.webmvc.api.OpenApiWebMvcResource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.servlet.MockMvc;

import com.jm.simpleorgchart.PostgresIntegrationTest;

@SpringBootTest
@AutoConfigureMockMvc
class OpenApiDisabledByDefaultTests extends PostgresIntegrationTest {

	@Autowired
	private ApplicationContext applicationContext;

	@Autowired
	private MockMvc mockMvc;

	@Test
	void leavesThePermittedOpenApiRouteUnavailableWithoutTheOpenApiProfile() throws Exception {
		assertThat(applicationContext.getBeansOfType(BrowserOpenApiConfiguration.class)).isEmpty();
		assertThat(applicationContext.getBeansOfType(OpenApiWebMvcResource.class)).isEmpty();
		mockMvc.perform(get("/v3/api-docs"))
				.andExpect(status().isNotFound());
	}
}

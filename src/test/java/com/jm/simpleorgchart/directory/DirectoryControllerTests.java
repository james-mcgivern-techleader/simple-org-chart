package com.jm.simpleorgchart.directory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class DirectoryControllerTests {
	@Test void unexpectedStorageFailureReturnsOnlySafeBoundedError() throws Exception {
		var service = mock(DirectoryService.class);
		when(service.search(any())).thenThrow(new IllegalStateException("secret-person@example.test hidden-value"));
		var mvc = MockMvcBuilders.standaloneSetup(new DirectoryController(service, mock(com.jm.simpleorgchart.personprofile.ProfilePhotoService.class)))
			.setControllerAdvice(new DirectoryApiExceptionHandler()).build();
		String body = mvc.perform(get("/api/directory/people"))
			.andExpect(status().isServiceUnavailable())
			.andExpect(jsonPath("$.code").value("DIRECTORY_UNAVAILABLE"))
			.andReturn().getResponse().getContentAsString();
		assertThat(body).doesNotContain("secret-person", "hidden-value", "IllegalStateException");
	}
}

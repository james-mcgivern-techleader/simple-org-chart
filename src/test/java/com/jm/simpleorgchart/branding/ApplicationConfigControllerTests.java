package com.jm.simpleorgchart.branding;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import tools.jackson.databind.json.JsonMapper;

class ApplicationConfigControllerTests {

	@Test
	void servesSafelyEncodedImmutableBootstrapThatAppliesBrowserBranding() throws Exception {
		ApplicationBrandingProperties properties = new ApplicationBrandingProperties(
				"James's \"Org\"\nCafé", "/branding/logo.svg", "/branding/favicon.svg");
		ApplicationConfigController controller = new ApplicationConfigController(
				properties, JsonMapper.builder().build());

		ResponseEntity<String> response = controller.getApplicationConfig();

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(response.getHeaders().getContentType())
				.isEqualTo(MediaType.parseMediaType("application/javascript"));
		assertThat(response.getHeaders().getCacheControl()).isEqualTo(CacheControl.noStore().getHeaderValue());
		assertThat(response.getBody())
				.contains("\"title\":\"James's \\\"Org\\\"\\nCafé\"")
				.contains("Object.freeze(config.branding)")
				.contains("window.__APP_CONFIG__ = Object.freeze(config)")
				.contains("document.title = config.branding.title")
				.contains("document.querySelector('link[rel~=\"icon\"]')")
				.contains("favicon.href = config.branding.faviconUrl")
				.doesNotContain("James's \"Org\"\nCafé");
	}
}

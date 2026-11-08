package com.jm.simpleorgchart.branding;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@RestController
public class ApplicationConfigController {

	private static final MediaType JAVASCRIPT = MediaType.parseMediaType("application/javascript");

	private final ApplicationBrandingProperties properties;
	private final JsonMapper jsonMapper;

	public ApplicationConfigController(ApplicationBrandingProperties properties, JsonMapper jsonMapper) {
		this.properties = properties;
		this.jsonMapper = jsonMapper;
	}

	@GetMapping(value = "/app-config.js", produces = "application/javascript")
	public ResponseEntity<String> getApplicationConfig() throws JacksonException {
		String json = jsonMapper.writeValueAsString(BrowserApplicationConfig.from(properties));
		String script = """
				(() => {
				  const config = %s;
				  Object.freeze(config.branding);
				  window.__APP_CONFIG__ = Object.freeze(config);
				  document.title = config.branding.title;
				  if (config.branding.faviconUrl.trim()) {
				    let favicon = document.querySelector('link[rel~="icon"]');
				    if (!favicon) {
				      favicon = document.createElement('link');
				      favicon.rel = 'icon';
				      document.head.appendChild(favicon);
				    }
				    favicon.href = config.branding.faviconUrl;
				  }
				})();
				""".formatted(json);
		return ResponseEntity.ok()
				.cacheControl(CacheControl.noStore())
				.contentType(JAVASCRIPT)
				.body(script);
	}
}

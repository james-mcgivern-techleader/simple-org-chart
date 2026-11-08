package com.jm.simpleorgchart.branding;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.branding")
public record ApplicationBrandingProperties(
		@DefaultValue("Simple Org Chart") String title,
		@DefaultValue("") String iconUrl,
		@DefaultValue("/favicon.svg") String faviconUrl) {
}

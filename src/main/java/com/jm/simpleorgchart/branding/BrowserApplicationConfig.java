package com.jm.simpleorgchart.branding;

public record BrowserApplicationConfig(Branding branding) {

	static BrowserApplicationConfig from(ApplicationBrandingProperties properties) {
		return new BrowserApplicationConfig(new Branding(
				properties.title(), properties.iconUrl(), properties.faviconUrl()));
	}

	public record Branding(String title, String iconUrl, String faviconUrl) {
	}
}

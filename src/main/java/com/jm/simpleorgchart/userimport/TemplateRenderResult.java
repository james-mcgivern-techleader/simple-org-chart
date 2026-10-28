package com.jm.simpleorgchart.userimport;

sealed interface TemplateRenderResult permits TemplateRenderResult.Rendered, TemplateRenderResult.TooLong {

	record Rendered(String value) implements TemplateRenderResult {
	}

	record TooLong() implements TemplateRenderResult {
	}
}

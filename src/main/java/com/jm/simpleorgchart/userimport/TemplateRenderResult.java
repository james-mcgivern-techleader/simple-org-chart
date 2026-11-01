package com.jm.simpleorgchart.userimport;

import java.util.Objects;

sealed interface TemplateRenderResult permits TemplateRenderResult.Rendered, TemplateRenderResult.TooLong,
		TemplateRenderResult.Invalid {

	record Rendered(String value) implements TemplateRenderResult {

		public Rendered {
			Objects.requireNonNull(value, "Rendered value is required");
		}
	}

	record TooLong() implements TemplateRenderResult {
	}

	record Invalid(UserImportIssueCode code) implements TemplateRenderResult {

		public Invalid {
			Objects.requireNonNull(code, "Issue code is required");
		}
	}
}

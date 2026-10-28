package com.jm.simpleorgchart.userimport;

import java.util.List;

final class CompiledImportTemplate {

	private final List<TemplateToken> tokens;

	CompiledImportTemplate(List<TemplateToken> tokens) {
		this.tokens = List.copyOf(tokens);
	}

	TemplateRenderResult render(CsvImportRow row, RenderedFieldPolicy policy) {
		BoundedRenderer renderer = new BoundedRenderer(policy);
		for (TemplateToken token : tokens) {
			if (token instanceof LiteralToken literal) {
				if (!renderer.append(literal.value())) {
					return new TemplateRenderResult.TooLong();
				}
			} else {
				ColumnToken column = (ColumnToken) token;
				if (!renderer.append(row.values().get(column.index()))) {
					return new TemplateRenderResult.TooLong();
				}
			}
		}
		return new TemplateRenderResult.Rendered(renderer.finish());
	}

	sealed interface TemplateToken permits LiteralToken, ColumnToken {
	}

	record LiteralToken(String value) implements TemplateToken {
	}

	record ColumnToken(int index) implements TemplateToken {
	}

	private static final class BoundedRenderer {

		private final RenderedFieldPolicy policy;
		private final StringBuilder rendered = new StringBuilder();
		private final StringBuilder pendingWhitespace = new StringBuilder();
		private boolean pendingWhitespaceExceedsLimit;
		private boolean sawContent;

		private BoundedRenderer(RenderedFieldPolicy policy) {
			this.policy = policy;
		}

		private boolean append(String source) {
			for (int offset = 0; offset < source.length();) {
				int codePoint = source.codePointAt(offset);
				offset += Character.charCount(codePoint);
				if (policy.outerWhitespace().test(codePoint)) {
					if (sawContent && !appendPending(codePoint)) {
						return false;
					}
					continue;
				}
				if (!flushPendingWhitespace() || !appendCodePoint(rendered, codePoint)) {
					return false;
				}
				sawContent = true;
			}
			return true;
		}

		private boolean appendPending(int codePoint) {
			if (pendingWhitespaceExceedsLimit) {
				return true;
			}
			int width = Character.charCount(codePoint);
			long bufferedCodeUnits = (long) rendered.length() + pendingWhitespace.length() + width;
			if (bufferedCodeUnits > (long) policy.maximumCodeUnits() + 1) {
				pendingWhitespaceExceedsLimit = true;
				return true;
			}
			pendingWhitespace.appendCodePoint(codePoint);
			return true;
		}

		private boolean flushPendingWhitespace() {
			if (pendingWhitespaceExceedsLimit) {
				return false;
			}
			if ((long) rendered.length() + pendingWhitespace.length() > policy.maximumCodeUnits()) {
				return false;
			}
			rendered.append(pendingWhitespace);
			pendingWhitespace.setLength(0);
			return true;
		}

		private boolean appendCodePoint(StringBuilder target, int codePoint) {
			if (target.length() + Character.charCount(codePoint) > policy.maximumCodeUnits()) {
				return false;
			}
			target.appendCodePoint(codePoint);
			return true;
		}

		private String finish() {
			return rendered.toString();
		}
	}
}

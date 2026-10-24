package com.jm.simpleorgchart.orgchart.image;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/** Adds fixed presentation to the UTF-8 SVG document already validated by GraphvizRenderer. */
@Component
public final class OrgChartSvgDecorator {
	private static final String SHADOW_STYLE = "<style type=\"text/css\">.employee-card { filter: drop-shadow(0 0 6.75px rgba(23, 33, 59, 0.14)); }</style>";
	private static final int STYLE_BYTES = SHADOW_STYLE.getBytes(StandardCharsets.UTF_8).length;
	// Anchor at the document start and skip XML preamble, rather than matching a tag inside a comment.
	private static final Pattern SVG_OPENING = Pattern.compile(
			"\\A\\x{FEFF}?(?:\\s+|<\\?.*?\\?>|<!--.*?-->|<!DOCTYPE(?:\"[^\"]*\"|'[^']*'|[^'\">\\[]|\\[.*?\\])*>)*"
			+ "<svg(?=\\s|/?>)(?:\"[^\"]*\"|'[^']*'|[^'\">])*>", Pattern.DOTALL);
	private final int maxSvgBytes;

	public OrgChartSvgDecorator(OrgChartImageProperties properties) {
		maxSvgBytes = properties.maxSvgBytes();
	}

	public byte[] decorate(byte[] svg) {
		if ((long) svg.length + STYLE_BYTES > maxSvgBytes) throw unavailable();
		String document = new String(svg, StandardCharsets.UTF_8);
		var opening = SVG_OPENING.matcher(document);
		if (!opening.find()) throw unavailable();
		int end = opening.end();
		String decorated;
		if (document.charAt(end - 2) == '/') {
			decorated = document.substring(0, end - 2) + ">" + SHADOW_STYLE + "</svg>" + document.substring(end);
		} else {
			decorated = document.substring(0, end) + SHADOW_STYLE + document.substring(end);
		}
		byte[] result = decorated.getBytes(StandardCharsets.UTF_8);
		if (result.length > maxSvgBytes) throw unavailable();
		return result;
	}

	private static OrgChartRenderException unavailable() {
		return new OrgChartRenderException(OrgChartRenderException.Reason.UNAVAILABLE);
	}
}

package com.jm.simpleorgchart.orgchart.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.jm.simpleorgchart.orgchart.InvalidOrgChartException;
import com.jm.simpleorgchart.orgchart.OrgChartService;

@ExtendWith(OutputCaptureExtension.class)
@org.junit.jupiter.api.parallel.Isolated("captures process-wide logging")
class OrgChartImageServiceTests {
	private static final String STYLE = "<style type=\"text/css\">.employee-card { filter: drop-shadow(0 0 6.75px rgba(23, 33, 59, 0.14)); }</style>";
	private static final String SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\"><g class=\"employee-card\"><text>Élodie</text></g></svg>";
	private static final String DECORATED = "<svg xmlns=\"http://www.w3.org/2000/svg\">" + STYLE + "<g class=\"employee-card\"><text>Élodie</text></g></svg>";

	@Test
	void insertsExactlyOneFixedStyleInsideTheSvgAndPreservesItsContent() {
		assertThat(new OrgChartSvgDecorator(properties(16777216)).decorate(bytes(SVG))).isEqualTo(bytes(DECORATED));
	}

	@Test
	void skipsGraphvizPreambleAndCommentedTagsAndHandlesQuotedGreaterThanInRootAttributes() {
		String preamble = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
				+ "<!DOCTYPE svg PUBLIC \"-//W3C//DTD SVG 1.1//EN\" \"http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd\">\n"
				+ "<!-- ignored <svg> -->\n";
		String opening = "<svg data-note=\"a > b\" xmlns=\"http://www.w3.org/2000/svg\">";
		assertThat(new OrgChartSvgDecorator(properties(16777216)).decorate(bytes(preamble + opening + "<g/></svg>")))
				.isEqualTo(bytes(preamble + opening + STYLE + "<g/></svg>"));
	}

	@Test
	void expandsAValidatedSelfClosingSvgToContainTheStyle() {
		assertThat(new OrgChartSvgDecorator(properties(16777216)).decorate(bytes("<svg/>")))
				.isEqualTo(bytes("<svg>" + STYLE + "</svg>"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "<html/>", "<!-- <svg> -->", "<svgish/>", "<html><svg/></html>", "<svg", "<SVG/>"})
	void rejectsMissingSvgOpeningTag(String input) {
		assertThatThrownBy(() -> new OrgChartSvgDecorator(properties(16777216)).decorate(bytes(input)))
				.isInstanceOfSatisfying(OrgChartRenderException.class,
						error -> assertThat(error.reason()).isEqualTo(OrgChartRenderException.Reason.UNAVAILABLE));
	}

	@Test
	void allowsTheExactConfiguredFinalByteLimitIncludingMultibyteText() {
		assertThat(new OrgChartSvgDecorator(properties(bytes(DECORATED).length)).decorate(bytes(SVG)))
				.isEqualTo(bytes(DECORATED));
	}

	@Test
	void rejectsDecorationOneByteOverTheConfiguredLimit() {
		assertThatThrownBy(() -> new OrgChartSvgDecorator(properties(bytes(DECORATED).length - 1)).decorate(bytes(SVG)))
				.isInstanceOfSatisfying(OrgChartRenderException.class,
						error -> assertThat(error.reason()).isEqualTo(OrgChartRenderException.Reason.UNAVAILABLE));
	}

	@Test
	void rejectsAnUndecoratedSvgJustBelow16MiBWhenTheFixedRuleExceedsTheFinalBound() {
		byte[] svg = bytes("<svg>" + " ".repeat(16777204) + "</svg>");
		assertThat(svg).hasSize(16777215);
		assertThatThrownBy(() -> new OrgChartSvgDecorator(properties(16777216)).decorate(svg))
				.isInstanceOf(OrgChartRenderException.class);
	}

	@Test
	void passesExactUtf8DotToTheRendererAndReturnsDecoratedBytesWithoutLoggingCardData(CapturedOutput output) {
		OrgChartService source = source();
		var renderer = new RecordingRenderer();
		var service = new OrgChartImageService(source, new OrgChartDotBuilder(), renderer, new OrgChartSvgDecorator(properties(16777216)));
		assertThat(service.renderSvg()).isEqualTo(bytes(DECORATED));
		// This literal is hand-derived, independent of the builder and its formatting helpers.
		String expected = """
				digraph org_chart {
				  graph [rankdir=TB, dpi=72, outputorder=edgesfirst, splines=polyline, ordering=out, nodesep=0.520833, ranksep=0.729167, pad=0.25];
				  node [shape=plain, fontname="DejaVu Sans"];
				  edge [arrowhead=none, color="#98a2b8", penwidth=1.125];
				  org_root [shape=point, width=0, height=0, label="", style=invis];
				  org_root -> position_00000000000000000000000000000001 [style=invis];
				  position_00000000000000000000000000000001 [class="employee-card", label=<<FONT COLOR="#000000"><TABLE WIDTH="195" HEIGHT="129" FIXEDSIZE="TRUE" STYLE="ROUNDED" BORDER="1" COLOR="#c5d0f3" CELLBORDER="0" CELLSPACING="0" CELLPADDING="12" BGCOLOR="#ffffff"><TR><TD><TABLE BORDER="0" CELLBORDER="0" CELLSPACING="0" CELLPADDING="0"><TR><TD HEIGHT="21" ALIGN="LEFT"><FONT POINT-SIZE="12"><B>◆ Élodie ◆</B></FONT></TD></TR><TR><TD HEIGHT="21"> </TD></TR><TR><TD HEIGHT="21" ALIGN="LEFT"><FONT POINT-SIZE="9">person@example.com</FONT></TD></TR><TR><TD HEIGHT="21" ALIGN="RIGHT"><FONT POINT-SIZE="9">Private Supplier</FONT></TD></TR><TR><TD HEIGHT="19"> </TD></TR></TABLE></TD></TR></TABLE></FONT>>];
				}
				""";
		assertThat(renderer.input).isEqualTo(bytes(expected));
		assertThat(renderer.calls).isEqualTo(1);
		assertThat(output.getOut()).contains("Org chart image category=COMPLETED", "elapsedMs=", "dotBytes=" + bytes(expected).length,
				"svgBytes=" + bytes(DECORATED).length).doesNotContain("Élodie", "person@example.com", "Private Supplier", "digraph", "position_");
	}

	@ParameterizedTest
	@EnumSource(OrgChartRenderException.Reason.class)
	void propagatesRendererFailuresWithoutFallbackOrPartialOutput(OrgChartRenderException.Reason reason, CapturedOutput output) {
		var renderer = new RecordingRenderer();
		renderer.failure = new OrgChartRenderException(reason);
		var service = new OrgChartImageService(source(), new OrgChartDotBuilder(), renderer, new OrgChartSvgDecorator(properties(16777216)));
		assertThatThrownBy(service::renderSvg).isSameAs(renderer.failure);
		assertThat(renderer.calls).isEqualTo(1);
		assertThat(output.getOut()).doesNotContain("category=COMPLETED", "Élodie", "person@example.com", "Private Supplier");
	}

	@Test
	void propagatesDecoratorOverflowWithoutReturningTheUndecoratedImage() {
		var renderer = new RecordingRenderer();
		var service = new OrgChartImageService(source(), new OrgChartDotBuilder(), renderer, new OrgChartSvgDecorator(properties(bytes(SVG).length)));
		assertThatThrownBy(service::renderSvg).isInstanceOf(OrgChartRenderException.class);
		assertThat(renderer.calls).isEqualTo(1);
	}

	@Test
	void propagatesDomainFailureWithoutInvokingTheRenderer() {
		OrgChartService source = mock(OrgChartService.class);
		var failure = new InvalidOrgChartException("Invalid hierarchy");
		when(source.getOrgChart()).thenThrow(failure);
		var renderer = new RecordingRenderer();
		var service = new OrgChartImageService(source, new OrgChartDotBuilder(), renderer, new OrgChartSvgDecorator(properties(16777216)));
		assertThatThrownBy(service::renderSvg).isSameAs(failure);
		assertThat(renderer.calls).isZero();
	}

	private static OrgChartService source() {
		OrgChartService source = mock(OrgChartService.class);
		when(source.getOrgChart()).thenReturn(List.of(OrgChartDotBuilderTests.node(1, "Élodie", "Private Supplier", null, List.of())));
		return source;
	}

	private static OrgChartImageProperties properties(int maxSvgBytes) {
		return new OrgChartImageProperties("dot", Duration.ofSeconds(10), maxSvgBytes, 65536, 2, Duration.ofMillis(250));
	}

	private static byte[] bytes(String text) { return text.getBytes(StandardCharsets.UTF_8); }

	private static class RecordingRenderer implements GraphvizRenderer {
		private byte[] input;
		private int calls;
		private OrgChartRenderException failure;
		@Override public byte[] render(byte[] dot) {
			calls++;
			input = dot;
			if (failure != null) throw failure;
			return bytes(SVG);
		}
		@Override public String version() { throw new AssertionError("Rendering must not query the process version"); }
	}
}

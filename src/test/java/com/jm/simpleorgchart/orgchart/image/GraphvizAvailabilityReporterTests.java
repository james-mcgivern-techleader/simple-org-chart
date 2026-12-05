package com.jm.simpleorgchart.orgchart.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
@org.junit.jupiter.api.parallel.Isolated("captures process-wide logging")
class GraphvizAvailabilityReporterTests {
	@Test
	void reportsAvailableVersion(CapturedOutput output) {
		new GraphvizAvailabilityReporter(renderer("dot version 1")).reportAvailability();
		assertThat(output.getAll()).contains("dot version 1");
	}

	@Test
	void typedProbeFailureIsNonFatalAndDoesNotPreventLaterRetry(CapturedOutput output) {
		var renderer = new GraphvizRenderer() {
			private int calls;
			public byte[] render(byte[] dot) { return new byte[0]; }
			public String version() {
				if (++calls == 1) throw new OrgChartRenderException(OrgChartRenderException.Reason.UNAVAILABLE);
				return "dot recovered";
			}
		};
		var reporter = new GraphvizAvailabilityReporter(renderer);
		assertThatCode(reporter::reportAvailability).doesNotThrowAnyException();
		assertThat(output.getAll()).contains("unavailable");
		reporter.reportAvailability();
		assertThat(output.getAll()).contains("dot recovered");
	}

	private GraphvizRenderer renderer(String version) {
		return new GraphvizRenderer() {
			public byte[] render(byte[] dot) { return new byte[0]; }
			public String version() { return version; }
		};
	}
}

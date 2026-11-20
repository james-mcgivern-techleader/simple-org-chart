package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class McpPageRequestTests {

	@Test
	void defaultsToTwentyFiveWithoutACursor() {
		assertThat(McpPageRequest.first(null)).isEqualTo(new McpPageRequest(25, null));
	}

	@ParameterizedTest
	@ValueSource(ints = { 1, 25, 100 })
	void acceptsProtocolPageSizes(int limit) {
		assertThat(McpPageRequest.first(limit).limit()).isEqualTo(limit);
		assertThat(McpPageRequest.of(limit, "opaque").cursor()).isEqualTo("opaque");
	}

	@ParameterizedTest
	@ValueSource(ints = { Integer.MIN_VALUE, -1, 0, 101, Integer.MAX_VALUE })
	void rejectsOutOfRangePageSizes(int limit) {
		assertThatThrownBy(() -> McpPageRequest.first(limit)).isInstanceOfSatisfying(
				McpToolException.class, error -> assertThat(error.code()).isEqualTo(McpErrorCode.INVALID_ARGUMENT));
		assertThatThrownBy(() -> new McpPageRequest(limit, "opaque")).isInstanceOf(McpToolException.class);
	}

	@Test
	void keepsSuppliedCursorOpaqueAndOutOfDiagnostics() {
		McpPageRequest request = McpPageRequest.of(null, "private-cursor");
		assertThat(request.limit()).isEqualTo(25);
		assertThat(request.cursor()).isEqualTo("private-cursor");
		assertThat(request.toString()).doesNotContain("private-cursor");
		assertThat(McpPageRequest.of(null, "").cursor()).isEmpty();
	}

	@Test
	void exposesOnlyTheEightStableDomainCodesWithSafeMessages() {
		assertThat(McpErrorCode.values()).extracting(Enum::name).containsExactly(
				"INVALID_ARGUMENT", "PERSON_NOT_FOUND", "TEAM_NOT_FOUND", "INVALID_CURSOR", "STALE_CURSOR",
				"INSTALLATION_NOT_READY", "ORGANISATION_STRUCTURE_INVALID", "RESULT_LIMIT_EXCEEDED");
		for (McpErrorCode code : McpErrorCode.values()) {
			McpToolException error = new McpToolException(code);
			assertThat(error.code()).isEqualTo(code);
			assertThat(error.getMessage()).isNotBlank();
			assertThat(error.getCause()).isNull();
		}
	}
}

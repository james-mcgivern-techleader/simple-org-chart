package com.jm.simpleorgchart.directory;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Explicitly selected by the controlled release command; not part of ordinary test discovery. */
class DirectoryScaleReleaseCheck {

	@Test
	void releaseCommandCannotSilentlySkipTheControlledScaleProfile() {
		assertThat(System.getProperty(DirectoryScaleComponentTests.OPT_IN_PROPERTY))
				.as("the controlled scale profile opt-in")
				.isEqualTo("true");
	}
}

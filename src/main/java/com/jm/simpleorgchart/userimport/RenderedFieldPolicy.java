package com.jm.simpleorgchart.userimport;

import java.util.Objects;
import java.util.function.IntPredicate;

record RenderedFieldPolicy(int maximumCodeUnits, IntPredicate outerWhitespace) {

	RenderedFieldPolicy {
		if (maximumCodeUnits < 0) {
			throw new IllegalArgumentException("Maximum code units must not be negative");
		}
		Objects.requireNonNull(outerWhitespace, "Outer whitespace predicate is required");
	}
}

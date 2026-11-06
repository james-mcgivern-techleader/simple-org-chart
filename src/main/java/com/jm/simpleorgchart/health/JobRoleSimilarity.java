package com.jm.simpleorgchart.health;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import com.jm.simpleorgchart.jobrole.JobRole;

final class JobRoleSimilarity {

	private static final int MINIMUM_NAME_LENGTH = 5;
	private static final int MAXIMUM_DISTANCE = 2;
	private static final double MINIMUM_SIMILARITY = 0.85;
	private static final Comparator<JobRole> ROLE_ORDER = Comparator
			.comparing(JobRole::getName, String.CASE_INSENSITIVE_ORDER)
			.thenComparing(JobRole::getId);

	private JobRoleSimilarity() {
	}

	static List<Match> findMatches(List<JobRole> roles) {
		List<JobRole> ordered = roles.stream().sorted(ROLE_ORDER).toList();
		List<Match> matches = new ArrayList<>();
		for (int firstIndex = 0; firstIndex < ordered.size(); firstIndex++) {
			for (int secondIndex = firstIndex + 1; secondIndex < ordered.size(); secondIndex++) {
				JobRole first = ordered.get(firstIndex);
				JobRole second = ordered.get(secondIndex);
				if (areSimilar(first.getName(), second.getName())) {
					matches.add(new Match(first, second));
				}
			}
		}
		return List.copyOf(matches);
	}

	static boolean areSimilar(String left, String right) {
		int[] normalizedLeft = normalize(left).codePoints().toArray();
		int[] normalizedRight = normalize(right).codePoints().toArray();
		if (normalizedLeft.length < MINIMUM_NAME_LENGTH || normalizedRight.length < MINIMUM_NAME_LENGTH) {
			return false;
		}
		int distance = distance(normalizedLeft, normalizedRight);
		int maximumLength = Math.max(normalizedLeft.length, normalizedRight.length);
		double similarity = 1.0 - ((double) distance / maximumLength);
		return distance <= MAXIMUM_DISTANCE && similarity >= MINIMUM_SIMILARITY;
	}

	private static String normalize(String value) {
		String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
		StringBuilder result = new StringBuilder(normalized.length());
		boolean separated = true;
		for (int codePoint : normalized.codePoints().toArray()) {
			if (isSeparator(codePoint)) {
				if (!separated) {
					result.append(' ');
					separated = true;
				}
			}
			else {
				result.appendCodePoint(codePoint);
				separated = false;
			}
		}
		if (!result.isEmpty() && result.charAt(result.length() - 1) == ' ') {
			result.setLength(result.length() - 1);
		}
		return result.toString();
	}

	private static boolean isSeparator(int codePoint) {
		if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)) {
			return true;
		}
		return switch (Character.getType(codePoint)) {
			case Character.CONNECTOR_PUNCTUATION,
					Character.DASH_PUNCTUATION,
					Character.START_PUNCTUATION,
					Character.END_PUNCTUATION,
					Character.INITIAL_QUOTE_PUNCTUATION,
					Character.FINAL_QUOTE_PUNCTUATION,
					Character.OTHER_PUNCTUATION -> true;
			default -> false;
		};
	}

	private static int distance(int[] left, int[] right) {
		int[][] distances = new int[left.length + 1][right.length + 1];
		for (int leftIndex = 0; leftIndex <= left.length; leftIndex++) {
			distances[leftIndex][0] = leftIndex;
		}
		for (int rightIndex = 0; rightIndex <= right.length; rightIndex++) {
			distances[0][rightIndex] = rightIndex;
		}
		for (int leftIndex = 1; leftIndex <= left.length; leftIndex++) {
			for (int rightIndex = 1; rightIndex <= right.length; rightIndex++) {
				int substitutionCost = left[leftIndex - 1] == right[rightIndex - 1] ? 0 : 1;
				int best = Math.min(
						distances[leftIndex - 1][rightIndex] + 1,
						distances[leftIndex][rightIndex - 1] + 1);
				best = Math.min(best, distances[leftIndex - 1][rightIndex - 1] + substitutionCost);
				if (leftIndex > 1 && rightIndex > 1
						&& left[leftIndex - 1] == right[rightIndex - 2]
						&& left[leftIndex - 2] == right[rightIndex - 1]) {
					best = Math.min(best, distances[leftIndex - 2][rightIndex - 2] + 1);
				}
				distances[leftIndex][rightIndex] = best;
			}
		}
		return distances[left.length][right.length];
	}

	record Match(JobRole first, JobRole second) {
	}
}

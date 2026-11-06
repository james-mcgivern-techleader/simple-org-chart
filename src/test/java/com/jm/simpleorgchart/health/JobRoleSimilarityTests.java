package com.jm.simpleorgchart.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.jobrole.JobRole;

class JobRoleSimilarityTests {

	@Test
	void flagsLikelyTyposButNotDistinctRoleFamilies() {
		assertThat(JobRoleSimilarity.areSimilar("Software Engineer", "Software Enginer")).isTrue();
		assertThat(JobRoleSimilarity.areSimilar("Product Manager", "Product Manger")).isTrue();
		assertThat(JobRoleSimilarity.areSimilar("UX Designer", "UX Desginer")).isTrue();
		assertThat(JobRoleSimilarity.areSimilar("DevOps Engineer", "Dev-Ops Engineer")).isTrue();
		assertThat(JobRoleSimilarity.areSimilar("Senior Engineer", "Engineer")).isFalse();
		assertThat(JobRoleSimilarity.areSimilar("VP Engineering", "VP of Engineering")).isFalse();
		assertThat(JobRoleSimilarity.areSimilar("Lead", "Leed")).isFalse();
	}

	@Test
	void normalizesUnicodeCasePunctuationAndWhitespace() {
		assertThat(JobRoleSimilarity.areSimilar("ＳＯＦＴＷＡＲＥ   Engineer", "software-engineer")).isTrue();
	}

	@Test
	void comparesSupplementaryCharactersAsUnicodeCodePoints() {
		assertThat(JobRoleSimilarity.areSimilar("😀abcdef", "𠀀abcdef")).isTrue();
	}

	@Test
	void includesTheFirstTwoEditBoundaryAndExcludesTheNextShorterValue() {
		assertThat(JobRoleSimilarity.areSimilar("abcdefghijklmn", "abxdefghijkymn")).isTrue();
		assertThat(JobRoleSimilarity.areSimilar("abcdefghijklm", "abxdefghijylm")).isFalse();
	}

	@Test
	void returnsEachUnorderedPairOnceInStableNameOrderWithoutMutatingInput() {
		JobRole second = JobRole.create("Software Engineer B");
		JobRole third = JobRole.create("Software Engineer C");
		JobRole first = JobRole.create("Software Engineer A");
		List<JobRole> input = List.of(second, third, first);

		List<JobRoleSimilarity.Match> matches = JobRoleSimilarity.findMatches(input);

		assertThat(input).containsExactly(second, third, first);
		assertThat(matches)
				.extracting(match -> match.first().getName() + " / " + match.second().getName())
				.containsExactly(
						"Software Engineer A / Software Engineer B",
						"Software Engineer A / Software Engineer C",
						"Software Engineer B / Software Engineer C");
	}
}

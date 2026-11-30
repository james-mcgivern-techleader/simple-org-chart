package com.jm.simpleorgchart.personprofile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PersonProfileTests {

	@Test
	void normalisesOptionalValuesAndMaintainsOrderedUniqueTagsAndLinks() {
		PersonProfile profile = PersonProfile.create(UUID.randomUUID());

		profile.replace(new StandardProfileCommand(
				"  Jamie  ", "  they/them ", " London ", " Europe/London ", "+44 (0)20 7946 0018 x123 ",
				"  Mon to Thu  ", "  Keeps things running.  ",
				List.of(" Java ", "postgres"), List.of("Platform", "Delivery"), List.of(
						new StandardProfileCommand.Link(null, ProfileLinkType.LINKEDIN, "  LinkedIn  ",
								" https://www.linkedin.com/in/jamie "))));

		assertThat(profile.getPreferredName()).isEqualTo("Jamie");
		assertThat(profile.getPronouns()).isEqualTo("they/them");
		assertThat(profile.getLocation()).isEqualTo("London");
		assertThat(profile.getTimeZone()).isEqualTo("Europe/London");
		assertThat(profile.getPhone()).isEqualTo("+44 (0)20 7946 0018 x123");
		assertThat(profile.getPhoneDigits()).isEqualTo("4402079460018123");
		assertThat(profile.getWorkingPattern()).isEqualTo("Mon to Thu");
		assertThat(profile.getResponsibilities()).isEqualTo("Keeps things running.");
		assertThat(profile.getSkills()).containsExactly("Java", "postgres");
		assertThat(profile.getExpertise()).containsExactly("Platform", "Delivery");
		assertThat(profile.getLinks()).extracting(PersonProfileLink::getLabel).containsExactly("LinkedIn");
	}

	@Test
	void rejectsInvalidTimeZoneDuplicateTagsUnsafePhoneAndNonHttpsLink() {
		PersonProfile profile = PersonProfile.create(UUID.randomUUID());

		assertThatThrownBy(() -> profile.replace(command("Mars/Olympus", List.of(), List.of(), List.of())))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Time zone must be a valid IANA zone ID");
		assertThatThrownBy(() -> profile.replace(command("+01:00", List.of(), List.of(), List.of())))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Time zone must be a valid IANA zone ID");
		assertThatThrownBy(() -> profile.replace(command("Europe/London", List.of("Java", " java "), List.of(), List.of())))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Skills must not contain duplicates ignoring case");
		assertThatThrownBy(() -> profile.replace(new StandardProfileCommand(null, null, null, "Europe/London", "no digits", null,
				null, List.of(), List.of(), List.of())))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Phone must contain between 3 and 30 digits and use safe dialling characters");
		assertThatThrownBy(() -> profile.replace(command("Europe/London", List.of(), List.of(), List.of(
				new StandardProfileCommand.Link(null, ProfileLinkType.OTHER, "Portfolio", "http://example.test")))))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Profile link URL must use HTTPS");
	}

	@ParameterizedTest
	@CsvSource({"'',Platform", "Platform,Delivery", "Platform,''"})
	void expertiseOnlyAddChangeAndClearAreEffectiveChanges(String before, String after) {
		PersonProfile profile = PersonProfile.create(UUID.randomUUID());
		profile.replace(command(null, List.of(), before.isEmpty() ? List.of() : List.of(before), List.of()));

		assertThat(profile.hasEffectiveValues(command(null, List.of(),
				after.isEmpty() ? List.of() : List.of(after), List.of()))).isFalse();
	}

	@Test
	void expertiseComparisonPreservesOrderAndNormalizesWhitespaceWithCaseInsensitiveUniqueness() {
		PersonProfile profile = PersonProfile.create(UUID.randomUUID());
		profile.replace(command(null, List.of(), List.of(" Platform ", "Delivery"), List.of()));

		assertThat(profile.getExpertise()).containsExactly("Platform", "Delivery");
		assertThat(profile.hasEffectiveValues(command(null, List.of(), List.of("Platform", " Delivery "), List.of()))).isTrue();
		assertThat(profile.hasEffectiveValues(command(null, List.of(), List.of("Delivery", "Platform"), List.of()))).isFalse();
		assertThatThrownBy(() -> profile.hasEffectiveValues(command(null, List.of(), List.of("Platform", " platform "), List.of())))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Expertise must not contain duplicates ignoring case");
		assertThat(profile.getExpertise()).containsExactly("Platform", "Delivery");
	}

	private static StandardProfileCommand command(String timeZone, List<String> skills, List<String> expertise,
			List<StandardProfileCommand.Link> links) {
		return new StandardProfileCommand(null, null, null, timeZone, null, null, null, skills, expertise, links);
	}
}

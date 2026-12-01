package com.jm.simpleorgchart.ui;

import static com.codeborne.selenide.Condition.value;
import static com.codeborne.selenide.Selenide.refresh;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import com.jm.simpleorgchart.ui.pages.LoginPage;
import com.jm.simpleorgchart.ui.pages.ProfilePage;

class ProfileSkillsUiJourneyIT {

	@RegisterExtension
	static final UiJourneyEnvironment environment = new UiJourneyEnvironment();

	@Test
	void ownerCanEnterAndReloadMultipleSkillsAndExpertise() {
		new LoginPage().loginAs("Ada Admin").complete("Engineering Lead", "Platform");
		ProfilePage profile = new ProfilePage().open();

		profile.appendCharacterByCharacter("Skills", "Java,");
		profile.field("Skills").shouldHave(value("Java,"));
		profile.appendCharacterByCharacter("Skills", " PostgreSQL");
		profile.appendCharacterByCharacter("Expertise", "Architecture, Delivery");
		profile.save();

		refresh();
		profile.field("Skills").shouldHave(value("Java, PostgreSQL"));
		profile.field("Expertise").shouldHave(value("Architecture, Delivery"));
	}
}

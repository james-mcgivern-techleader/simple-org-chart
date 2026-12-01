package com.jm.simpleorgchart.ui;

import static com.codeborne.selenide.Condition.attributeMatching;
import static com.codeborne.selenide.Condition.visible;
import static com.codeborne.selenide.Selenide.$;
import static com.codeborne.selenide.Selectors.byRole;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import com.jm.simpleorgchart.ui.pages.LoginPage;

class OwnerSetupUiJourneyIT {

	@RegisterExtension
	static final UiJourneyEnvironment environment = new UiJourneyEnvironment();

	@Test
	void ownerCanCompleteFirstRunSetup() {
		new LoginPage().loginAs("Ada Admin").complete("Engineering Lead", "Platform");

		$(byRole("navigation", "Primary")).shouldBe(visible);
		$(byRole("link", "Org chart")).click();
		$("[aria-label='Organisation reporting forest']").shouldBe(visible);
		$("[aria-label='Organisation reporting hierarchy']")
				.shouldHave(attributeMatching("textContent", ".*Ada Admin.*"));
	}
}

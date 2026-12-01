package com.jm.simpleorgchart.ui;

import static com.codeborne.selenide.Condition.text;
import static com.codeborne.selenide.Condition.visible;
import static com.codeborne.selenide.Selenide.$;
import static com.codeborne.selenide.Selectors.byRole;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import com.codeborne.selenide.SelenideElement;
import com.jm.simpleorgchart.ui.pages.LoginPage;
import com.jm.simpleorgchart.ui.pages.OrgChartPage;

class OrgChartDirectoryUiJourneyIT {

	@RegisterExtension
	static final UiJourneyEnvironment environment = new UiJourneyEnvironment();

	@Test
	void occupiedChartNodeOpensDirectoryProfile() {
		new LoginPage().loginAs("Ada Admin").complete("Engineering Lead", "Platform");

		$(byRole("link", "Org chart")).shouldBe(visible).click();
		new OrgChartPage().openPersonProfile("Ada Admin");

		SelenideElement profile = $(byRole("region", "Ada Admin profile")).shouldBe(visible);
		profile.$(byRole("heading", "Ada Admin")).shouldBe(visible);
		profile.shouldHave(text("Engineering Lead"));
	}
}

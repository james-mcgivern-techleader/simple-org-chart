package com.jm.simpleorgchart.ui.pages;

import static com.codeborne.selenide.Condition.text;
import static com.codeborne.selenide.Condition.visible;
import static com.codeborne.selenide.Selenide.$$;
import static com.codeborne.selenide.Selenide.$;
import static com.codeborne.selenide.Selectors.byLabel;
import static com.codeborne.selenide.Selectors.byRole;

import com.codeborne.selenide.SelenideElement;

public final class OrgChartPage {

	public void viewProfileFor(String fullName) {
		$(byLabel("User name")).shouldBe(visible).setValue(fullName);
		$$("[role='option']").findBy(text(fullName)).shouldBe(visible).click();
		$(byRole("button", "View profile for " + fullName)).shouldBe(visible).click();
		SelenideElement profile = $(byRole("region", fullName + " profile")).shouldBe(visible);
		profile.$(byRole("heading", fullName)).shouldBe(visible);
	}
}

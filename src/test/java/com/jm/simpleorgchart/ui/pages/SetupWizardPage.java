package com.jm.simpleorgchart.ui.pages;

import static com.codeborne.selenide.Condition.visible;
import static com.codeborne.selenide.Selenide.$;
import static com.codeborne.selenide.Selectors.byLabel;
import static com.codeborne.selenide.Selectors.byRole;

public final class SetupWizardPage {

	public void complete(String roleName, String teamName) {
		$(byLabel("Job role name")).shouldBe(visible).setValue(roleName);
		$(byRole("button", "Continue")).click();
		$(byLabel("Team name")).shouldBe(visible).setValue(teamName);
		$(byRole("button", "Continue")).click();
		$(byLabel("Full name")).shouldBe(visible).clear();
		$(byLabel("Full name")).setValue("Ada Admin");
		$(byRole("button", "Complete setup")).shouldBe(visible).click();
		$(byRole("navigation", "Primary")).shouldBe(visible);
	}
}

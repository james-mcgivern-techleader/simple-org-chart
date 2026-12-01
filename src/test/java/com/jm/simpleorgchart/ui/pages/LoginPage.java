package com.jm.simpleorgchart.ui.pages;

import static com.codeborne.selenide.Condition.visible;
import static com.codeborne.selenide.Selenide.$;
import static com.codeborne.selenide.Selenide.open;
import static com.codeborne.selenide.Selectors.byName;
import static com.codeborne.selenide.Selectors.byRole;

public final class LoginPage {

	public SetupWizardPage loginAs(String fullName) {
		open("/");
		$(byRole("link", "Log in")).shouldBe(visible).click();
		$(byName("Input.Email")).shouldBe(visible).selectOptionByValue(emailFor(fullName));
		$(byRole("button", "Log In")).shouldBe(visible).click();
		$(byRole("button", "Allow")).shouldBe(visible).click();
		return new SetupWizardPage();
	}

	public void logout() {
		$("button[aria-haspopup='menu']").shouldBe(visible).click();
		$(byRole("menuitem", "Log out")).shouldBe(visible).click();
		$(byRole("link", "Log in")).shouldBe(visible);
	}

	private String emailFor(String fullName) {
		return switch (fullName) {
			case "Ada Admin" -> "admin@simple-org-chart.test";
			case "Uma User" -> "user@simple-org-chart.test";
			default -> throw new IllegalArgumentException("No configured OIDC identity for " + fullName);
		};
	}
}

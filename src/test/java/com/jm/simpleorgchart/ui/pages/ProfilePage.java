package com.jm.simpleorgchart.ui.pages;

import static com.codeborne.selenide.Condition.visible;
import static com.codeborne.selenide.Selenide.$;
import static com.codeborne.selenide.Selectors.byLabel;
import static com.codeborne.selenide.Selectors.byRole;
import static com.codeborne.selenide.Selectors.byText;

import com.codeborne.selenide.SelenideElement;

public final class ProfilePage {

	public ProfilePage open() {
		$(byText("Ada Admin")).shouldBe(visible).click();
		$(byRole("menuitem", "Profile")).shouldBe(visible).click();
		$(byRole("heading", "Your profile")).shouldBe(visible);
		return this;
	}

	public SelenideElement field(String label) {
		return $(byLabel(label)).shouldBe(visible);
	}

	public void appendCharacterByCharacter(String label, String value) {
		SelenideElement field = field(label);
		for (char character : value.toCharArray()) {
			field.sendKeys(String.valueOf(character));
		}
	}

	public void save() {
		$(byRole("button", "Save profile")).shouldBe(visible).click();
		$(byRole("alert")).shouldBe(visible);
	}
}

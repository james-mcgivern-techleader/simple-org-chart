package com.jm.simpleorgchart.ui.pages;

import static com.codeborne.selenide.Condition.visible;
import static com.codeborne.selenide.Condition.text;
import static com.codeborne.selenide.Condition.exist;
import static com.codeborne.selenide.Condition.selected;
import static com.codeborne.selenide.Selenide.$;
import static com.codeborne.selenide.Selenide.$$;
import static com.codeborne.selenide.Selectors.byLabel;
import static com.codeborne.selenide.Selectors.byRole;
import static com.codeborne.selenide.Selectors.byText;

import com.codeborne.selenide.SelenideElement;

public final class ProfilePage {

	public ProfilePage open() {
		return open("Ada Admin");
	}

	public ProfilePage open(String fullName) {
		$(byText(fullName)).shouldBe(visible).click();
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

	public void completeFirstLogin(String fullName, String jobRole) {
		$(byRole("heading", "Complete your profile")).shouldBe(visible);
		field("Full name").setValue(fullName);
		$(byLabel("Job role")).shouldBe(visible).setValue(jobRole);
		$$("[role='option']").findBy(text(jobRole)).shouldBe(visible).click();
		$(byRole("button", "Complete profile")).shouldBe(visible).click();
		// Primary navigation is already present during onboarding. Wait for the save and session
		// refresh to finish before a subsequent journey navigates away from this form.
		$(byRole("heading", "Complete your profile")).shouldNot(exist);
		$(byRole("navigation", "Primary")).shouldBe(visible);
	}

	public ProfilePage setFieldHidden(String label, boolean hidden) {
		String controlLabel = "Hide " + label + " from employee directory";
		SelenideElement visibility = $(byRole("switch", controlLabel)).should(exist);
		if (visibility.isSelected() != hidden) $(byText(controlLabel)).shouldBe(visible).click();
		if (hidden) visibility.shouldBe(selected);
		else visibility.shouldNotBe(selected);
		return this;
	}
}

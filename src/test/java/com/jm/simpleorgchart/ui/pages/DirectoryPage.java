package com.jm.simpleorgchart.ui.pages;

import static com.codeborne.selenide.Condition.exist;
import static com.codeborne.selenide.Condition.text;
import static com.codeborne.selenide.Condition.value;
import static com.codeborne.selenide.Condition.visible;
import static com.codeborne.selenide.Selenide.$$;
import static com.codeborne.selenide.Selenide.$;
import static com.codeborne.selenide.Selectors.byLabel;
import static com.codeborne.selenide.Selectors.byRole;

import com.codeborne.selenide.SelenideElement;
import org.openqa.selenium.Keys;

public final class DirectoryPage {

	private String openedPerson;

	public DirectoryPage search(String query) {
		SelenideElement search = $(byLabel("Search people")).shouldBe(visible);
		search.click();
		search.sendKeys(Keys.chord(Keys.CONTROL, "a"), Keys.BACK_SPACE);
		for (int index = 0; index < query.length(); index++) {
			String entered = query.substring(0, index + 1);
			search.sendKeys(String.valueOf(query.charAt(index)));
			search.shouldHave(value(entered));
		}
		return this;
	}

	public DirectoryPage openPerson(String fullName) {
		$$("a").findBy(text(fullName)).shouldBe(visible).click();
		$(byRole("region", fullName + " profile")).shouldBe(visible);
		openedPerson = fullName;
		return this;
	}

	public DirectoryPage assertTagVisible(String tag) {
		SelenideElement profile = profile();
		profile.$(byRole("heading", "Skills and expertise")).shouldBe(visible);
		profile.shouldHave(text(tag));
		return this;
	}

	public DirectoryPage assertTagHidden(String tag) {
		profile().shouldNotHave(text(tag));
		return this;
	}

	public DirectoryPage assertNoPerson(String fullName) {
		$(byRole("heading", "No people found")).shouldBe(visible);
		$$("a").findBy(text(fullName)).shouldNot(exist);
		return this;
	}

	private SelenideElement profile() {
		if (openedPerson == null) throw new IllegalStateException("No directory profile is open");
		return $(byRole("region", openedPerson + " profile")).shouldBe(visible);
	}
}

package com.jm.simpleorgchart.ui.pages;

import static com.codeborne.selenide.Condition.visible;
import static com.codeborne.selenide.Selenide.$;
import static com.codeborne.selenide.Selectors.byRole;

public final class Navigation {

	public HistoryPage openHistory() {
		$(byRole("link", "History")).shouldBe(visible).click();
		return new HistoryPage().awaitLoaded();
	}

	public DirectoryPage openDirectory() {
		$(byRole("link", "Directory")).shouldBe(visible).click();
		$(byRole("heading", "Directory")).shouldBe(visible);
		return new DirectoryPage();
	}
}

package com.jm.simpleorgchart.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import com.jm.simpleorgchart.ui.pages.DirectoryPage;
import com.jm.simpleorgchart.ui.pages.LoginPage;
import com.jm.simpleorgchart.ui.pages.Navigation;
import com.jm.simpleorgchart.ui.pages.ProfilePage;

class DirectoryPrivacyUiJourneyIT {

	private static final String ADA = "Ada Admin";
	private static final String UMA = "Uma User";
	private static final String NEEDLE = "Quarkus-Discovery-Needle";

	@RegisterExtension
	static final UiJourneyEnvironment environment = new UiJourneyEnvironment();

	@Test
	void employeeCanDiscoverOnlyVisibleExpertise() {
		LoginPage login = new LoginPage();
		login.loginAs(ADA).complete("Engineering Lead", "Platform");

		ProfilePage profile = new ProfilePage().open();
		profile.appendCharacterByCharacter("Skills", NEEDLE);
		profile.save();

		login.logout();
		login.loginAs(UMA);
		profile.completeFirstLogin(UMA, "Engineering Lead");

		DirectoryPage directory = new Navigation().openDirectory();
		directory.search(NEEDLE).openPerson(ADA).assertTagVisible(NEEDLE);

		login.logout();
		login.loginAs(ADA);
		profile.open().setFieldHidden("Skills", true);
		profile.save();

		login.logout();
		login.loginAs(UMA);
		directory = new Navigation().openDirectory();
		directory.search(NEEDLE).assertNoPerson(ADA);
		directory.search(ADA).openPerson(ADA).assertTagHidden(NEEDLE);

		login.logout();
		login.loginAs(ADA);
		profile.open().setFieldHidden("Skills", false);
		profile.save();

		login.logout();
		login.loginAs(UMA);
		new Navigation().openDirectory().search(NEEDLE).openPerson(ADA).assertTagVisible(NEEDLE);
	}
}

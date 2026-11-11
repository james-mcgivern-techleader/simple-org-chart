package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class UserListQueryTests {

	@Test
	void acceptsSupportedDefaultsAndOptions() {
		UserListQuery defaults = UserListQuery.of(0, 25, "fullName", "asc", null, "", null);
		assertThat(defaults.page()).isZero();
		assertThat(defaults.size()).isEqualTo(25);
		assertThat(defaults.sort()).isEqualTo(UserListQuery.SortField.FULL_NAME);
		assertThat(defaults.direction()).isEqualTo(UserListQuery.Direction.ASC);
		assertThat(defaults.searchField()).isNull();
		assertThat(defaults.query()).isNull();
		assertThat(defaults.healthFilter()).isNull();

		for (int size : List.of(25, 50, 100)) {
			assertThat(UserListQuery.of(2, size, "email", "desc", "team", "Platform", "without-team").size())
					.isEqualTo(size);
		}
		assertThat(UserListQuery.SortField.fromWireValue("fullName"))
				.isEqualTo(UserListQuery.SortField.FULL_NAME);
		assertThat(UserListQuery.SortField.fromWireValue("email"))
				.isEqualTo(UserListQuery.SortField.EMAIL);
		assertThat(UserListQuery.SortField.fromWireValue("team"))
				.isEqualTo(UserListQuery.SortField.TEAM);
		assertThat(UserListQuery.SortField.fromWireValue("jobRole"))
				.isEqualTo(UserListQuery.SortField.JOB_ROLE);
		assertThat(UserListQuery.SortField.fromWireValue("supplierName"))
				.isEqualTo(UserListQuery.SortField.SUPPLIER_NAME);
		assertThat(UserListQuery.Direction.fromWireValue("desc"))
				.isEqualTo(UserListQuery.Direction.DESC);
		assertThat(UserListQuery.HealthFilter.fromWireValue("without-team"))
				.isEqualTo(UserListQuery.HealthFilter.WITHOUT_TEAM);
		assertThat(UserListQuery.HealthFilter.fromWireValue("incomplete-profile"))
				.isEqualTo(UserListQuery.HealthFilter.INCOMPLETE_PROFILE);
	}

	@Test
	void rejectsNegativePageAndUnsupportedSize() {
		assertThatThrownBy(() -> query(-1, 25)).isInstanceOf(IllegalArgumentException.class);
		for (int size : List.of(0, 24, 26, 101)) {
			assertThatThrownBy(() -> query(0, size)).isInstanceOf(IllegalArgumentException.class);
		}
	}

	@Test
	void requiresSearchFieldAndQueryTogether() {
		assertThatThrownBy(() -> UserListQuery.of(0, 25, "fullName", "asc", "email", null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> UserListQuery.of(0, 25, "fullName", "asc", null, "Ada", null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> UserListQuery.of(0, 25, "fullName", "asc", "email", "", null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(UserListQuery.of(0, 25, "fullName", "asc", "email", "a".repeat(200), null).query())
				.hasSize(200);
		assertThatThrownBy(
				() -> UserListQuery.of(0, 25, "fullName", "asc", "email", "a".repeat(201), null))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void rejectsUnknownSortDirectionSearchAndHealthValues() {
		assertThatThrownBy(() -> UserListQuery.of(0, 25, "manager", "asc", null, null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> UserListQuery.of(0, 25, "fullName", "sideways", null, null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> UserListQuery.of(0, 25, "fullName", "asc", "manager", "Ada", null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> UserListQuery.of(0, 25, "fullName", "asc", null, null, "unknown"))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void escapesLiteralLikeCharacters() {
		UserListQuery query = UserListQuery.of(0, 25, "fullName", "asc", "fullName", "A%_!", null);
		assertThat(query.escapedLikeValue()).isEqualTo("A!%!_!!");
	}

	@Test
	void copiesPageUsers() {
		List<User> users = new ArrayList<>(List.of(
				User.provision("Ada", EmailAddress.of("ada@example.com"), java.util.Set.of(UserRole.USER))));
		UserListPage page = new UserListPage(users, 0, 25, 1, 1);

		users.clear();

		assertThat(page.users()).hasSize(1);
		assertThatThrownBy(() -> page.users().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	private static UserListQuery query(int page, int size) {
		return UserListQuery.of(page, size, "fullName", "asc", null, null, null);
	}
}

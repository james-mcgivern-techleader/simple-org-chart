package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class UserPageRepositoryImplTests {

	@Test
	void omitsAnIdDeletedBetweenSelectionAndHydration() {
		UUID survivingId = UUID.randomUUID();
		UUID deletedId = UUID.randomUUID();
		assertThat(UserPageRepositoryImpl.presentInOrder(
				List.of(survivingId, deletedId),
				Map.of(survivingId, "survivor")))
				.containsExactly("survivor");
	}
}

package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.jm.simpleorgchart.jobrole.JobRole;

@ExtendWith(MockitoExtension.class)
class ReportingLineValidatorTests {

	@Mock
	private ReportingLineWriteLock writeLock;

	@Mock
	private UserRepository repository;

	private ReportingLineValidator validator;

	@BeforeEach
	void setUp() {
		validator = new ReportingLineValidator(writeLock, repository);
	}

	@Test
	void nullManagerReturnsWithoutLockingOrLookingUpUsers() {
		validator.validate(UUID.randomUUID(), null);

		verifyNoInteractions(writeLock, repository);
	}

	@Test
	void rootManagerAcquiresLockAndPasses() {
		User rootManager = user("root@example.com", null);
		when(repository.findById(rootManager.getId())).thenReturn(Optional.of(rootManager));

		assertThatCode(() -> validator.validate(UUID.randomUUID(), rootManager.getId()))
				.doesNotThrowAnyException();

		verify(writeLock).acquire();
		verify(repository).findById(rootManager.getId());
	}

	@Test
	void deepAcyclicManagerChainPasses() {
		User root = user("root@example.com", null);
		User middle = user("middle@example.com", root.getId());
		User proposedManager = user("manager@example.com", middle.getId());
		when(repository.findById(proposedManager.getId())).thenReturn(Optional.of(proposedManager));
		when(repository.findById(middle.getId())).thenReturn(Optional.of(middle));
		when(repository.findById(root.getId())).thenReturn(Optional.of(root));

		validator.validate(UUID.randomUUID(), proposedManager.getId());

		InOrder traversal = inOrder(repository);
		traversal.verify(repository).findById(proposedManager.getId());
		traversal.verify(repository).findById(middle.getId());
		traversal.verify(repository).findById(root.getId());
		assertThat(proposedManager.getManagerId()).isEqualTo(middle.getId());
		assertThat(middle.getManagerId()).isEqualTo(root.getId());
		assertThat(root.getManagerId()).isNull();
	}

	@Test
	void pathBackToEditedUserThrowsReportingCycle() {
		UUID editedUserId = UUID.randomUUID();
		User proposedManager = user("manager@example.com", editedUserId);
		when(repository.findById(proposedManager.getId())).thenReturn(Optional.of(proposedManager));

		assertThatThrownBy(() -> validator.validate(editedUserId, proposedManager.getId()))
				.isInstanceOf(ReportingCycleException.class)
				.hasMessage("Reporting line would create a cycle");

		verify(repository, never()).findById(editedUserId);
		assertThat(proposedManager.getManagerId()).isEqualTo(editedUserId);
	}

	@Test
	void repeatedAncestorInExistingInvalidBranchThrowsReportingCycle() {
		User first = user("first@example.com", null);
		User second = user("second@example.com", first.getId());
		first.replaceDetails(
				first.getFullName(), first.getEmail(), second.getId(), null, first.getJobRole(), first.getRoles());
		when(repository.findById(first.getId())).thenReturn(Optional.of(first));
		when(repository.findById(second.getId())).thenReturn(Optional.of(second));

		assertThatThrownBy(() -> validator.validate(UUID.randomUUID(), first.getId()))
				.isInstanceOf(ReportingCycleException.class)
				.hasMessage("Reporting line would create a cycle");

		verify(repository).findById(first.getId());
		verify(repository).findById(second.getId());
		assertThat(first.getManagerId()).isEqualTo(second.getId());
		assertThat(second.getManagerId()).isEqualTo(first.getId());
	}

	@Test
	void missingAncestorPreservesUserNotFound() {
		UUID missingAncestorId = UUID.randomUUID();
		User proposedManager = user("manager@example.com", missingAncestorId);
		when(repository.findById(proposedManager.getId())).thenReturn(Optional.of(proposedManager));
		when(repository.findById(missingAncestorId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> validator.validate(UUID.randomUUID(), proposedManager.getId()))
				.isInstanceOf(UserNotFoundException.class)
				.hasMessage("User not found: " + missingAncestorId);
	}

	@Test
	void lockIsAcquiredBeforeTheFirstAncestorLookup() {
		User proposedManager = user("manager@example.com", null);
		when(repository.findById(proposedManager.getId())).thenReturn(Optional.of(proposedManager));

		validator.validate(UUID.randomUUID(), proposedManager.getId());

		InOrder boundary = inOrder(writeLock, repository);
		boundary.verify(writeLock).acquire();
		boundary.verify(repository).findById(proposedManager.getId());
	}

	private static User user(String email, UUID managerId) {
		return User.create(
				"Test User", EmailAddress.of(email), managerId, null, JobRole.create("Test Role"),
				Set.of(UserRole.USER));
	}
}

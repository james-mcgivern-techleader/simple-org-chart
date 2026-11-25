package com.jm.simpleorgchart.position;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jm.simpleorgchart.jobrole.JobRole;

@ExtendWith(MockitoExtension.class)
class PositionReportingLineValidatorTests {

	@Mock
	private PositionRepository repository;

	private PositionReportingLineValidator validator;

	@BeforeEach
	void setUp() {
		validator = new PositionReportingLineValidator(repository);
	}

	@Test
	void nullManagerReturnsWithoutLookingUpPositions() {
		validator.validate(UUID.randomUUID(), null);

		verifyNoInteractions(repository);
	}

	@Test
	void rootManagerPasses() {
		Position rootManager = position(null);
		when(repository.findById(rootManager.getId())).thenReturn(Optional.of(rootManager));

		assertThatCode(() -> validator.validate(UUID.randomUUID(), rootManager.getId()))
				.doesNotThrowAnyException();

		verify(repository).findById(rootManager.getId());
	}

	@Test
	void selfManagerIsRejectedWithoutRepositoryAccess() {
		UUID editedPositionId = UUID.randomUUID();

		assertThatThrownBy(() -> validator.validate(editedPositionId, editedPositionId))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("A position cannot be its own manager");

		verifyNoInteractions(repository);
	}

	@Test
	void multiNodeCycleIsRejected() {
		UUID editedPositionId = UUID.randomUUID();
		Position middle = position(editedPositionId);
		Position proposedManager = position(middle.getId());
		when(repository.findById(proposedManager.getId())).thenReturn(Optional.of(proposedManager));
		when(repository.findById(middle.getId())).thenReturn(Optional.of(middle));

		assertThatThrownBy(() -> validator.validate(editedPositionId, proposedManager.getId()))
				.isInstanceOf(PositionReportingCycleException.class)
				.hasMessage("Position reporting line would create a cycle");

		verify(repository, never()).findById(editedPositionId);
	}

	@Test
	void repeatedAncestorInExistingInvalidBranchIsRejected() {
		Position first = position(null);
		Position second = position(first.getId());
		first.replaceDetails(second.getId(), null, first.getJobRole());
		when(repository.findById(first.getId())).thenReturn(Optional.of(first));
		when(repository.findById(second.getId())).thenReturn(Optional.of(second));

		assertThatThrownBy(() -> validator.validate(UUID.randomUUID(), first.getId()))
				.isInstanceOf(PositionReportingCycleException.class)
				.hasMessage("Position reporting line would create a cycle");
	}

	@Test
	void missingAncestorPreservesPositionNotFound() {
		UUID missingAncestorId = UUID.randomUUID();
		Position proposedManager = position(missingAncestorId);
		when(repository.findById(proposedManager.getId())).thenReturn(Optional.of(proposedManager));
		when(repository.findById(missingAncestorId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> validator.validate(UUID.randomUUID(), proposedManager.getId()))
				.isInstanceOf(PositionNotFoundException.class)
				.hasMessage("Position not found: " + missingAncestorId);
	}

	@Test
	void deepAcyclicManagerChainPassesInTraversalOrder() {
		Position root = position(null);
		Position middle = position(root.getId());
		Position proposedManager = position(middle.getId());
		when(repository.findById(proposedManager.getId())).thenReturn(Optional.of(proposedManager));
		when(repository.findById(middle.getId())).thenReturn(Optional.of(middle));
		when(repository.findById(root.getId())).thenReturn(Optional.of(root));

		validator.validate(UUID.randomUUID(), proposedManager.getId());

		InOrder traversal = inOrder(repository);
		traversal.verify(repository).findById(proposedManager.getId());
		traversal.verify(repository).findById(middle.getId());
		traversal.verify(repository).findById(root.getId());
	}

	private static Position position(UUID managerPositionId) {
		return Position.create(managerPositionId, null, JobRole.create("Test Role"));
	}
}

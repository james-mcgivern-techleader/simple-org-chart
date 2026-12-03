package com.jm.simpleorgchart.jobrole;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.InOrder;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jm.simpleorgchart.api.PostgresConstraintTestException;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.position.PositionRepository;

@ExtendWith(MockitoExtension.class)
class JobRoleServiceTests {

	@Mock
	private JobRoleRepository repository;

	@Mock
	private PositionRepository positionRepository;

	@Mock
	private OrganisationWriteGuard organisationWriteGuard;

	@Mock
	private OrganisationWrite organisationWrite;

	private JobRoleService service;

	@BeforeEach
	void setUp() {
		service = new JobRoleService(repository, positionRepository, organisationWriteGuard, org.mockito.Mockito.mock(com.jm.simpleorgchart.directory.DirectorySearchRefreshService.class));
		lenient().when(organisationWriteGuard.lock(administrator())).thenReturn(organisationWrite);
	}

	@Test
	void createsJobRoleWithUuidV7() {
		when(repository.save(any(JobRole.class))).thenAnswer(invocation -> invocation.getArgument(0));

		JobRole created = service.create(administrator(), "Engineer");

		assertThat(created.getId().version()).isEqualTo(7);
		assertThat(created.getName()).isEqualTo("Engineer");
		verify(repository).save(created);
	}

	@Test
	void trimsNameBeforeCreating() {
		when(repository.save(any(JobRole.class))).thenAnswer(invocation -> invocation.getArgument(0));

		JobRole created = service.create(administrator(), " CTO ");

		assertThat(created.getName()).isEqualTo("CTO");
		verify(repository).existsByNameIgnoreCase("CTO");
		verify(repository).save(created);
		InOrder writeOrder = inOrder(organisationWriteGuard, organisationWrite, repository);
		writeOrder.verify(organisationWriteGuard).lock(administrator());
		writeOrder.verify(repository).existsByNameIgnoreCase("CTO");
		writeOrder.verify(organisationWrite).record(any());
	}

	@Test
	void rejectsDuplicateNameOnCreate() {
		when(repository.existsByNameIgnoreCase("engineer")).thenReturn(true);

		assertThatThrownBy(() -> service.create(administrator(), "engineer"))
				.isInstanceOf(DuplicateJobRoleNameException.class);
		verify(repository, never()).save(any());
	}

	@Test
	void rejectsWhitespacePaddedDuplicateName() {
		when(repository.existsByNameIgnoreCase("cto")).thenReturn(true);

		assertThatThrownBy(() -> service.create(administrator(), " cto "))
				.isInstanceOf(DuplicateJobRoleNameException.class);
		verify(repository, never()).save(any());
	}

	@Test
	void allowsCaseOnlyRenameOfSameRole() {
		JobRole role = JobRole.create("Engineer");
		when(repository.findById(role.getId())).thenReturn(Optional.of(role));
		when(repository.existsByNameIgnoreCaseAndIdNot("ENGINEER", role.getId())).thenReturn(false);

		JobRole renamed = service.replace(administrator(), role.getId(), " ENGINEER ");

		assertThat(renamed).isSameAs(role);
		assertThat(renamed.getName()).isEqualTo("ENGINEER");
		InOrder writeOrder = inOrder(organisationWriteGuard, organisationWrite, repository);
		writeOrder.verify(organisationWriteGuard).lock(administrator());
		writeOrder.verify(repository).findById(role.getId());
		writeOrder.verify(organisationWrite).record(any());
	}

	@Test
	void rejectsRenameToAnotherRolesCaseVariant() {
		JobRole role = JobRole.create("Designer");
		when(repository.findById(role.getId())).thenReturn(Optional.of(role));
		when(repository.existsByNameIgnoreCaseAndIdNot("ENGINEER", role.getId())).thenReturn(true);

		assertThatThrownBy(() -> service.replace(administrator(), role.getId(), "ENGINEER"))
				.isInstanceOf(DuplicateJobRoleNameException.class);
		assertThat(role.getName()).isEqualTo("Designer");
	}

	@Test
	void getReplaceDeleteRejectMissingId() {
		UUID missingId = UUID.randomUUID();
		when(repository.findById(missingId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.get(missingId)).isInstanceOf(JobRoleNotFoundException.class);
		assertThatThrownBy(() -> service.replace(administrator(), missingId, "Missing"))
				.isInstanceOf(JobRoleNotFoundException.class);
		assertThatThrownBy(() -> service.delete(administrator(), missingId)).isInstanceOf(JobRoleNotFoundException.class);
		verify(repository, never()).delete(any());
	}

	@Test
	void rejectsDeletingJobRoleReferencedByAPosition() {
		JobRole role = JobRole.create("Engineer");
		when(repository.findById(role.getId())).thenReturn(Optional.of(role));
		org.mockito.Mockito.doThrow(PostgresConstraintTestException.violation("fk_org_position_job_role"))
				.when(repository).flush();

		assertThatThrownBy(() -> service.delete(administrator(), role.getId()))
				.isInstanceOf(JobRoleInUseException.class);

		verify(repository).delete(role);
		verify(repository).flush();
		InOrder writeOrder = inOrder(organisationWriteGuard, organisationWrite, repository);
		writeOrder.verify(organisationWriteGuard).lock(administrator());
		writeOrder.verify(repository).findById(role.getId());
		verify(organisationWrite, never()).record(any());
	}
}

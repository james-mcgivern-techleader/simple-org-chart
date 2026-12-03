package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.auth.OidcIdentity;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

class OrganisationChangeContextFactoryTests {

	private final UserRepository users = mock(UserRepository.class);
	private final OrganisationChangeContextFactory factory = new OrganisationChangeContextFactory(users);
	private final User user = User.provision("Local actor", EmailAddress.of("actor@example.com"), Set.of(UserRole.USER, UserRole.ADMIN));
	private final UUID command = UUID.randomUUID();
	private final UUID preview = UUID.randomUUID();
	private final UUID receipt = UUID.randomUUID();

	@Test
	void manualAndSelfServiceAttributionUsesLocalSnapshotWithoutReadingPrincipalClaims() {
		when(users.findById(user.getId())).thenReturn(Optional.of(user));
		var principal = new LocalOidcUser(user.getId(), null);
		var admin = factory.administrator(principal, command);
		var self = factory.selfService(principal, command);
		assertThat(admin.actor()).isEqualTo(new OrganisationChangeActor(user.getId(), "Local actor"));
		assertThat(admin.source()).isEqualTo(OrganisationChangeSource.ADMINISTRATOR_EDIT);
		assertThat(self.actor()).isEqualTo(admin.actor());
		assertThat(self.source()).isEqualTo(OrganisationChangeSource.SELF_SERVICE_EDIT);
		assertThat(admin.commandId()).isEqualTo(command);
		assertThat(admin.toString()).doesNotContain("actor@example.com", "issuer", "subject", "claims");
	}

	@Test
	void importAndControlFactoriesRetainCorrelationAndTargetMetadata() {
		when(users.findById(user.getId())).thenReturn(Optional.of(user));
		var csv = factory.csvUserImport(user.getId(), command, preview, receipt);
		var json = factory.organisationJsonImport(user.getId(), command, preview, receipt);
		assertThat(csv.source()).isEqualTo(OrganisationChangeSource.CSV_USER_IMPORT);
		assertThat(json.source()).isEqualTo(OrganisationChangeSource.ORGANISATION_JSON_IMPORT);
		for (var context : java.util.List.of(csv, json)) {
			assertThat(context.actor().id()).isEqualTo(user.getId());
			assertThat(context.commandId()).isEqualTo(command);
			assertThat(context.importPreviewId()).isEqualTo(preview);
			assertThat(context.receiptId()).isEqualTo(receipt);
		}
		var principal = new LocalOidcUser(user.getId(), null);
		UUID target = UUID.randomUUID();
		assertThat(factory.undo(principal, command, receipt, target).source()).isEqualTo(OrganisationChangeSource.UNDO);
		assertThat(factory.redo(principal, command, receipt, target).source()).isEqualTo(OrganisationChangeSource.REDO);
		assertThat(factory.undo(principal, command, receipt, target).targetChangeSetId()).isEqualTo(target);
	}

	@Test
	void authenticationDiscardsClaimsAndCanBindTheResolvedLocalActorOnlyOnce() {
		var context = factory.authentication(new OidcIdentity("https://secret-issuer", "secret-subject",
				"private@example.com", true, "Claim name", null, null));
		assertThat(context.actor()).isNull();
		assertThat(context.source()).isEqualTo(OrganisationChangeSource.AUTHENTICATION);
		assertThat(context.toString()).doesNotContain("secret", "private@example.com", "Claim name");
		var bound = context.bindActor(factory.actor(user));
		assertThat(bound.actor()).isEqualTo(new OrganisationChangeActor(user.getId(), "Local actor"));
		assertThat(context.actor()).isNull();
		assertThatThrownBy(() -> bound.bindActor(factory.actor(user))).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void unverifiedAuthenticationAndMissingLocalActorsAreRejected() {
		assertThatThrownBy(() -> factory.authentication(new OidcIdentity("issuer", "subject", "a@example.com", false,
				"Name", null, null))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> factory.authentication(new OidcIdentity("issuer", " ", "a@example.com", true,
				"Name", null, null))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> factory.authentication(new OidcIdentity("issuer", "subject", "invalid", true,
				"Name", null, null))).isInstanceOf(IllegalArgumentException.class);
		when(users.findById(user.getId())).thenReturn(Optional.empty());
		assertThatThrownBy(() -> factory.administrator(new LocalOidcUser(user.getId(), null), command))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void invalidContextShapesCannotReachPersistence() {
		var actor = factory.actor(user);
		assertThatThrownBy(() -> new OrganisationChangeActor(user.getId(), " ")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new OrganisationChangeContext(null, OrganisationChangeSource.ADMINISTRATOR_EDIT,
				null, null, null, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new OrganisationChangeContext(actor, OrganisationChangeSource.UNDO,
				null, null, null, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new OrganisationChangeContext(actor, OrganisationChangeSource.ADMINISTRATOR_EDIT,
				null, null, null, UUID.randomUUID())).isInstanceOf(IllegalArgumentException.class);
	}
}

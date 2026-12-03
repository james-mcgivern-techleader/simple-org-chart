package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.time.LocalDate;
import java.util.stream.Stream;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRoleRequest;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;
import com.jm.simpleorgchart.personprofile.PersonFieldVisibility;
import com.jm.simpleorgchart.personprofile.PersonProfile;
import com.jm.simpleorgchart.personprofile.ProfileLinkType;
import com.jm.simpleorgchart.personprofile.StandardProfileCommand;
import com.jm.simpleorgchart.profilefield.CustomFieldType;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinition;
import com.jm.simpleorgchart.profilefield.ProfileFieldOption;
import com.jm.simpleorgchart.profilefield.ProfileFieldOrigin;
import com.jm.simpleorgchart.setup.ApplicationSetupService;
import com.jm.simpleorgchart.setup.SetupWorkflowService;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserProfileCommand;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserOnboardingState;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@SpringBootTest
@Transactional
@Sql(scripts = "/history/reset-unclaimed.sql")
class OrganisationHistoryStateReaderTests extends PostgresIntegrationTest {

	@Autowired OrganisationHistoryStateReader reader;
	@Autowired OrganisationHistoryStateCodec codec;
	@Autowired ApplicationSetupService setupService;
	@Autowired SetupWorkflowService workflow;
	@Autowired UserRepository users;
	@Autowired EntityManager entityManager;
	@Autowired JdbcTemplate jdbc;

	@Test
	void readsEveryLogicalAggregateIncludingArchivedValuesAndFlushesPendingChanges() {
		var owner = completeSetup();
		var profile = PersonProfile.create(owner.getId());
		profile.replace(new StandardProfileCommand("Ada", "she/her", "London", "Europe/London", "+44 12345", "Mon–Thu",
				"Designs systems", List.of("Java", "SQL"), List.of("History"),
				List.of(new StandardProfileCommand.Link(null, ProfileLinkType.OTHER, "Website", "https://example.com"))));
		entityManager.persist(profile);
		var field = ProfileFieldDefinition.custom("languages", "Languages", CustomFieldType.MULTI_SELECT, true);
		entityManager.persist(field);
		var first = ProfileFieldOption.create(field, "English", 1, true);
		var archived = ProfileFieldOption.create(field, "Archived", 0, false);
		entityManager.persist(first);
		entityManager.persist(archived);
		entityManager.persist(PersonFieldVisibility.hidden(owner.getId(), field.getId()));
		entityManager.flush();
		UUID value = UUID.randomUUID();
		jdbc.update("INSERT INTO person_custom_field_value(id,person_id,definition_id,custom_value_type) VALUES(?,?,?,'MULTI_SELECT')", value, owner.getId(), field.getId());
		jdbc.update("INSERT INTO person_custom_field_value_option(id,value_id,definition_id,option_id) VALUES(?,?,?,?),(?,?,?,?)",
				UUID.randomUUID(), value, field.getId(), first.getId(), UUID.randomUUID(), value, field.getId(), archived.getId());
		jdbc.update("INSERT INTO person_photo(person_id,image_bytes,digest) VALUES(?,decode('010203','hex'),repeat('a',64))", owner.getId());
		jdbc.update("INSERT INTO user_identity(id,user_id,issuer,subject) VALUES(?,?,?,?)", UUID.randomUUID(), owner.getId(), "https://private-issuer.example", "secret-subject");
		owner.replaceProfile("  Exact Name  ", "Supplier");

		var state = reader.readCurrent();
		var person = state.people().getFirst();
		assertThat(reader.readPerson(owner)).isEqualTo(person);
		assertThat(person.id()).isEqualTo(owner.getId());
		assertThat(person.fullName()).isEqualTo("  Exact Name  ");
		assertThat(jdbc.queryForObject("SELECT full_name FROM app_user WHERE id=?", String.class, owner.getId())).isEqualTo("  Exact Name  ");
		assertThat(person.supplierName()).isEqualTo("Supplier");
		assertThat(person.roles()).containsExactlyInAnyOrder(UserRole.ADMIN, UserRole.USER);
		assertThat(person.profile().preferredName()).isEqualTo("Ada");
		assertThat(person.profile().phoneDigits()).isEqualTo("4412345");
		assertThat(person.profile().skills()).containsExactly("Java", "SQL");
		assertThat(person.profile().links().getFirst().label()).isEqualTo("Website");
		assertThat(person.hiddenFields()).containsExactly(new OrganisationHistoryState.HiddenField(field.getId()));
		assertThat(person.customValues()).containsExactly(new CustomProfileValue.MultiSelect(field.getId(), List.of(first.getId(), archived.getId())));
		assertThat(person.photo()).isEqualTo(new OrganisationHistoryState.PhotoDigest("a".repeat(64)));
		assertThat(state.fieldDefinitions()).anySatisfy(definition -> {
			assertThat(definition.id()).isEqualTo(field.getId());
			assertThat(definition.options()).hasSize(2).anySatisfy(option -> { assertThat(option.id()).isEqualTo(archived.getId()); assertThat(option.active()).isFalse(); });
		});
		assertThat(state.positions()).hasSize(1);
		assertThat(state.jobRoles()).hasSize(1);
		String encoded = codec.encode(state);
		assertThat(encoded).doesNotContain("private-issuer", "secret-subject", "image_bytes", "row_version", "AQID");
		assertThat(codec.decode(encoded)).isEqualTo(state);
		entityManager.clear();
		assertThat(codec.encode(reader.readCurrent())).isEqualTo(encoded);
	}

	@Test
	void incompleteSetupCannotBecomeAHistoricalState() {
		assertThatThrownBy(reader::readCurrent).isInstanceOf(IllegalStateException.class);
	}

	@ParameterizedTest
	@MethodSource("customValues")
	void codecPreservesEveryCustomValueType(CustomProfileValue value) {
		UUID id = value.definitionId();
		var options = value.type() == CustomFieldType.SINGLE_SELECT || value.type() == CustomFieldType.MULTI_SELECT
				? List.of(new OrganisationHistoryState.FieldOption(new UUID(0, 3), "Choice", 0, false))
				: List.<OrganisationHistoryState.FieldOption>of();
		var field = new OrganisationHistoryState.FieldDefinition(id, "example", ProfileFieldOrigin.CUSTOM, null, value.type(),
				"Example", null, "CUSTOM", 0, false, true, false, false, false, false, options);
		var person = new OrganisationHistoryState.Person(new UUID(0, 1), "Person", EmailAddress.of("person@example.com"), null, null,
				Set.of(UserRole.USER), UserOnboardingState.PROVISIONED, null, List.of(value), List.of(), null);
		var state = new OrganisationHistoryState(new OrganisationHistoryState.CompletedSetup(person.id(), new UUID(0, 2), null),
				List.of(person), List.of(), List.of(), List.of(), List.of(field));
		assertThat(codec.decode(codec.encode(state))).isEqualTo(state);
	}

	static Stream<CustomProfileValue> customValues() {
		UUID id = new UUID(0, 10);
		return Stream.of(new CustomProfileValue.ShortText(id, "Short"), new CustomProfileValue.LongText(id, "Long"),
				new CustomProfileValue.Decimal(id, "123.45"), new CustomProfileValue.BooleanValue(id, false),
				new CustomProfileValue.CalendarDate(id, LocalDate.of(2026, 12, 2)), new CustomProfileValue.HttpsUrl(id, "https://example.com"),
				new CustomProfileValue.Email(id, "example@example.com"), new CustomProfileValue.Phone(id, "+44 12345", "4412345"),
				new CustomProfileValue.SingleSelect(id, new UUID(0, 3)), new CustomProfileValue.MultiSelect(id, List.of(new UUID(0, 3))));
	}

	@Test
	void codecRejectsUnknownMissingMalformedVersionedAndCoercedState() {
		completeSetup();
		String encoded = codec.encode(reader.readCurrent());
		var json = JsonMapper.builder().build();
		var root = (ObjectNode) json.readTree(encoded);
		assertThat(root.get("schemaVersion").asInt()).isEqualTo(1);
		for (String property : List.of("state", "schemaVersion")) {
			var missing = root.deepCopy(); missing.remove(property);
			assertThatThrownBy(() -> codec.decode(missing.toString())).isInstanceOf(IllegalArgumentException.class);
		}
		var unknown = root.deepCopy(); unknown.put("extra", true);
		assertThatThrownBy(() -> codec.decode(unknown.toString())).isInstanceOf(IllegalArgumentException.class);
		var nestedUnknown = root.deepCopy(); ((ObjectNode) nestedUnknown.get("state")).put("extra", true);
		assertThatThrownBy(() -> codec.decode(nestedUnknown.toString())).isInstanceOf(IllegalArgumentException.class);
		var version = root.deepCopy(); version.put("schemaVersion", 2);
		assertThatThrownBy(() -> codec.decode(version.toString())).isInstanceOf(IllegalArgumentException.class);
		var numericName = root.deepCopy(); ((ObjectNode) numericName.get("state").get("people").get(0)).put("fullName", 42);
		assertThatThrownBy(() -> codec.decode(numericName.toString())).isInstanceOf(IllegalArgumentException.class);
		for (String malformed : List.of("null", "[]", "{", encoded + " {}", encoded.replace("\"schemaVersion\":1", "\"schemaVersion\":1,\"schemaVersion\":1"))) {
			assertThatThrownBy(() -> codec.decode(malformed)).isInstanceOf(IllegalArgumentException.class);
		}
		assertThatThrownBy(() -> codec.decode(" ".repeat(OrganisationHistoryStore.MAX_CHECKPOINT_BYTES + 1))).isInstanceOf(IllegalArgumentException.class);
	}

	private User completeSetup() {
		var owner = users.save(User.provision("Initial owner", EmailAddress.of("owner@example.com"), Set.of(UserRole.USER)));
		setupService.claimFirstLogin(owner);
		workflow.createJobRole(owner.getId(), new JobRoleRequest("Engineer"));
		workflow.skipTeam(owner.getId());
		workflow.completeProfile(owner.getId(), new UserProfileCommand("Owner", null, null, UUID.randomUUID(), null));
		return owner;
	}
}

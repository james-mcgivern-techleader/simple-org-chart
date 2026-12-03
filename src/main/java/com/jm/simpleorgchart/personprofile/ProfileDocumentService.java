package com.jm.simpleorgchart.personprofile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.profilefield.ProfileFieldCatalogue;
import com.jm.simpleorgchart.profilefield.ProfileFieldOption;
import com.jm.simpleorgchart.profilefield.ProfileFieldOptionRepository;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.history.OrganisationChangeContext;

@Service
@Transactional(readOnly = true)
public class ProfileDocumentService {
	private final PersonProfileService profiles;
	private final PersonPhotoRepository photos;
	private final CustomProfileValueService custom;
	private final ProfileFieldCatalogue catalogue;
	private final ProfileFieldOptionRepository options;
	public ProfileDocumentService(PersonProfileService profiles, CustomProfileValueService custom,
			ProfileFieldCatalogue catalogue, ProfileFieldOptionRepository options, PersonPhotoRepository photos) {
		this.photos = photos;
		this.profiles = profiles;
		this.custom = custom;
		this.catalogue = catalogue;
		this.options = options;
	}
	public ProfileDocumentResponse read(User user, Position position) {
		var profile = profiles.read(user.getId());
		List<ProfileDocumentResponse.Definition> definitions = new ArrayList<>();
		Map<UUID, Set<UUID>> activeOptions = new HashMap<>();
		for (var definition : catalogue.listActive()) {
			var choices = options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(definition.getId()).stream()
					.filter(ProfileFieldOption::isActive).map(option -> new ProfileDocumentResponse.Option(option.getId(),option.getLabel(),option.getDisplayOrder(),option.getVersion())).toList();
			activeOptions.put(definition.getId(), choices.stream().map(ProfileDocumentResponse.Option::id).collect(java.util.stream.Collectors.toSet()));
			definitions.add(new ProfileDocumentResponse.Definition(definition.getId(),definition.getStableKey(),definition.getLabel(),definition.getHelpText(),
					definition.getDisplaySection(),definition.getDisplayOrder(),definition.getOrigin(),definition.getSystemFieldShape(),definition.getCustomFieldType(),
					definition.isUserHideable(),profile.hiddenDefinitionIds().contains(definition.getId()),definition.getVersion(),choices));
		}
		List<CustomProfileValue> values = new ArrayList<>();
		for (var value : custom.listAllValues(user.getId())) {
			Set<UUID> allowed = activeOptions.get(value.definitionId());
			if (allowed == null) continue;
			switch(value) {
				case CustomProfileValue.SingleSelect single -> { if (allowed.contains(single.optionId())) values.add(single); }
				case CustomProfileValue.MultiSelect multi -> {
					var ids=multi.optionIds().stream().filter(allowed::contains).toList();
					if (!ids.isEmpty()) values.add(new CustomProfileValue.MultiSelect(multi.definitionId(),ids));
				}
				default -> values.add(value);
			}
		}
		var standard = new StandardProfileCommand(profile.preferredName(),profile.pronouns(),profile.location(),profile.timeZone(),profile.phone(),
				profile.workingPattern(),profile.responsibilities(),profile.skills(),profile.expertise(),profile.links().stream()
				.map(link -> new StandardProfileCommand.Link(link.id(),link.type(),link.label(),link.url())).toList());
		return new ProfileDocumentResponse(standard,List.copyOf(values),List.copyOf(definitions),profile.hiddenDefinitionIds().stream().sorted().toList(),
				profile.version(),user.getVersion(),position == null ? null : position.getVersion(), photos.existsById(user.getId()) ? "/api/profile/photo" : null);
	}
	public List<CustomProfileValueCommand> validate(UUID personId, ProfileDocumentRequest request, String supplierName) {
		var commands=request.customValues().stream().map(CustomValueRequest::toCommand).toList();
		custom.validateActiveValues(personId,commands);
		profiles.validateDocument(personId,request.standard(),request.hiddenDefinitionIds(),populated(commands),supplierName);
		return commands;
	}
	@Transactional
	public void replace(OrganisationChangeContext context, UUID personId, ProfileDocumentRequest request, List<CustomProfileValueCommand> commands, long version, String supplierName) {
		// Empty multi-select is absence. Omitting it preserves archived choices without creating an empty row.
		custom.replaceActiveValues(context, personId, commands.stream()
				.filter(command -> !(command instanceof CustomProfileValueCommand.MultiSelect multi) || !multi.optionIds().isEmpty()).toList());
		profiles.replaceDocument(context,personId,request.standard(),request.hiddenDefinitionIds(),version,populated(commands),supplierName);
	}
	private static Set<UUID> populated(List<CustomProfileValueCommand> commands) {
		return commands.stream().filter(c -> !(c instanceof CustomProfileValueCommand.MultiSelect m) || !m.optionIds().isEmpty())
				.map(CustomProfileValueCommand::definitionId).collect(java.util.stream.Collectors.toSet());
	}
}

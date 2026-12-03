package com.jm.simpleorgchart.user;

import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.personprofile.PersonProfileService;
import com.jm.simpleorgchart.personprofile.ProfileDocumentService;
import com.jm.simpleorgchart.personprofile.ProfileEtag;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionCommand;
import com.jm.simpleorgchart.position.PositionService;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.history.event.PersonHistoryEvent;
import java.util.Map;

@Service
@Transactional(readOnly = true)
public class UserProfileService {

	private final DirectorySearchRefreshService searchRefresh;
	private final ProfileDocumentService documents;
	private final PersonProfileService profiles;
	private final EntityManager entityManager;

	private final UserRepository userRepository;
	private final PositionService positionService;
	private final OrganisationWriteGuard organisationWriteGuard;
	private final PersonHistorySnapshotReader history;

	public UserProfileService(
			UserRepository userRepository,
			PositionService positionService,
			OrganisationWriteGuard organisationWriteGuard,
			DirectorySearchRefreshService searchRefresh,
			ProfileDocumentService documents,
			PersonProfileService profiles,
			EntityManager entityManager, PersonHistorySnapshotReader history) {
		this.history=history;
		this.documents = documents;
		this.profiles = profiles;
		this.entityManager = entityManager;
		this.searchRefresh = searchRefresh;
		this.userRepository = userRepository;
		this.positionService = positionService;
		this.organisationWriteGuard = organisationWriteGuard;
	}

	@Transactional
	public UserProfileResponse get(UUID userId) {
		organisationWriteGuard.lock();
		profiles.getOrCreate(userId);
		return document(getUser(userId));
	}

	@Transactional
	public UserProfileResponse update(OrganisationChangeContext context, UUID userId, UserProfileRequest request, String ifMatch) {
		String expected = ProfileEtag.require(ifMatch);
		organisationWriteGuard.lock(context);
		User user = getUser(userId);
		UserProfileResponse before = document(user);
		if (!expected.equals(ProfileEtag.of(before))) {
			throw new ProfileEtag.StaleProfile();
		}
		// Validate every command before mutating a managed position, user, profile, or custom value.
		if (request.fullName() == null || request.fullName().isBlank() || request.fullName().length() > 200) throw new IllegalArgumentException("Full name is required and must not exceed 200 characters");
		positionService.validateReplacement(user.getPositionId(),new PositionCommand(request.managerPositionId(),request.teamId(),request.jobRoleId()));
		var commands = documents.validate(userId,request.profile(),request.supplierName());
		update(context,userId,request.toCommand());
		documents.replace(context,userId,request.profile(),commands,before.profile().version(),request.supplierName());
		entityManager.flush();
		UserProfileResponse after = document(user);
		if (!before.equals(after)) {
			// Custom-only and structure-only edits also advance the profile aggregate's revision.
			if (before.profile().version() == after.profile().version()) profiles.touch(context,userId);
			searchRefresh.refreshPersonAndReports(userId,before.positionId());
			entityManager.flush();
			after = document(user);
		}
		return after;
	}

	private UserProfileResponse document(User user) {
		Position position = user.getPositionId() == null ? null : positionService.get(user.getPositionId());
		return UserProfileResponse.from(user,position).withProfile(documents.read(user,position));
	}

	@Transactional
	public UserProfileResponse update(OrganisationChangeContext context, UUID userId, UserProfileCommand command) {
		OrganisationWrite write = organisationWriteGuard.lock(context);
		User user = getUser(userId);
		var before=history.read(user);
		UUID oldPositionId = user.getPositionId();
		Position position;
		if (user.getPositionId() == null) {
			position = positionService.create(context,new PositionCommand(
					command.managerPositionId(), command.teamId(), command.jobRoleId()));
			user.assignPosition(position.getId());
		}
		else {
			position = positionService.replace(context,user.getPositionId(), new PositionCommand(
					command.managerPositionId(), command.teamId(), command.jobRoleId()));
		}

		boolean userChanged = !user.hasEffectiveProfile(command.fullName(), command.supplierName())
				|| !user.isProfileComplete();
		if (userChanged) {
			user.replaceProfile(command.fullName(), command.supplierName());
			user.completeProfile();
		}
		userRepository.flush();
		var positioned=new OrganisationHistoryState.Person(before.id(),before.fullName(),before.email(),user.getPositionId(),before.supplierName(),before.roles(),before.onboardingState(),before.profile(),before.customValues(),before.hiddenFields(),before.photo());
		if(!before.equals(positioned))write.record(new PersonHistoryEvent.PositionChanged(before,positioned,Map.of("previousReferenceDisplayName","","currentReferenceDisplayName",position.getJobRole().getName())));
		var detailed=new OrganisationHistoryState.Person(positioned.id(),user.getFullName(),user.getEmail(),positioned.positionId(),user.getSupplierName(),positioned.roles(),positioned.onboardingState(),positioned.profile(),positioned.customValues(),positioned.hiddenFields(),positioned.photo());
		if(!positioned.equals(detailed))write.record(new PersonHistoryEvent.DetailsChanged(positioned,detailed,Map.of()));
		var completed=new OrganisationHistoryState.Person(detailed.id(),detailed.fullName(),detailed.email(),detailed.positionId(),detailed.supplierName(),detailed.roles(),user.getOnboardingState(),detailed.profile(),detailed.customValues(),detailed.hiddenFields(),detailed.photo());
		if(!detailed.equals(completed))write.record(new PersonHistoryEvent.OnboardingChanged(detailed,completed,Map.of()));
		if (userChanged || oldPositionId == null) searchRefresh.refreshPersonAndReports(userId, oldPositionId);
		return UserProfileResponse.from(user, position);
	}

	/** Initial owner profile belongs to the revision-zero baseline. */
	@Transactional
	public UserProfileResponse completeDuringSetup(UUID userId, UserProfileCommand command) {
		var write=organisationWriteGuard.lock();User user=getUser(userId);UUID old=user.getPositionId();
		write.requireSetupOwner(userId,com.jm.simpleorgchart.setup.SetupStep.PROFILE);
		Position position=old==null?positionService.createDuringSetup(userId,new PositionCommand(command.managerPositionId(),command.teamId(),command.jobRoleId()))
				:positionService.replaceDuringSetup(userId,old,new PositionCommand(command.managerPositionId(),command.teamId(),command.jobRoleId()));
		if(old==null)user.assignPosition(position.getId());
		if(!user.hasEffectiveProfile(command.fullName(),command.supplierName()) || !user.isProfileComplete()) {
			user.replaceProfile(command.fullName(),command.supplierName());user.completeProfile();
		}
		userRepository.flush();searchRefresh.refreshPersonAndReports(userId,old);return UserProfileResponse.from(user,position);
	}

	private User getUser(UUID userId) {
		return userRepository.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
	}

}

package com.jm.simpleorgchart.team;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;

import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;

@Service
@Transactional(readOnly = true)
public class TeamService {

	private final TeamRepository repository;
	private final PositionRepository positionRepository;
	private final OrganisationWriteGuard organisationWriteGuard;

	public TeamService(
			TeamRepository repository,
			PositionRepository positionRepository,
			OrganisationWriteGuard organisationWriteGuard) {
		this.repository = repository;
		this.positionRepository = positionRepository;
		this.organisationWriteGuard = organisationWriteGuard;
	}

	@Transactional
	public Team create(String name, String colour) {
		organisationWriteGuard.lock().markChanged();
		String normalizedName = name.strip();
		if (repository.existsByNameIgnoreCase(normalizedName)) {
			throw new DuplicateTeamNameException(normalizedName);
		}
		return repository.save(Team.create(normalizedName, colour));
	}

	public Team get(UUID id) {
		return repository.findById(id).orElseThrow(() -> new TeamNotFoundException(id));
	}

	public List<Team> list() {
		return repository.findAllByOrderByIdAsc();
	}

	public List<TeamListItem> listWithTeamSize() {
		return repository.findAllWithTeamSize().stream()
				.map(item -> new TeamListItem(item.getTeam(), item.getTeamSize()))
				.toList();
	}

	public List<Team> search(TeamSearchQuery query) {
		return repository.searchByName(query.escapedLikeValue());
	}

	@Transactional
	public Team replace(UUID id, String name, String colour) {
		organisationWriteGuard.lock().markChanged();
		Team team = get(id);
		String normalizedName = name.strip();
		if (repository.existsByNameIgnoreCaseAndIdNot(normalizedName, id)) {
			throw new DuplicateTeamNameException(normalizedName);
		}
		team.updateDetails(normalizedName, colour);
		return team;
	}

	@Transactional
	public void delete(UUID id) {
		organisationWriteGuard.lock().markChanged();
		Team team = get(id);
		if (positionRepository.existsByTeamId(id)) {
			throw new TeamInUseException(id);
		}
		try {
			repository.delete(team);
			repository.flush();
		}
		catch (DataIntegrityViolationException exception) {
			if (causeContains(exception, "fk_org_position_team")) {
				throw new TeamInUseException(id);
			}
			throw exception;
		}
	}

	private static boolean causeContains(Throwable throwable, String value) {
		Throwable current = throwable;
		while (current != null) {
			if (current.getMessage() != null && current.getMessage().contains(value)) {
				return true;
			}
			current = current.getCause();
		}
		return false;
	}
}

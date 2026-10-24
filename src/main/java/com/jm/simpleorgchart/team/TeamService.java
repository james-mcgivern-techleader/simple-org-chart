package com.jm.simpleorgchart.team;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class TeamService {

	private final TeamRepository repository;

	public TeamService(TeamRepository repository) {
		this.repository = repository;
	}

	@Transactional
	public Team create(String name, String colour) {
		if (repository.existsByNameIgnoreCase(name)) {
			throw new DuplicateTeamNameException(name);
		}
		return repository.save(Team.create(name, colour));
	}

	public Team get(UUID id) {
		return repository.findById(id).orElseThrow(() -> new TeamNotFoundException(id));
	}

	public List<Team> list() {
		return repository.findAllByOrderByIdAsc();
	}

	public List<Team> search(TeamSearchQuery query) {
		return repository.searchByName(query.escapedLikeValue());
	}

	@Transactional
	public Team replace(UUID id, String name, String colour) {
		Team team = get(id);
		if (repository.existsByNameIgnoreCaseAndIdNot(name, id)) {
			throw new DuplicateTeamNameException(name);
		}
		team.updateDetails(name, colour);
		return team;
	}

	@Transactional
	public void delete(UUID id) {
		repository.delete(get(id));
	}
}

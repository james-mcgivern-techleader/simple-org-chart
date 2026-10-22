package com.jm.simpleorgchart.devdata;

import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserCommand;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserService;

@Component
@Profile("dev")
public class DevDataSeeder implements ApplicationRunner {

	private static final Logger LOGGER = LoggerFactory.getLogger(DevDataSeeder.class);

	private final TeamRepository teamRepository;
	private final JobRoleRepository jobRoleRepository;
	private final UserRepository userRepository;
	private final TeamService teamService;
	private final JobRoleService jobRoleService;
	private final UserService userService;

	public DevDataSeeder(
			TeamRepository teamRepository,
			JobRoleRepository jobRoleRepository,
			UserRepository userRepository,
			TeamService teamService,
			JobRoleService jobRoleService,
			UserService userService) {
		this.teamRepository = teamRepository;
		this.jobRoleRepository = jobRoleRepository;
		this.userRepository = userRepository;
		this.teamService = teamService;
		this.jobRoleService = jobRoleService;
		this.userService = userService;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments arguments) {
		long userCount = userRepository.count();
		long teamCount = teamRepository.count();
		long jobRoleCount = jobRoleRepository.count();
		if (userCount != 0 || teamCount != 0 || jobRoleCount != 0) {
			LOGGER.info(
					"Skipping development data seed because domain tables are not empty "
							+ "(users={}, teams={}, jobRoles={})",
					userCount,
					teamCount,
					jobRoleCount);
			return;
		}

		JobRole cto = jobRoleService.create("CTO");
		JobRole engineeringManager = jobRoleService.create("Engineering Manager");
		jobRoleService.create("Tech Team Lead");

		Team teamA = teamService.create("Team A", "#2563eb");
		Team teamB = teamService.create("Team B", "#16a34a");
		teamService.create("Team C", "#d97706");

		User alex = userService.create(new UserCommand(
				"Alex Morgan",
				"alex.morgan@example.test",
				null,
				null,
				cto.getId(),
				Set.of(UserRole.USER)));
		userService.create(new UserCommand(
				"Sam Taylor",
				"sam.taylor@example.test",
				alex.getId(),
				teamA.getId(),
				engineeringManager.getId(),
				Set.of(UserRole.USER)));
		userService.create(new UserCommand(
				"Jordan Lee",
				"jordan.lee@example.test",
				alex.getId(),
				teamB.getId(),
				engineeringManager.getId(),
				Set.of(UserRole.USER)));

		LOGGER.info("Created development seed data (users=3, teams=3, jobRoles=3)");
	}
}

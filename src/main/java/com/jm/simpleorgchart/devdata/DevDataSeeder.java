package com.jm.simpleorgchart.devdata;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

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
        JobRole techTeamLead = jobRoleService.create("Tech Team Lead");
        JobRole engineer = jobRoleService.create("Engineer");

        Team teamA = teamService.create("Team A", "#2563eb");
        Team teamB = teamService.create("Team B", "#16a34a");
        Team teamC = teamService.create("Team C", "#d97706");

        User alex = userService.create(new UserCommand(
                "Alex Morgan",
                "alex.morgan@example.test",
                null,
                null,
                cto.getId(),
                Set.of(UserRole.USER)));

        User sam = createUser("Sam Taylor","sam.taylor@example.test", alex, teamA, engineeringManager);
        User jordan = createUser("Jordan Lee","jordan.lee@example.test", alex, teamB, engineeringManager);

        User priya = createUser("Priya Shah", "priya.shah@example.test", sam, teamA, techTeamLead);
        User marcus = createUser("Marcus Chen", "marcus.chen@example.test", sam, teamA, techTeamLead);
        User elena = createUser("Elena Garcia", "elena.garcia@example.test", jordan, teamB, techTeamLead);
        User noah = createUser("Noah Williams", "noah.williams@example.test", jordan, teamB, techTeamLead);

        createUser("Aisha Patel", "aisha.patel@example.test", priya, teamA, engineer);
        createUser("Ben Carter", "ben.carter@example.test", priya, teamA, engineer);
        createUser("Chloe Martin", "chloe.martin@example.test", priya, teamA, engineer);

        createUser("Daniel Kim", "daniel.kim@example.test", marcus, teamA, engineer);
        createUser("Eva Brown", "eva.brown@example.test", marcus, teamA, engineer);
        createUser("Felix Johnson", "felix.johnson@example.test", marcus, teamA, engineer);

        createUser("Grace Wilson", "grace.wilson@example.test", elena, teamB, engineer);
        createUser("Hugo Silva", "hugo.silva@example.test", elena, teamB, engineer);
        createUser("Isla Thompson", "isla.thompson@example.test", elena, teamB, engineer);

        createUser("Jack Robinson", "jack.robinson@example.test", noah, teamB, engineer);
        createUser("Kira Ahmed", "kira.ahmed@example.test", noah, teamB, engineer);
        createUser("Liam Davis", "liam.davis@example.test", noah, teamB, engineer);

        LOGGER.info("Created development seed data (users=19, teams=3, jobRoles=4)");
    }

    private User createUser(String fullName, String email, User manager, Team team, JobRole jobRole) {
        return userService.create(new UserCommand(
                fullName,
                email,
                manager.getId(),
                team.getId(),
                jobRole.getId(),
                Set.of(UserRole.USER)));
    }
}

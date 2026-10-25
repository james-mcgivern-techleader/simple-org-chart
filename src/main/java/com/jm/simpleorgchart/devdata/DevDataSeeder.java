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
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

@Component
@Profile("dev")
@ConditionalOnProperty(name = "app.dev-data.enabled", havingValue = "true")
public class DevDataSeeder implements ApplicationRunner {

    private static final long PRODUCT_TEAM_SHUFFLE_SEED = 20261024L;
    private static final List<String> PRODUCT_EMAILS = List.of(
            "taylor.brooks@example.test",
            "morgan.reed@example.test",
            "casey.nguyen@example.test",
            "riley.cooper@example.test",
            "avery.singh@example.test",
            "cameron.price@example.test",
            "maya.lewis@example.test",
            "leo.walker@example.test",
            "nina.scott@example.test",
            "owen.hall@example.test",
            "sofia.young@example.test",
            "ethan.king@example.test",
            "zoe.baker@example.test",
            "lucas.green@example.test",
            "amara.nelson@example.test",
            "milo.adams@example.test",
            "layla.evans@example.test",
            "theo.turner@example.test");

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

        JobRole ceo = jobRoleService.create("CEO");
        JobRole cto = jobRoleService.create("CTO");
        JobRole cpo = jobRoleService.create("CPO");
        JobRole engineeringManager = jobRoleService.create("Engineering Manager");
        JobRole techTeamLead = jobRoleService.create("Tech Team Lead");
        JobRole engineer = jobRoleService.create("Engineer");
        JobRole principalProductManager = jobRoleService.create("Principal Product Manager");
        JobRole seniorProductManager = jobRoleService.create("Senior Product Manager");
        JobRole productManager = jobRoleService.create("Product Manager");

        Team teamA = teamService.create("Team A", "#2563eb");
        Team teamB = teamService.create("Team B", "#16a34a");
        Team teamC = teamService.create("Team C", "#d97706");

        Map<String, Team> productTeams = productTeamAssignments(teamA, teamB, teamC);

        User jamie = createExecutive("Jamie Rivera", "jamie.rivera@example.test", null, ceo);
        User alex = createExecutive("Alex Morgan", "alex.morgan@example.test", jamie, cto);
        User robin = createExecutive("Robin Bennett", "robin.bennett@example.test", jamie, cpo);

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

        User taylor = createProductUser(
                "Taylor Brooks", "taylor.brooks@example.test", robin, productTeams, principalProductManager);
        User morgan = createProductUser(
                "Morgan Reed", "morgan.reed@example.test", robin, productTeams, principalProductManager);

        User casey = createProductUser(
                "Casey Nguyen", "casey.nguyen@example.test", taylor, productTeams, seniorProductManager);
        User riley = createProductUser(
                "Riley Cooper", "riley.cooper@example.test", taylor, productTeams, seniorProductManager);
        User avery = createProductUser(
                "Avery Singh", "avery.singh@example.test", morgan, productTeams, seniorProductManager);
        User cameron = createProductUser(
                "Cameron Price", "cameron.price@example.test", morgan, productTeams, seniorProductManager);

        createProductUser("Maya Lewis", "maya.lewis@example.test", casey, productTeams, productManager);
        createProductUser("Leo Walker", "leo.walker@example.test", casey, productTeams, productManager);
        createProductUser("Nina Scott", "nina.scott@example.test", casey, productTeams, productManager);

        createProductUser("Owen Hall", "owen.hall@example.test", riley, productTeams, productManager);
        createProductUser("Sofia Young", "sofia.young@example.test", riley, productTeams, productManager);
        createProductUser("Ethan King", "ethan.king@example.test", riley, productTeams, productManager);

        createProductUser("Zoe Baker", "zoe.baker@example.test", avery, productTeams, productManager);
        createProductUser("Lucas Green", "lucas.green@example.test", avery, productTeams, productManager);
        createProductUser("Amara Nelson", "amara.nelson@example.test", avery, productTeams, productManager);

        createProductUser("Milo Adams", "milo.adams@example.test", cameron, productTeams, productManager);
        createProductUser("Layla Evans", "layla.evans@example.test", cameron, productTeams, productManager);
        createProductUser("Theo Turner", "theo.turner@example.test", cameron, productTeams, productManager);

        LOGGER.info("Created development seed data (users=39, teams=3, jobRoles=9)");
    }

    private Map<String, Team> productTeamAssignments(Team teamA, Team teamB, Team teamC) {
        List<String> shuffledEmails = new ArrayList<>(PRODUCT_EMAILS);
        Collections.shuffle(shuffledEmails, new Random(PRODUCT_TEAM_SHUFFLE_SEED));
        List<Team> teams = List.of(teamA, teamB, teamC);
        Map<String, Team> assignments = new LinkedHashMap<>();
        for (int index = 0; index < shuffledEmails.size(); index++) {
            assignments.put(shuffledEmails.get(index), teams.get(index % teams.size()));
        }
        return Map.copyOf(assignments);
    }

    private User createExecutive(String fullName, String email, User manager, JobRole jobRole) {
        return userService.create(new UserCommand(
                fullName,
                email,
                manager == null ? null : manager.getId(),
                null,
                jobRole.getId(),
                Set.of(UserRole.USER)));
    }

    private User createProductUser(
            String fullName,
            String email,
            User manager,
            Map<String, Team> productTeams,
            JobRole jobRole) {
        return createUser(fullName, email, manager, productTeams.get(email), jobRole);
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

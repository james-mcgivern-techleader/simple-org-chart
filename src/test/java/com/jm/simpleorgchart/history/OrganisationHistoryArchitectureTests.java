package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.assertThat;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class OrganisationHistoryArchitectureTests {
    @Test void productionRevisionAdvancementHasOneRecorderBoundaryAndNoLegacyApi() throws Exception {
        var root=Path.of("src/main/java/com/jm/simpleorgchart");var violations=new ArrayList<String>();
        try(var files=Files.walk(root)){
            for(var file:files.filter(p->p.toString().endsWith(".java")).toList()){
                String relative=root.relativize(file).toString();String source=Files.readString(file);
                if(source.contains("markChanged("))violations.add(relative+": legacy revision API");
                if(source.contains(".advanceOrganisationRevision(")&&!relative.equals("setup/OrganisationWriteGuard.java"))violations.add(relative+": direct revision mutation");
                if(source.contains("organisation_revision")&&source.matches("(?s).*(?i:UPDATE\\s+application_setup|SET\\s+organisation_revision).*"))violations.add(relative+": SQL revision bypass");
            }
        }
        assertThat(violations).isEmpty();
    }
}

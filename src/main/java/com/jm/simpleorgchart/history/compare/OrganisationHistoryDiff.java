package com.jm.simpleorgchart.history.compare;

import java.util.List;
import java.util.UUID;
import com.jm.simpleorgchart.history.api.HistoryReferenceResponse;

/** Public semantic differences, independent of the persistence event representation. */
public record OrganisationHistoryDiff(List<Change> changes,List<UUID> changedNodeIds) {
    public OrganisationHistoryDiff { changes=List.copyOf(changes);changedNodeIds=List.copyOf(changedNodeIds); }
    public enum Field {
        EXISTS, NAME, EMAIL, SUPPLIER, ROLES, ONBOARDING, POSITION, MANAGER, TEAM, JOB_ROLE, OCCUPANT, VACANCY,
        COLOUR, PROFILE_PRESENT, PREFERRED_NAME, PRONOUNS, LOCATION, TIME_ZONE, PHONE, WORKING_PATTERN,
        RESPONSIBILITIES, SKILLS, EXPERTISE, LINK_TYPE, LINK_URL, DISPLAY_ORDER, CUSTOM_VALUE, HIDDEN, PHOTO,
        STABLE_KEY, ORIGIN, SYSTEM_SHAPE, CUSTOM_TYPE, HELP_TEXT, DISPLAY_SECTION, ACTIVE, USER_HIDEABLE,
        KEY_LOCKED, TYPE_LOCKED, HIDEABILITY_LOCKED, DELETION_LOCKED
    }
    public enum ValueType { ABSENT, TEXT, BOOLEAN, INTEGER, TEXT_LIST, REFERENCE, REFERENCES, PHOTO_DIGEST,
        SHORT_TEXT, LONG_TEXT, DECIMAL, DATE, HTTPS_URL, EMAIL, PHONE, SINGLE_SELECT, MULTI_SELECT }
    public record Value(ValueType type,List<String> values,List<HistoryReferenceResponse> references) {
        public Value {values=List.copyOf(values);references=List.copyOf(references);}
    }
    public record Change(String id,String subjectType,UUID subjectId,UUID facetId,Field field,boolean structural,
            String previousLabel,String currentLabel,String previousFacetLabel,String currentFacetLabel,Value previous,Value current) { }
}

package com.jm.simpleorgchart.history;

import static com.jm.simpleorgchart.history.OrganisationHistoryLiveApplier.*;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;
import com.jm.simpleorgchart.id.UuidV7Generator;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Narrow relational writer for validated history facets, including archived and stable-ID restoration. */
@Repository
@Transactional(propagation=Propagation.MANDATORY)
public class OrganisationHistoryLiveRepository {
    private final JdbcTemplate jdbc;
    public OrganisationHistoryLiveRepository(JdbcTemplate jdbc){this.jdbc=jdbc;}
    void lockChanged(OrganisationHistoryState before,OrganisationHistoryState after){
        lock("team","id",changed(index(before.teams(),Team::id),index(after.teams(),Team::id)));
        lock("job_role","id",changed(index(before.jobRoles(),JobRole::id),index(after.jobRoles(),JobRole::id)));
        lock("org_position","id",changed(index(before.positions(),Position::id),index(after.positions(),Position::id)));
        var people=changed(index(before.people(),Person::id),index(after.people(),Person::id));
        lock("app_user","id",people);lock("person_profile","person_id",people);
        lock("person_custom_field_value","person_id",people);lock("person_field_visibility","person_id",people);lock("person_photo","person_id",people);
        var fields=changed(index(before.fieldDefinitions(),FieldDefinition::id),index(after.fieldDefinitions(),FieldDefinition::id));
        lock("profile_field_definition","id",fields);lock("profile_field_option","definition_id",fields);
    }
    private void lock(String table,String column,Set<UUID> ids){for(var id:ids)jdbc.query("SELECT "+column+" FROM "+table+" WHERE "+column+"=? FOR UPDATE",rs->{},id);}
    void apply(OrganisationHistoryState before,OrganisationHistoryState after,Map<String,byte[]> photos){
        var oldPeople=index(before.people(),Person::id);var people=index(after.people(),Person::id);var changedPeople=changed(oldPeople,people);
        var oldFields=index(before.fieldDefinitions(),FieldDefinition::id);var fields=index(after.fieldDefinitions(),FieldDefinition::id);var changedFields=changed(oldFields,fields);
        var oldPositions=index(before.positions(),Position::id);var positions=index(after.positions(),Position::id);var changedPositions=changed(oldPositions,positions);
        // Defer only the already-deferrable occupancy constraint, allowing atomic swaps.
        jdbc.execute("SET CONSTRAINTS ux_app_user_position_id DEFERRED");
        // Unique keys may be exchanged or reused by a different UUID in the same semantic batch.
        // Private temporary keys exist only inside this transaction and are checked by final parity.
        releaseUniqueKeys(before,after);
        var valueRows=new HashMap<String,Row>();
        for(var id:changedPeople){var old=oldPeople.get(id);var next=people.get(id);if(old==null)continue;
            var oldValues=index(old.customValues(),CustomProfileValue::definitionId);var nextValues=next==null?Map.<UUID,CustomProfileValue>of():index(next.customValues(),CustomProfileValue::definitionId);
            for(var field:changed(oldValues,nextValues))if(oldValues.containsKey(field)){
                var row=jdbc.queryForObject("SELECT id,row_version FROM person_custom_field_value WHERE person_id=? AND definition_id=?",(rs,n)->new Row(rs.getObject(1,UUID.class),rs.getLong(2)),id,field);
                valueRows.put(id+":"+field,row);exact(jdbc.update("DELETE FROM person_custom_field_value WHERE id=? AND row_version=?",row.id(),row.version()));
            }
            var oldHidden=new HashSet<>(old.hiddenFields());var newHidden=next==null?Set.<HiddenField>of():new HashSet<>(next.hiddenFields());
            for(var hidden:oldHidden)if(!newHidden.contains(hidden)){
                var visibilityId=jdbc.queryForObject("SELECT id FROM person_field_visibility WHERE person_id=? AND field_definition_id=?",UUID.class,id,hidden.definitionId());
                deleteVersioned("person_field_visibility","id",visibilityId);
            }
            if(next==null||!Objects.equals(old.photo(),next.photo()))if(old.photo()!=null)exact(jdbc.update("DELETE FROM person_photo WHERE person_id=? AND digest=?",id,old.photo().sha256()));
        }
        // Remove option references above before deleting options/definitions below.
        for(var id:changedFields){var old=oldFields.get(id);var next=fields.get(id);if(old==null)continue;
            var nextOptions=next==null?Map.<UUID,FieldOption>of():index(next.options(),FieldOption::id);
            for(var option:old.options())if(!nextOptions.containsKey(option.id()))deleteVersioned("profile_field_option","id",option.id());
        }
        syncTeams(before,after);syncRoles(before,after);
        for(var id:changedFields)if(fields.containsKey(id))definition(oldFields.get(id),fields.get(id));
        for(var id:changedFields)if(fields.containsKey(id)){
            var old=oldFields.containsKey(id)?index(oldFields.get(id).options(),FieldOption::id):Map.<UUID,FieldOption>of();
            for(var option:fields.get(id).options())if(!Objects.equals(old.get(option.id()),option))option(id,old.get(option.id()),option);
        }
        // New reporting parents may appear later in canonical UUID order.
        for(var id:changedPositions)if(!oldPositions.containsKey(id)&&positions.containsKey(id)){var p=positions.get(id);exact(jdbc.update("INSERT INTO org_position(id,manager_position_id,team_id,job_role_id,row_version) VALUES(?,NULL,?,?,?)",id,p.teamId(),p.jobRoleId(),insertVersion("org_position",id)));}
        for(var id:changedPositions)if(positions.containsKey(id)){var p=positions.get(id);updateVersioned("org_position","id",id,"manager_position_id=?,team_id=?,job_role_id=?",p.managerPositionId(),p.teamId(),p.jobRoleId());}
        // Clear references among a group of deleted positions before deleting any of them.
        for(var id:changedPositions)if(!positions.containsKey(id))updateVersioned("org_position","id",id,"manager_position_id=NULL");
        for(var id:changedPeople){var old=oldPeople.get(id);var next=people.get(id);
            if(next==null){deleteVersioned("app_user","id",id);continue;}
            if(old==null)exact(jdbc.update("INSERT INTO app_user(id,full_name,email,position_id,supplier_name,onboarding_state,row_version) VALUES(?,?,?,?,?,?,?)",id,next.fullName(),next.email().value(),next.positionId(),next.supplierName(),next.onboardingState().name(),insertVersion("app_user",id)));
            else if(!shell(old).equals(shell(next)))updateVersioned("app_user","id",id,"full_name=?,email=?,position_id=?,supplier_name=?,onboarding_state=?",next.fullName(),next.email().value(),next.positionId(),next.supplierName(),next.onboardingState().name());
            if(old==null||!old.roles().equals(next.roles())){jdbc.update("DELETE FROM app_user_role WHERE user_id=?",id);for(var role:next.roles())exact(jdbc.update("INSERT INTO app_user_role(user_id,role) VALUES(?,?)",id,role.name()));}
            boolean facetChanged=old==null||!Objects.equals(old.profile(),next.profile())||!old.customValues().equals(next.customValues())||!old.hiddenFields().equals(next.hiddenFields())||!Objects.equals(old.photo(),next.photo());
            // Custom-only profiles have no profile row; their document ETag still needs a new generation.
            if(old!=null&&facetChanged&&next.profile()==null&&shell(old).equals(shell(next)))updateVersioned("app_user","id",id,"full_name=full_name");
            if(facetChanged)profile(id,old==null?null:old.profile(),next.profile());
            var oldValues=old==null?Map.<UUID,CustomProfileValue>of():index(old.customValues(),CustomProfileValue::definitionId);
            for(var value:next.customValues())if(!Objects.equals(oldValues.get(value.definitionId()),value))custom(id,value,valueRows.get(id+":"+value.definitionId()));
            var oldHidden=old==null?Set.<HiddenField>of():new HashSet<>(old.hiddenFields());
            for(var hidden:next.hiddenFields())if(!oldHidden.contains(hidden))exact(jdbc.update("INSERT INTO person_field_visibility(id,person_id,field_definition_id,visibility) VALUES(?,?,?,'HIDDEN_FROM_DIRECTORY')",UuidV7Generator.generate(),id,hidden.definitionId()));
            if(next.photo()!=null&&(old==null||!Objects.equals(old.photo(),next.photo())))exact(jdbc.update("INSERT INTO person_photo(person_id,image_bytes,digest) VALUES(?,?,?)",id,photos.get(next.photo().sha256()),next.photo().sha256()));
        }
        for(var id:changedPositions)if(!positions.containsKey(id))deleteVersioned("org_position","id",id);
        for(var id:changedFields)if(!fields.containsKey(id))deleteVersioned("profile_field_definition","id",id);
        for(var old:before.teams())if(after.teams().stream().noneMatch(t->t.id().equals(old.id())))exact(jdbc.update("DELETE FROM team WHERE id=?",old.id()));
        for(var old:before.jobRoles())if(after.jobRoles().stream().noneMatch(r->r.id().equals(old.id())))exact(jdbc.update("DELETE FROM job_role WHERE id=?",old.id()));
        jdbc.execute("SET CONSTRAINTS ux_app_user_position_id IMMEDIATE");
    }
    private Object shell(Person p){return com.jm.simpleorgchart.history.event.PersonHistoryEvent.PersonShell.of(p);}
    private void releaseUniqueKeys(OrganisationHistoryState before,OrganisationHistoryState after){
        var teams=index(after.teams(),Team::id);for(var old:before.teams())if(!teams.containsKey(old.id())||!old.name().equals(teams.get(old.id()).name()))temporary("team","name",old.id(),false,false);
        var roles=index(after.jobRoles(),JobRole::id);for(var old:before.jobRoles())if(!roles.containsKey(old.id())||!old.name().equals(roles.get(old.id()).name()))temporary("job_role","name",old.id(),false,false);
        var people=index(after.people(),Person::id);for(var old:before.people())if(!people.containsKey(old.id())||!old.email().equals(people.get(old.id()).email()))temporary("app_user","email",old.id(),true,true);
        var fields=index(after.fieldDefinitions(),FieldDefinition::id);
        for(var old:before.fieldDefinitions()){
            var next=fields.get(old.id());
            if(next==null||!old.stableKey().equals(next.stableKey()))temporary("profile_field_definition","stable_key",old.id(),true,false);
            if(next==null||!old.label().equals(next.label())||old.active()&&!next.active())temporary("profile_field_definition","label",old.id(),true,false);
            var options=next==null?Map.<UUID,FieldOption>of():index(next.options(),FieldOption::id);
            for(var option:old.options())if(options.containsKey(option.id())&&(!option.label().equals(options.get(option.id()).label())||option.active()&&!options.get(option.id()).active()))temporary("profile_field_option","label",option.id(),true,false);
        }
    }
    private void temporary(String table,String column,UUID id,boolean versioned,boolean email){
        String value="history-"+UuidV7Generator.generate()+(email?"@history.invalid":"");
        if(versioned)updateVersioned(table,"id",id,column+"=?",value);
        else exact(jdbc.update("UPDATE "+table+" SET "+column+"=? WHERE id=?",value,id));
    }
    private void syncTeams(OrganisationHistoryState before,OrganisationHistoryState after){var old=index(before.teams(),Team::id);for(var t:after.teams()){if(!old.containsKey(t.id()))exact(jdbc.update("INSERT INTO team(id,name,colour) VALUES(?,?,?)",t.id(),t.name(),t.colour()));else if(!old.get(t.id()).equals(t))exact(jdbc.update("UPDATE team SET name=?,colour=? WHERE id=?",t.name(),t.colour(),t.id()));}}
    private void syncRoles(OrganisationHistoryState before,OrganisationHistoryState after){var old=index(before.jobRoles(),JobRole::id);for(var r:after.jobRoles()){if(!old.containsKey(r.id()))exact(jdbc.update("INSERT INTO job_role(id,name) VALUES(?,?)",r.id(),r.name()));else if(!old.get(r.id()).equals(r))exact(jdbc.update("UPDATE job_role SET name=? WHERE id=?",r.name(),r.id()));}}
    private void definition(FieldDefinition old,FieldDefinition d){
        Object[] values={d.stableKey(),d.origin().name(),d.systemFieldShape()==null?null:d.systemFieldShape().name(),d.customFieldType()==null?null:d.customFieldType().name(),d.label(),d.helpText(),d.displaySection(),d.displayOrder(),d.active(),d.userHideable(),d.keyLocked(),d.typeLocked(),d.hideabilityLocked(),d.deletionLocked()};
        if(old==null)exact(jdbc.update("INSERT INTO profile_field_definition(stable_key,origin,system_field_shape,custom_field_type,label,help_text,display_section,display_order,active,user_hideable,key_locked,type_locked,hideability_locked,deletion_locked,id,row_version) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",concat(values,d.id(),insertVersion("profile_field_definition",d.id()))));
        else updateVersioned("profile_field_definition","id",d.id(),"stable_key=?,origin=?,system_field_shape=?,custom_field_type=?,label=?,help_text=?,display_section=?,display_order=?,active=?,user_hideable=?,key_locked=?,type_locked=?,hideability_locked=?,deletion_locked=?",values);
    }
    private void option(UUID definition,FieldOption old,FieldOption value){if(old==null)exact(jdbc.update("INSERT INTO profile_field_option(id,definition_id,label,display_order,active,row_version) VALUES(?,?,?,?,?,?)",value.id(),definition,value.label(),value.displayOrder(),value.active(),insertVersion("profile_field_option",value.id())));else updateVersioned("profile_field_option","id",value.id(),"label=?,display_order=?,active=?",value.label(),value.displayOrder(),value.active());}
    private void profile(UUID id,StandardProfile old,StandardProfile value){
        if(value==null){if(old!=null)deleteVersioned("person_profile","person_id",id);return;}
        Object[] values={value.preferredName(),value.pronouns(),value.location(),value.timeZone(),value.phone(),value.phoneDigits(),value.workingPattern(),value.responsibilities()};
        if(old==null)exact(jdbc.update("INSERT INTO person_profile(preferred_name,pronouns,location,time_zone,phone,phone_digits,working_pattern,responsibilities,person_id,row_version) VALUES(?,?,?,?,?,?,?,?,?,?)",concat(values,id,insertVersion("person_profile",id))));
        else updateVersioned("person_profile","person_id",id,"preferred_name=?,pronouns=?,location=?,time_zone=?,phone=?,phone_digits=?,working_pattern=?,responsibilities=?",values);
        if(Objects.equals(old,value))return;
        jdbc.update("DELETE FROM person_profile_skill WHERE person_id=?",id);jdbc.update("DELETE FROM person_profile_expertise WHERE person_id=?",id);jdbc.update("DELETE FROM person_profile_link WHERE person_id=?",id);
        for(int i=0;i<value.skills().size();i++)exact(jdbc.update("INSERT INTO person_profile_skill(person_id,display_order,value) VALUES(?,?,?)",id,i,value.skills().get(i)));
        for(int i=0;i<value.expertise().size();i++)exact(jdbc.update("INSERT INTO person_profile_expertise(person_id,display_order,value) VALUES(?,?,?)",id,i,value.expertise().get(i)));
        for(var link:value.links())exact(jdbc.update("INSERT INTO person_profile_link(id,person_id,link_type,label,url,display_order) VALUES(?,?,?,?,?,?)",link.id(),id,link.type().name(),link.label(),link.url(),link.displayOrder()));
    }
    private void custom(UUID person,CustomProfileValue value,Row previous){
        UUID id=previous==null?UuidV7Generator.generate():previous.id();long version=previous==null?0:Math.incrementExact(previous.version());
        String column;Object data;String digits=null;
        switch(value){
            case CustomProfileValue.ShortText v->{column="short_text_value";data=v.value();}
            case CustomProfileValue.LongText v->{column="long_text_value";data=v.value();}
            case CustomProfileValue.Decimal v->{column="decimal_value";data=new java.math.BigDecimal(v.value());}
            case CustomProfileValue.BooleanValue v->{column="boolean_value";data=v.value();}
            case CustomProfileValue.CalendarDate v->{column="date_value";data=v.value();}
            case CustomProfileValue.HttpsUrl v->{column="https_url_value";data=v.value();}
            case CustomProfileValue.Email v->{column="email_value";data=v.value();}
            case CustomProfileValue.Phone v->{column="phone_value";data=v.value();digits=v.digits();}
            case CustomProfileValue.SingleSelect v->{column="single_option_id";data=v.optionId();}
            case CustomProfileValue.MultiSelect v->{column="single_option_id";data=null;}
        }
        exact(jdbc.update("INSERT INTO person_custom_field_value(id,person_id,definition_id,custom_value_type,row_version,"+column+",phone_digits) VALUES(?,?,?,?,?,?,?)",id,person,value.definitionId(),value.type().name(),version,data,digits));
        if(value instanceof CustomProfileValue.MultiSelect selected)for(var option:selected.optionIds())exact(jdbc.update("INSERT INTO person_custom_field_value_option(id,value_id,definition_id,option_id) VALUES(?,?,?,?)",UuidV7Generator.generate(),id,value.definitionId(),option));
    }
    private long version(String table,String column,UUID id){return jdbc.queryForObject("SELECT row_version FROM "+table+" WHERE "+column+"=?",Long.class,id);}
    private long insertVersion(String table,UUID id){var floors=jdbc.queryForList("SELECT deleted_version FROM organisation_history_entity_version WHERE entity_type=? AND entity_id=?",Long.class,table,id);return floors.isEmpty()?0:Math.addExact(floors.getFirst(),table.equals("person_profile")?2:1);}
    private void updateVersioned(String table,String column,UUID id,String assignments,Object...values){long previous=version(table,column,id);exact(jdbc.update("UPDATE "+table+" SET "+assignments+",row_version=? WHERE "+column+"=? AND row_version=?",concat(values,Math.incrementExact(previous),id,previous)));}
    private void deleteVersioned(String table,String column,UUID id){long previous=version(table,column,id);exact(jdbc.update("DELETE FROM "+table+" WHERE "+column+"=? AND row_version=?",id,previous));}
    private static Object[] concat(Object[] values,Object...tail){Object[] result=Arrays.copyOf(values,values.length+tail.length);System.arraycopy(tail,0,result,values.length,tail.length);return result;}
    private static void exact(int rows){if(rows!=1)throw new org.springframework.dao.OptimisticLockingFailureException("History row changed concurrently");}
    private record Row(UUID id,long version){}
}

package com.jm.simpleorgchart.history.api;

import java.util.*;
import org.springframework.stereotype.Component;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import com.jm.simpleorgchart.history.event.*;
import com.jm.simpleorgchart.history.api.HistoryDetailResponse.Change;
import com.jm.simpleorgchart.history.api.HistorySummaryResponse.StackStatus;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;

/** Version-one English projection. Persistence payloads and arbitrary display maps never cross the API. */
@Component
public class OrganisationHistoryResponseFactory {
    private final OrganisationHistoryEventCodec codec=new OrganisationHistoryEventCodec();

    public HistorySummaryResponse summary(StoredOrganisationChangeSet set,List<EncodedHistoryEvent> encoded,HistoryCursor cursor) {
        var subjects=new LinkedHashMap<String,HistoryReferenceResponse>();
        for(var wire:encoded){var subject=codec.decode(wire).subject();subjects.putIfAbsent(subject.type()+":"+subject.id(),reference(subject));}
        StackStatus status=switch(set.kind()) {
            case BASELINE -> StackStatus.BASELINE;
            case UNDO,REDO -> StackStatus.CONTROL;
            case ORDINARY -> cursor.undoActions().contains(set.id())?StackStatus.APPLIED:cursor.redoActions().contains(set.id())?StackStatus.UNDONE:StackStatus.ABANDONED;
        };
        ImportHistorySummary counts=importSummary(set);
        UUID target=set.kind()==OrganisationChangeKind.UNDO?set.undoesChangeSetId():set.redoesChangeSetId();
        String action=switch(set.kind()) {
            case BASELINE -> "established the completed organisation baseline.";
            case UNDO -> "undid an organisation change ("+encoded.size()+" recorded changes).";
            case REDO -> "redid an organisation change ("+encoded.size()+" recorded changes).";
            case ORDINARY -> counts==null?"made "+encoded.size()+" organisation "+(encoded.size()==1?"change":"changes")+" affecting "+subjects.size()+" "+(subjects.size()==1?"subject":"subjects")+".":
                "completed an approved "+(set.source()==OrganisationChangeSource.CSV_USER_IMPORT?"CSV user":"organisation JSON")+" import: "+counts.createdPeople()+" people created, "+counts.reviewedReplacements()+" replacements reviewed, "+counts.updatedPositions()+" positions changed, and "+counts.recolouredTeams()+" teams recoloured.";
        };
        return new HistorySummaryResponse(set.id(),set.revision(),set.committedAt(),new HistorySummaryResponse.Actor(set.actorId(),set.actorDisplayName()),set.kind(),set.source(),1,set.actorDisplayName()+" "+action,encoded.size(),List.copyOf(subjects.values()),status,
                set.kind()==OrganisationChangeKind.ORDINARY&&set.id().equals(cursor.activeChangeSetId()),
                set.kind()==OrganisationChangeKind.ORDINARY&&set.id().equals(cursor.nextRedoChangeSetId()),target,set.importPreviewId(),set.receiptId(),counts);
    }

    public HistoryHeadResponse head(HistoryCursor cursor,UUID latestChangeSetId) {
        return new HistoryHeadResponse(cursor.revision(),latestChangeSetId,cursor.activeChangeSetId(),cursor.nextRedoChangeSetId(),cursor.undoActions().size(),cursor.redoActions().size(),!cursor.undoActions().isEmpty(),!cursor.redoActions().isEmpty(),"revision-"+cursor.revision());
    }

    public HistoryDetailResponse detail(StoredOrganisationChangeSet set,List<EncodedHistoryEvent> events,HistoryCursor cursor,HistoryHeadResponse head,HistoryReferenceLabels labels) {
        List<HistoryDetailResponse.Event> projected=new ArrayList<>();for(int i=0;i<events.size();i++)projected.add(event(i,codec.decode(events.get(i)),labels));
        return new HistoryDetailResponse(summary(set,events,cursor),projected,head);
    }

    public HistoryDetailResponse.Event event(int sequence,OrganisationHistoryEvent event,HistoryReferenceLabels labels) {
        List<Change> changes=switch(event) {
            case PersonHistoryEvent.Created e -> person(null,e.current(),e.displayArguments(),labels);
            case PersonHistoryEvent.Deleted e -> person(e.previous(),null,e.displayArguments(),labels);
            case PersonHistoryEvent.DetailsChanged e -> person(e.previous(),e.current(),e.displayArguments(),labels);
            case PersonHistoryEvent.RolesChanged e -> person(e.previous(),e.current(),e.displayArguments(),labels);
            case PersonHistoryEvent.PositionChanged e -> List.of(relationship("position","Position",e.previous().positionId(),e.current().positionId(),"position",e.displayArguments(),labels));
            case PersonHistoryEvent.OnboardingChanged e -> List.of(change("onboarding","Profile completion",human(e.previous()),human(e.current())));
            case PositionHistoryEvent.Created e -> position(null,e.current(),labels);
            case PositionHistoryEvent.Deleted e -> position(e.previous(),null,labels);
            case PositionHistoryEvent.ManagerChanged e -> List.of(relationship("manager","Manager",e.previous().managerPositionId(),e.current().managerPositionId(),"manager",e.displayArguments(),labels));
            case PositionHistoryEvent.TeamChanged e -> List.of(relationship("team","Team",e.previous().teamId(),e.current().teamId(),"team",e.displayArguments(),labels));
            case PositionHistoryEvent.JobRoleChanged e -> List.of(relationship("jobRole","Role",e.previous().jobRoleId(),e.current().jobRoleId(),"job-role",e.displayArguments(),labels));
            case TeamHistoryEvent.Created e -> team(null,e.current());
            case TeamHistoryEvent.Deleted e -> team(e.previous(),null);
            case TeamHistoryEvent.DetailsChanged e -> team(e.previous(),e.current());
            case JobRoleHistoryEvent.Created e -> List.of(change("name","Role name",null,e.current().name()));
            case JobRoleHistoryEvent.Deleted e -> List.of(change("name","Role name",e.previous().name(),null));
            case JobRoleHistoryEvent.Renamed e -> List.of(change("name","Role name",e.previous().name(),e.current().name()));
            case ProfileHistoryEvent.StandardReplaced e -> standard(e.previous(),e.current());
            case ProfileHistoryEvent.CustomValuesChanged e -> List.of(new Change("customValue",fieldLabel(e.definitionId(),e.displayArguments(),labels),custom(e.previous(),e.displayArguments(),labels,true),custom(e.current(),e.displayArguments(),labels,false)));
            case ProfileHistoryEvent.FieldVisibilityChanged e -> List.of(change("visibility",fieldLabel(e.definitionId(),e.displayArguments(),labels)+" visibility",e.previous()?"Hidden":"Visible",e.current()?"Hidden":"Visible"));
            case ProfileFieldHistoryEvent.DefinitionCreated e -> definition(null,e.current());
            case ProfileFieldHistoryEvent.DefinitionDeleted e -> definition(e.previous(),null);
            case ProfileFieldHistoryEvent.DefinitionReplaced e -> definition(e.previous(),e.current());
            case ProfileFieldHistoryEvent.DefinitionActivationChanged e -> List.of(change("active","Field status",e.previous().active()?"Active":"Archived",e.current().active()?"Active":"Archived"));
            case ProfileFieldHistoryEvent.OptionCreated e -> option(null,e.current());
            case ProfileFieldHistoryEvent.OptionDeleted e -> option(e.previous(),null);
            case ProfileFieldHistoryEvent.OptionReplaced e -> option(e.previous(),e.current());
            case ProfileFieldHistoryEvent.OptionActivationChanged e -> option(e.previous(),e.current());
            case ProfileFieldHistoryEvent.OptionsReordered e -> option(e.previous(),e.current());
            case ProfilePhotoHistoryEvent.Added e -> List.of(change("photo","Photo",null,"Present"));
            case ProfilePhotoHistoryEvent.Deleted e -> List.of(change("photo","Photo","Present",null));
            case ProfilePhotoHistoryEvent.Replaced e -> List.of(change("photo","Photo","Present","Present"));
            default -> throw new IllegalStateException("Unsupported history projection contract");
        };
        String name=event.subject().displayName();
        String prose=!changes.isEmpty()&&changes.getFirst().field().equals("option")?optionProse(name,changes):event instanceof ProfilePhotoHistoryEvent.Replaced?name+"'s photo was replaced.":
                String.join(" ",changes.stream().map(c->name+"'s "+c.label().toLowerCase(Locale.ROOT)+" changed from "+display(c.previous())+" to "+display(c.current())+".").toList());
        return new HistoryDetailResponse.Event(sequence,event.stableType(),1,reference(event.subject()),prose,changes);
    }

    private static List<Change> person(PersonHistoryEvent.PersonShell before,PersonHistoryEvent.PersonShell after,Map<String,String> arguments,HistoryReferenceLabels labels) {
        var result=new ArrayList<Change>();
        add(result,change("fullName","Name",before==null?null:before.fullName(),after==null?null:after.fullName()));
        add(result,change("email","Email",before==null?null:before.email().value(),after==null?null:after.email().value()));
        add(result,relationship("position","Position",before==null?null:before.positionId(),after==null?null:after.positionId(),"position",arguments,labels));
        add(result,change("supplier","Supplier",before==null?null:before.supplierName(),after==null?null:after.supplierName()));
        add(result,new Change("roles","Access roles",value(before==null?List.of():before.roles().stream().sorted().map(OrganisationHistoryResponseFactory::human).toList()),value(after==null?List.of():after.roles().stream().sorted().map(OrganisationHistoryResponseFactory::human).toList())));
        add(result,change("onboarding","Profile completion",before==null?null:human(before.onboardingState()),after==null?null:human(after.onboardingState())));
        return List.copyOf(result);
    }
    private static List<Change> position(Position before,Position after,HistoryReferenceLabels labels) {
        var result=new ArrayList<Change>();
        add(result,relationship("manager","Manager",before==null?null:before.managerPositionId(),after==null?null:after.managerPositionId(),"manager",Map.of(),labels));
        add(result,relationship("team","Team",before==null?null:before.teamId(),after==null?null:after.teamId(),"team",Map.of(),labels));
        add(result,relationship("jobRole","Role",before==null?null:before.jobRoleId(),after==null?null:after.jobRoleId(),"job-role",Map.of(),labels));return List.copyOf(result);
    }
    private static List<Change> team(Team before,Team after) {var changes=new ArrayList<Change>();add(changes,change("name","Team name",before==null?null:before.name(),after==null?null:after.name()));add(changes,change("colour","Team colour",before==null?null:before.colour(),after==null?null:after.colour()));return List.copyOf(changes);}
    private static List<Change> option(FieldOption before,FieldOption after) {
        var result=new ArrayList<Change>();
        // Identity remains present even when only activation or order changes.
        result.add(new Change("option","Option",optionReference(before),optionReference(after)));
        add(result,change("optionLabel","Option label",before==null?null:before.label(),after==null?null:after.label()));
        add(result,change("optionOrder","Option order",before==null?null:Integer.toString(before.displayOrder()),after==null?null:Integer.toString(after.displayOrder())));
        add(result,change("optionActive","Option status",before==null?null:before.active()?"Active":"Archived",after==null?null:after.active()?"Active":"Archived"));return List.copyOf(result);
    }
    private static HistoryValueResponse optionReference(FieldOption option){
        return option==null?value((String)null):new HistoryValueResponse(List.of(),List.of(new HistoryReferenceResponse("option",option.id(),option.label())));
    }
    private static String optionProse(String fieldName,List<Change> changes){
        var identity=changes.getFirst();
        boolean created=identity.previous().references().isEmpty();
        String name=fieldName+" option “"+display(created?identity.current():identity.previous())+"”";
        if(created)return name+" was created.";
        if(identity.current().references().isEmpty())return name+" was deleted.";
        return String.join(" ",changes.subList(1,changes.size()).stream().map(c->name+" "+c.label().substring("Option ".length()).toLowerCase(Locale.ROOT)+" changed from "+display(c.previous())+" to "+display(c.current())+".").toList());
    }
    private static List<Change> definition(ProfileFieldHistoryEvent.DefinitionSnapshot before,ProfileFieldHistoryEvent.DefinitionSnapshot after) {
        var result=new ArrayList<Change>();var old=definitionValues(before);var next=definitionValues(after);
        String[][] fields={{"stableKey","Field key"},{"origin","Field origin"},{"type","Field type"},{"label","Field label"},{"helpText","Help text"},{"displaySection","Section"},{"displayOrder","Field order"},{"active","Field status"},{"userHideable","Can be hidden"},{"keyLocked","Key locked"},{"typeLocked","Type locked"},{"hideabilityLocked","Hideability locked"},{"deletionLocked","Deletion locked"}};
        for(var field:fields)add(result,change(field[0],field[1],old.get(field[0]),next.get(field[0])));return List.copyOf(result);
    }
    private static Map<String,String> definitionValues(ProfileFieldHistoryEvent.DefinitionSnapshot d){
        if(d==null)return Map.of();var values=new HashMap<String,String>();values.put("stableKey",d.stableKey());values.put("origin",human(d.origin()));values.put("type",human(d.customFieldType()==null?d.systemFieldShape():d.customFieldType()));values.put("label",d.label());values.put("helpText",d.helpText());values.put("displaySection",d.displaySection());values.put("displayOrder",Integer.toString(d.displayOrder()));values.put("active",d.active()?"Active":"Archived");values.put("userHideable",yes(d.userHideable()));values.put("keyLocked",yes(d.keyLocked()));values.put("typeLocked",yes(d.typeLocked()));values.put("hideabilityLocked",yes(d.hideabilityLocked()));values.put("deletionLocked",yes(d.deletionLocked()));return values;
    }
    private static List<Change> standard(StandardProfile before,StandardProfile after) {
        var result=new ArrayList<Change>();
        add(result,change("profile","Profile",before==null?null:"Present",after==null?null:"Present"));
        String[][] fields={{"preferredName","Preferred name"},{"pronouns","Pronouns"},{"location","Location"},{"timeZone","Time zone"},{"phone","Phone"},{"workingPattern","Working pattern"},{"responsibilities","Responsibilities"}};
        var old=standardValues(before);var next=standardValues(after);for(var field:fields)add(result,change(field[0],field[1],old.get(field[0]),next.get(field[0])));
        add(result,new Change("skills","Skills",value(before==null?List.of():before.skills()),value(after==null?List.of():after.skills())));
        add(result,new Change("expertise","Expertise",value(before==null?List.of():before.expertise()),value(after==null?List.of():after.expertise())));
        add(result,new Change("links","Links",links(before),links(after)));return List.copyOf(result);
    }
    private static Map<String,String> standardValues(StandardProfile p){if(p==null)return Map.of();var m=new HashMap<String,String>();m.put("preferredName",p.preferredName());m.put("pronouns",p.pronouns());m.put("location",p.location());m.put("timeZone",p.timeZone());m.put("phone",p.phone());m.put("workingPattern",p.workingPattern());m.put("responsibilities",p.responsibilities());return m;}
    private static HistoryValueResponse links(StandardProfile p){if(p==null)return value((String)null);return new HistoryValueResponse(List.of(),p.links().stream().sorted(Comparator.comparingInt(ProfileLink::displayOrder).thenComparing(ProfileLink::id)).map(link->new HistoryReferenceResponse("profile-link",link.id(),human(link.type())+": "+link.label()+" ("+link.url()+")")).toList());}
    private static HistoryValueResponse custom(CustomProfileValue v,Map<String,String> arguments,HistoryReferenceLabels labels,boolean before) {
        if(v==null)return value((String)null);
        return switch(v) {
            case CustomProfileValue.ShortText x -> value(x.value());case CustomProfileValue.LongText x -> value(x.value());
            case CustomProfileValue.Decimal x -> value(x.value());case CustomProfileValue.BooleanValue x -> value(yes(x.value()));
            case CustomProfileValue.CalendarDate x -> value(x.value().toString());case CustomProfileValue.HttpsUrl x -> value(x.value());
            case CustomProfileValue.Email x -> value(x.value());case CustomProfileValue.Phone x -> value(x.value());
            case CustomProfileValue.SingleSelect x -> options(List.of(x.optionId()),arguments,labels,before);
            case CustomProfileValue.MultiSelect x -> options(x.optionIds(),arguments,labels,before);
        };
    }
    private static HistoryValueResponse options(List<UUID> ids,Map<String,String> arguments,HistoryReferenceLabels labels,boolean before){return new HistoryValueResponse(List.of(),ids.stream().map(id->new HistoryReferenceResponse("option",id,arguments.getOrDefault("option."+id+".label",labels.label("option",id,before)))).toList());}
    private static String fieldLabel(UUID id,Map<String,String> args,HistoryReferenceLabels labels){return args.getOrDefault("field."+id+".label",labels.label("profile-field",id,true));}
    private static Change relationship(String field,String label,UUID before,UUID after,String type,Map<String,String> arguments,HistoryReferenceLabels labels){return new Change(field,label,referenceValue(type,before,arguments.get("previousReferenceDisplayName"),labels,true),referenceValue(type,after,arguments.get("currentReferenceDisplayName"),labels,false));}
    private static HistoryValueResponse referenceValue(String type,UUID id,String captured,HistoryReferenceLabels labels,boolean before){return id==null?value((String)null):new HistoryValueResponse(List.of(),List.of(new HistoryReferenceResponse(type.equals("manager")?"position":type,id,captured==null||captured.isBlank()?labels.label(type,id,before):captured)));}
    private static HistoryReferenceResponse reference(HistorySubject s){return new HistoryReferenceResponse(s.type(),s.id(),s.displayName());}
    private static void add(List<Change> changes,Change change){if(!change.previous().equals(change.current()))changes.add(change);}
    private static Change change(String field,String label,String before,String after){return new Change(field,label,value(before),value(after));}
    private static HistoryValueResponse value(String value){return new HistoryValueResponse(value==null?List.of():List.of(value),List.of());}
    private static HistoryValueResponse value(List<String> values){return new HistoryValueResponse(values,List.of());}
    private static String display(HistoryValueResponse value){var text=new ArrayList<>(value.values());value.references().forEach(r->text.add(r.displayName()));return text.isEmpty()?"None":String.join(", ",text);}
    private static String yes(boolean value){return value?"Yes":"No";}
    private static String human(Enum<?> value){String text=value.name().toLowerCase(Locale.ROOT).replace('_',' ');return Character.toUpperCase(text.charAt(0))+text.substring(1);}
    private static ImportHistorySummary importSummary(StoredOrganisationChangeSet set){
        if(set.source()!=OrganisationChangeSource.CSV_USER_IMPORT&&set.source()!=OrganisationChangeSource.ORGANISATION_JSON_IMPORT)return null;
        var args=set.summaryArguments();return new ImportHistorySummary(count(args,"rowCount"),count(args,"createdPeople"),count(args,"reviewedReplacements"),count(args,"createdTeams"),count(args,"recolouredTeams"),count(args,"createdJobRoles"),count(args,"createdPositions"),count(args,"updatedPositions"));
    }
    private static int count(Map<String,String> values,String key){String raw=values.getOrDefault(key,"0");if(!raw.matches("[0-9]{1,10}"))throw new IllegalStateException("History import counts are invalid");try{return Integer.parseInt(raw);}catch(NumberFormatException e){throw new IllegalStateException("History import counts are invalid");}}
}

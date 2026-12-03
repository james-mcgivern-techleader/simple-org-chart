package com.jm.simpleorgchart.history.compare;

import java.util.*;
import java.util.function.Function;
import com.jm.simpleorgchart.history.OrganisationHistoryState;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;
import com.jm.simpleorgchart.history.api.HistoryReferenceResponse;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;
import static com.jm.simpleorgchart.history.compare.OrganisationHistoryDiff.*;

/** Pure, deterministic facet comparison. Maps are indexed once; no per-node catalogue scans. */
public final class OrganisationHistoryDiffer {
    public static final int MAX_CHANGES=100000;
    private static final Value ABSENT=new Value(ValueType.ABSENT,List.of(),List.of());
    public OrganisationHistoryDiff diff(OrganisationHistoryState from,OrganisationHistoryState to) {
        var left=new Index(from);var right=new Index(to);var result=new Collector(left,right);
        pairs(left.people,right.people,(id,a,b)->{
            result.entity("person",id,null,name(a),name(b),person(a,left),person(b,right));
            links(result,id,a,b);custom(result,id,a,b,left,right);
        });
        pairs(left.positions,right.positions,(id,a,b)->result.entity("position",id,null,left.positionName(id),right.positionName(id),position(a,left),position(b,right)));
        pairs(left.teams,right.teams,(id,a,b)->result.entity("team",id,null,a==null?null:a.name(),b==null?null:b.name(),team(a),team(b)));
        pairs(left.roles,right.roles,(id,a,b)->result.entity("job-role",id,null,a==null?null:a.name(),b==null?null:b.name(),role(a),role(b)));
        pairs(left.fields,right.fields,(id,a,b)->{
            result.entity("profile-field",id,null,a==null?null:a.label(),b==null?null:b.label(),field(a),field(b));
            pairs(index(a==null?List.<FieldOption>of():a.options(),FieldOption::id),index(b==null?List.<FieldOption>of():b.options(),FieldOption::id),
                    (option,x,y)->result.entity("option",option,id,x==null?null:x.label(),y==null?null:y.label(),option(x),option(y)));
        });
        result.changes.sort(Comparator.comparing(Change::id));
        return new OrganisationHistoryDiff(result.changes,result.changed.stream().sorted().toList());
    }

    private static final class Collector {
        final Index left,right;final List<Change> changes=new ArrayList<>();final Set<UUID> changed=new HashSet<>();
        Collector(Index left,Index right){this.left=left;this.right=right;}
        void entity(String type,UUID id,UUID facet,String previousLabel,String currentLabel,Map<Field,Value> previous,Map<Field,Value> current) {
            for(Field field:Field.values()) {
                var before=previous.getOrDefault(field,ABSENT);var after=current.getOrDefault(field,ABSENT);
                // A catalogue rename is its own facet, not a relationship change on every referring entity.
                if(sameValue(before,after))continue;
                if(changes.size()>=MAX_CHANGES)throw new HistoryComparisonException(HistoryComparisonException.Code.HISTORY_COMPARISON_LIMIT);
                boolean structural=type.equals("position")||field==Field.POSITION||field==Field.EXISTS&&type.equals("person");
                changes.add(new Change(type+":"+id+":"+field+(facet==null?"":":"+facet),type,id,facet,field,structural,previousLabel,currentLabel,left.facetLabel(type,facet),right.facetLabel(type,facet),before,after));
                left.highlight(type,id,facet,changed);right.highlight(type,id,facet,changed);
            }
        }
    }
    private static boolean sameValue(Value a,Value b) {
        return a.type()==b.type()&&a.values().equals(b.values())&&a.references().stream().map(r->r.type()+":"+r.id()).toList().equals(b.references().stream().map(r->r.type()+":"+r.id()).toList());
    }
    private static Map<Field,Value> person(Person p,Index i) {
        var out=facets(p);if(p==null)return out;
        put(out,Field.NAME,p.fullName());put(out,Field.EMAIL,p.email().value());put(out,Field.SUPPLIER,p.supplierName());
        out.put(Field.ROLES,list(p.roles().stream().map(Enum::name).sorted().toList()));put(out,Field.ONBOARDING,p.onboardingState().name());
        out.put(Field.POSITION,i.ref("position",p.positionId()));out.put(Field.PROFILE_PRESENT,bool(p.profile()!=null));
        if(p.photo()!=null)out.put(Field.PHOTO,value(ValueType.PHOTO_DIGEST,p.photo().sha256()));
        var s=p.profile();if(s==null)return out;
        put(out,Field.PREFERRED_NAME,s.preferredName());put(out,Field.PRONOUNS,s.pronouns());put(out,Field.LOCATION,s.location());
        put(out,Field.TIME_ZONE,s.timeZone());put(out,Field.PHONE,s.phone());put(out,Field.WORKING_PATTERN,s.workingPattern());put(out,Field.RESPONSIBILITIES,s.responsibilities());
        out.put(Field.SKILLS,list(s.skills()));out.put(Field.EXPERTISE,list(s.expertise()));return out;
    }
    private static Map<Field,Value> position(Position p,Index i) {
        var out=facets(p);if(p==null)return out;
        out.put(Field.NAME,text(i.roles.get(p.jobRoleId()).name()));out.put(Field.MANAGER,i.ref("position",p.managerPositionId()));
        out.put(Field.TEAM,i.ref("team",p.teamId()));out.put(Field.JOB_ROLE,i.ref("job-role",p.jobRoleId()));
        UUID occupant=i.occupants.get(p.id());out.put(Field.OCCUPANT,i.ref("person",occupant));out.put(Field.VACANCY,bool(occupant==null));return out;
    }
    private static Map<Field,Value> team(Team t) {var out=facets(t);if(t!=null){put(out,Field.NAME,t.name());put(out,Field.COLOUR,t.colour());}return out;}
    private static Map<Field,Value> role(JobRole r) {var out=facets(r);if(r!=null)put(out,Field.NAME,r.name());return out;}
    private static Map<Field,Value> field(FieldDefinition d) {
        var out=facets(d);if(d==null)return out;
        put(out,Field.STABLE_KEY,d.stableKey());put(out,Field.ORIGIN,d.origin().name());put(out,Field.SYSTEM_SHAPE,d.systemFieldShape()==null?null:d.systemFieldShape().name());
        put(out,Field.CUSTOM_TYPE,d.customFieldType()==null?null:d.customFieldType().name());put(out,Field.NAME,d.label());put(out,Field.HELP_TEXT,d.helpText());put(out,Field.DISPLAY_SECTION,d.displaySection());
        out.put(Field.DISPLAY_ORDER,integer(d.displayOrder()));out.put(Field.ACTIVE,bool(d.active()));out.put(Field.USER_HIDEABLE,bool(d.userHideable()));
        out.put(Field.KEY_LOCKED,bool(d.keyLocked()));out.put(Field.TYPE_LOCKED,bool(d.typeLocked()));out.put(Field.HIDEABILITY_LOCKED,bool(d.hideabilityLocked()));out.put(Field.DELETION_LOCKED,bool(d.deletionLocked()));return out;
    }
    private static Map<Field,Value> option(FieldOption o) {var out=facets(o);if(o!=null){put(out,Field.NAME,o.label());out.put(Field.DISPLAY_ORDER,integer(o.displayOrder()));out.put(Field.ACTIVE,bool(o.active()));}return out;}
    private static Map<Field,Value> link(ProfileLink l) {var out=facets(l);if(l!=null){put(out,Field.NAME,l.label());put(out,Field.LINK_TYPE,l.type().name());put(out,Field.LINK_URL,l.url());out.put(Field.DISPLAY_ORDER,integer(l.displayOrder()));}return out;}
    private static void links(Collector c,UUID person,Person a,Person b) {
        var before=index(a==null||a.profile()==null?List.<ProfileLink>of():a.profile().links(),ProfileLink::id);
        var after=index(b==null||b.profile()==null?List.<ProfileLink>of():b.profile().links(),ProfileLink::id);
        pairs(before,after,(id,x,y)->c.entity("profile-link",id,person,x==null?null:x.label(),y==null?null:y.label(),link(x),link(y)));
    }
    private static void custom(Collector c,UUID person,Person a,Person b,Index left,Index right) {
        var before=index(a==null?List.<CustomProfileValue>of():a.customValues(),CustomProfileValue::definitionId);
        var after=index(b==null?List.<CustomProfileValue>of():b.customValues(),CustomProfileValue::definitionId);
        pairs(before,after,(id,x,y)->c.entity("person",person,id,name(a),name(b),Map.of(Field.CUSTOM_VALUE,customValue(x,left)),Map.of(Field.CUSTOM_VALUE,customValue(y,right))));
        var hiddenBefore=index(a==null?List.<HiddenField>of():a.hiddenFields(),HiddenField::definitionId);
        var hiddenAfter=index(b==null?List.<HiddenField>of():b.hiddenFields(),HiddenField::definitionId);
        pairs(hiddenBefore,hiddenAfter,(id,x,y)->c.entity("person",person,id,name(a),name(b),Map.of(Field.HIDDEN,bool(x!=null)),Map.of(Field.HIDDEN,bool(y!=null))));
    }
    private static Value customValue(CustomProfileValue v,Index i) {
        if(v==null)return ABSENT;
        return switch(v) {
            case CustomProfileValue.ShortText x->value(ValueType.SHORT_TEXT,x.value());
            case CustomProfileValue.LongText x->value(ValueType.LONG_TEXT,x.value());
            case CustomProfileValue.Decimal x->value(ValueType.DECIMAL,x.value());
            case CustomProfileValue.BooleanValue x->bool(x.value());
            case CustomProfileValue.CalendarDate x->value(ValueType.DATE,x.value().toString());
            case CustomProfileValue.HttpsUrl x->value(ValueType.HTTPS_URL,x.value());
            case CustomProfileValue.Email x->value(ValueType.EMAIL,x.value());
            case CustomProfileValue.Phone x->value(ValueType.PHONE,x.value());
            case CustomProfileValue.SingleSelect x->new Value(ValueType.SINGLE_SELECT,List.of(),List.of(i.reference("option",x.optionId())));
            case CustomProfileValue.MultiSelect x->new Value(ValueType.MULTI_SELECT,List.of(),x.optionIds().stream().map(id->i.reference("option",id)).toList());
        };
    }
    private static Map<Field,Value> facets(Object value) {var out=new EnumMap<Field,Value>(Field.class);if(value!=null)out.put(Field.EXISTS,bool(true));return out;}
    private static void put(Map<Field,Value> map,Field field,String value){if(value!=null)map.put(field,text(value));}
    private static Value text(String text){return value(ValueType.TEXT,text);}
    private static Value bool(boolean b){return value(ValueType.BOOLEAN,Boolean.toString(b));}
    private static Value integer(int n){return value(ValueType.INTEGER,Integer.toString(n));}
    private static Value value(ValueType type,String value){return new Value(type,List.of(value),List.of());}
    private static Value list(List<String> values){return new Value(ValueType.TEXT_LIST,values,List.of());}
    private static String name(Person p){return p==null?null:p.fullName();}
    private interface Pair<T>{void accept(UUID id,T left,T right);}
    private static <T> void pairs(Map<UUID,T> left,Map<UUID,T> right,Pair<T> consumer){var ids=new TreeSet<>(left.keySet());ids.addAll(right.keySet());for(UUID id:ids)consumer.accept(id,left.get(id),right.get(id));}
    private static <T> Map<UUID,T> index(List<T> values,Function<T,UUID> id){var out=new HashMap<UUID,T>();for(T value:values)out.put(id.apply(value),value);return out;}

    private static final class Index {
        final Map<UUID,Person> people;final Map<UUID,Position> positions;final Map<UUID,Team> teams;final Map<UUID,JobRole> roles;final Map<UUID,FieldDefinition> fields;
        final Map<UUID,FieldOption> options=new HashMap<>();final Map<UUID,UUID> occupants=new HashMap<>();
        final Map<UUID,List<UUID>> teamNodes=new HashMap<>(),roleNodes=new HashMap<>();
        Index(OrganisationHistoryState s) {
            people=index(s.people(),Person::id);positions=index(s.positions(),Position::id);teams=index(s.teams(),Team::id);roles=index(s.jobRoles(),JobRole::id);fields=index(s.fieldDefinitions(),FieldDefinition::id);
            s.people().forEach(p->{if(p.positionId()!=null)occupants.put(p.positionId(),p.id());});s.fieldDefinitions().forEach(f->f.options().forEach(o->options.put(o.id(),o)));
            s.positions().forEach(p->{if(p.teamId()!=null)teamNodes.computeIfAbsent(p.teamId(),k->new ArrayList<>()).add(p.id());roleNodes.computeIfAbsent(p.jobRoleId(),k->new ArrayList<>()).add(p.id());});
        }
        String positionName(UUID id){var p=positions.get(id);if(p==null)return null;var occupant=people.get(occupants.get(id));return occupant==null?"Vacant — "+roles.get(p.jobRoleId()).name():occupant.fullName();}
        String facetLabel(String type,UUID id){if(id==null)return null;if(type.equals("profile-link"))return name(people.get(id));var f=fields.get(id);return f==null?null:f.label();}
        Value ref(String type,UUID id){return id==null?ABSENT:new Value(ValueType.REFERENCE,List.of(),List.of(reference(type,id)));}
        HistoryReferenceResponse reference(String type,UUID id) {
            String label=switch(type){case "person"->people.get(id).fullName();case "position"->positionName(id);case "team"->teams.get(id).name();case "job-role"->roles.get(id).name();case "option"->options.get(id).label();default->throw new IllegalArgumentException("Unknown reference type");};
            return new HistoryReferenceResponse(type,id,label);
        }
        void highlight(String type,UUID id,UUID facet,Set<UUID> target){
            switch(type){
                case "position"->{if(positions.containsKey(id))target.add(id);}
                case "person","profile-link"->{var p=people.get(type.equals("person")?id:facet);if(p!=null&&p.positionId()!=null)target.add(p.positionId());}
                case "team"->target.addAll(teamNodes.getOrDefault(id,List.of()));
                case "job-role"->target.addAll(roleNodes.getOrDefault(id,List.of()));
                default->{ }
            }
        }
    }
}

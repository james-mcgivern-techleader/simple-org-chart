package com.jm.simpleorgchart.history.event;

import java.util.*;
import java.util.function.Predicate;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.history.OrganisationHistoryState.*;

/** Bounded catalogue facets. Dependent person transitions are separate ordered events. */
public sealed interface ProfileFieldHistoryEvent extends OrganisationHistoryEvent permits ProfileFieldHistoryEvent.DefinitionCreated,
        ProfileFieldHistoryEvent.DefinitionReplaced,ProfileFieldHistoryEvent.DefinitionActivationChanged,ProfileFieldHistoryEvent.DefinitionDeleted,
        ProfileFieldHistoryEvent.OptionCreated,ProfileFieldHistoryEvent.OptionReplaced,ProfileFieldHistoryEvent.OptionsReordered,
        ProfileFieldHistoryEvent.OptionActivationChanged,ProfileFieldHistoryEvent.OptionDeleted {
    @Override default int schemaVersion(){return 1;}
    /** This snapshot deliberately contains no option collection. */
    record DefinitionSnapshot(UUID id,String stableKey,com.jm.simpleorgchart.profilefield.ProfileFieldOrigin origin,
            com.jm.simpleorgchart.profilefield.SystemFieldShape systemFieldShape,com.jm.simpleorgchart.profilefield.CustomFieldType customFieldType,
            String label,String helpText,String displaySection,int displayOrder,boolean active,boolean userHideable,
            boolean keyLocked,boolean typeLocked,boolean hideabilityLocked,boolean deletionLocked) {
        public DefinitionSnapshot {
            var valid=new FieldDefinition(id,stableKey,origin,systemFieldShape,customFieldType,label,helpText,displaySection,displayOrder,active,userHideable,keyLocked,typeLocked,hideabilityLocked,deletionLocked,List.of());
            stableKey=valid.stableKey();label=valid.label();helpText=valid.helpText();displaySection=valid.displaySection();
        }
        public static DefinitionSnapshot of(FieldDefinition d){return new DefinitionSnapshot(d.id(),d.stableKey(),d.origin(),d.systemFieldShape(),d.customFieldType(),d.label(),d.helpText(),d.displaySection(),d.displayOrder(),d.active(),d.userHideable(),d.keyLocked(),d.typeLocked(),d.hideabilityLocked(),d.deletionLocked());}
        public FieldDefinition definition(){return withOptions(List.of());}
        public FieldDefinition withOptions(List<FieldOption> options){return new FieldDefinition(id,stableKey,origin,systemFieldShape,customFieldType,label,helpText,displaySection,displayOrder,active,userHideable,keyLocked,typeLocked,hideabilityLocked,deletionLocked,options);}
        public HistorySubject subject(){return new HistorySubject("profile-field",id,label);}
    }
    record DefinitionCreated(DefinitionSnapshot current,Map<String,String> displayArguments) implements ProfileFieldHistoryEvent {
        public DefinitionCreated{Objects.requireNonNull(current);displayArguments=arguments(displayArguments);}
        public DefinitionCreated(FieldDefinition current,Map<String,String> arguments){this(shellOnly(current),arguments);}
        public String stableType(){return "profile-field.created";}
        public HistorySubject subject(){return current.subject();}
        public DefinitionDeleted inverse(){return new DefinitionDeleted(current,displayArguments);}
    }
    record DefinitionDeleted(DefinitionSnapshot previous,Map<String,String> displayArguments) implements ProfileFieldHistoryEvent {
        public DefinitionDeleted{Objects.requireNonNull(previous);displayArguments=arguments(displayArguments);}
        public DefinitionDeleted(FieldDefinition previous,Map<String,String> arguments){this(shellOnly(previous),arguments);}
        public String stableType(){return "profile-field.deleted";}
        public HistorySubject subject(){return previous.subject();}
        public DefinitionCreated inverse(){return new DefinitionCreated(previous,displayArguments);}
    }
    record DefinitionReplaced(DefinitionSnapshot previous,DefinitionSnapshot current,Map<String,String> displayArguments) implements ProfileFieldHistoryEvent {
        public DefinitionReplaced{validateDefinition(previous.definition(),current.definition());if(previous.equals(current))throw new IllegalArgumentException("Definition must change");displayArguments=arguments(displayArguments);}
        public DefinitionReplaced(FieldDefinition previous,FieldDefinition current,Map<String,String> arguments){this(DefinitionSnapshot.of(previous),metadataCurrent(previous,current),arguments);}
        public String stableType(){return "profile-field.replaced";}
        public HistorySubject subject(){return current.subject();}
        public DefinitionReplaced inverse(){return new DefinitionReplaced(current,previous,displayArguments);}
    }
    record DefinitionActivationChanged(DefinitionSnapshot previous,DefinitionSnapshot current,Map<String,String> displayArguments) implements ProfileFieldHistoryEvent {
        public DefinitionActivationChanged{
            var before=previous.definition();var after=current.definition();validateDefinition(before,after);
            if(!sameDefinitionExceptOptions(before,after)||before.active()==after.active())throw new IllegalArgumentException("Definition activation must be the only change");displayArguments=arguments(displayArguments);
        }
        public DefinitionActivationChanged(FieldDefinition previous,FieldDefinition current,Map<String,String> arguments){this(DefinitionSnapshot.of(previous),metadataCurrent(previous,current),arguments);}
        public String stableType(){return "profile-field.activation-changed";}
        public HistorySubject subject(){return current.subject();}
        public DefinitionActivationChanged inverse(){return new DefinitionActivationChanged(current,previous,displayArguments);}
    }
    record OptionCreated(HistorySubject subject,FieldOption current,Map<String,String> displayArguments) implements ProfileFieldHistoryEvent {
        public OptionCreated{requireField(subject);Objects.requireNonNull(current);displayArguments=arguments(displayArguments);}
        public OptionCreated(FieldDefinition previous,FieldDefinition current,Map<String,String> arguments){this(ProfileFieldHistoryEvent.subject(current),lifecycleOption(previous,current,1),arguments);}
        public String stableType(){return "profile-field.option-created";}
        public OptionDeleted inverse(){return new OptionDeleted(subject,current,displayArguments);}
    }
    record OptionDeleted(HistorySubject subject,FieldOption previous,Map<String,String> displayArguments) implements ProfileFieldHistoryEvent {
        public OptionDeleted{requireField(subject);Objects.requireNonNull(previous);displayArguments=arguments(displayArguments);}
        public OptionDeleted(FieldDefinition previous,FieldDefinition current,Map<String,String> arguments){this(ProfileFieldHistoryEvent.subject(current),lifecycleOption(previous,current,-1),arguments);}
        public String stableType(){return "profile-field.option-deleted";}
        public OptionCreated inverse(){return new OptionCreated(subject,previous,displayArguments);}
    }
    record OptionReplaced(HistorySubject subject,FieldOption previous,FieldOption current,Map<String,String> displayArguments) implements ProfileFieldHistoryEvent {
        public OptionReplaced{requireField(subject);if(!previous.id().equals(current.id())||previous.equals(current)||previous.displayOrder()!=current.displayOrder())throw new IllegalArgumentException("Invalid option facet change");displayArguments=arguments(displayArguments);}
        public OptionReplaced(FieldDefinition previous,FieldDefinition current,Map<String,String> arguments){this(ProfileFieldHistoryEvent.subject(current),changedOption(previous,current),find(current,changedOption(previous,current).id()),arguments);}
        public String stableType(){return "profile-field.option-replaced";}
        public OptionReplaced inverse(){return new OptionReplaced(subject,current,previous,displayArguments);}
    }
    record OptionActivationChanged(HistorySubject subject,FieldOption previous,FieldOption current,Map<String,String> displayArguments) implements ProfileFieldHistoryEvent {
        public OptionActivationChanged{requireField(subject);if(!previous.id().equals(current.id())||previous.equals(current)||!previous.label().equals(current.label())||previous.displayOrder()!=current.displayOrder())throw new IllegalArgumentException("Invalid option facet change");displayArguments=arguments(displayArguments);}
        public OptionActivationChanged(FieldDefinition previous,FieldDefinition current,Map<String,String> arguments){this(ProfileFieldHistoryEvent.subject(current),changedOption(previous,current),find(current,changedOption(previous,current).id()),arguments);}
        public String stableType(){return "profile-field.option-activation-changed";}
        public OptionActivationChanged inverse(){return new OptionActivationChanged(subject,current,previous,displayArguments);}
    }
    record OptionsReordered(HistorySubject subject,FieldOption previous,FieldOption current,Map<String,String> displayArguments) implements ProfileFieldHistoryEvent {
        public OptionsReordered{requireField(subject);if(!previous.id().equals(current.id())||previous.equals(current)||!previous.label().equals(current.label())||previous.active()!=current.active())throw new IllegalArgumentException("Invalid option facet change");displayArguments=arguments(displayArguments);}
        public OptionsReordered(FieldDefinition previous,FieldDefinition current,Map<String,String> arguments){this(ProfileFieldHistoryEvent.subject(current),changedOption(previous,current),find(current,changedOption(previous,current).id()),arguments);}
        public String stableType(){return "profile-field.options-reordered";}
        public OptionsReordered inverse(){return new OptionsReordered(subject,current,previous,displayArguments);}
    }
    private static DefinitionSnapshot shellOnly(FieldDefinition d){if(!d.options().isEmpty())throw new IllegalArgumentException("Options require separate events");return DefinitionSnapshot.of(d);}
    private static DefinitionSnapshot metadataCurrent(FieldDefinition previous,FieldDefinition current){if(!previous.options().equals(current.options()))throw new IllegalArgumentException("Options require separate events");return DefinitionSnapshot.of(current);}
    static HistorySubject subject(FieldDefinition d){return new HistorySubject("profile-field",d.id(),d.label());}
    private static void requireField(HistorySubject subject){Objects.requireNonNull(subject);if(!subject.type().equals("profile-field"))throw new IllegalArgumentException("Profile field subject is required");}
    private static FieldOption lifecycleOption(FieldDefinition previous,FieldDefinition current,int delta){
        validateDefinition(previous,current);validateOptions(previous,current,delta,option->option.equals(find(current,option.id())));
        var larger=delta>0?current:previous;var smaller=delta>0?previous:current;
        return larger.options().stream().filter(option->smaller.options().stream().noneMatch(o->o.id().equals(option.id()))).findFirst().orElseThrow();
    }
    private static FieldOption changedOption(FieldDefinition previous,FieldDefinition current){
        validateDefinition(previous,current);validateOptions(previous,current,0,option->true);
        var changed=previous.options().stream().filter(option->!option.equals(find(current,option.id()))).toList();
        if(changed.size()!=1)throw new IllegalArgumentException("Exactly one option must change");return changed.getFirst();
    }
	private static void validateDefinition(FieldDefinition previous, FieldDefinition current) {
		require(previous, "Previous definition"); require(current, "Current definition");
		if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Definition identity must not change");
	}
	private static boolean sameDefinitionExceptOptions(FieldDefinition previous, FieldDefinition current) { return new FieldDefinition(previous.id(), previous.stableKey(), previous.origin(), previous.systemFieldShape(), previous.customFieldType(), previous.label(), previous.helpText(), previous.displaySection(), previous.displayOrder(), current.active(), previous.userHideable(), previous.keyLocked(), previous.typeLocked(), previous.hideabilityLocked(), previous.deletionLocked(), current.options()).equals(current); }
	private static void validateOptions(FieldDefinition previous, FieldDefinition current, int delta, Predicate<FieldOption> retainedOptionAllowed) {
		if (!sameDefinitionExceptOptions(previous, current) || previous.active() != current.active()
				|| current.options().size() - previous.options().size() != delta) {
			throw new IllegalArgumentException("Event option delta is invalid");
		}
		List<UUID> previousIds = previous.options().stream().map(FieldOption::id).toList();
		List<UUID> currentIds = current.options().stream().map(FieldOption::id).toList();
		if (delta >= 0 && !currentIds.containsAll(previousIds) || delta <= 0 && !previousIds.containsAll(currentIds)) {
			throw new IllegalArgumentException("Event must preserve retained option identities");
		}
		if (previous.options().stream().filter(option -> currentIds.contains(option.id())).anyMatch(option -> !retainedOptionAllowed.test(option))) {
			throw new IllegalArgumentException("Event includes unrelated option changes");
		}
	}
	private static FieldOption find(FieldDefinition definition, UUID id) {
		return definition.options().stream().filter(option -> option.id().equals(id)).findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Option identity must not change"));
	}
    private static <T>T require(T value,String label){return Objects.requireNonNull(value,label+" is required");}
    private static Map<String,String> arguments(Map<String,String> values){return Collections.unmodifiableMap(new TreeMap<>(Map.copyOf(values)));}
}

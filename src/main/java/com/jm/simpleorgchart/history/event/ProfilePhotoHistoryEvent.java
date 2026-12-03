package com.jm.simpleorgchart.history.event;

import java.util.*;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Person;
import com.jm.simpleorgchart.history.OrganisationHistoryState.PhotoDigest;

/** Photo transitions retain bounded metadata only; bytes remain in the retained blob store. */
public sealed interface ProfilePhotoHistoryEvent extends OrganisationHistoryEvent permits ProfilePhotoHistoryEvent.Added,
        ProfilePhotoHistoryEvent.Replaced,ProfilePhotoHistoryEvent.Deleted {
    int MAX_PROCESSED_BYTES=192*1024;
    record PhotoReference(PhotoDigest digest,int processedByteSize){
        public PhotoReference{Objects.requireNonNull(digest);if(processedByteSize<1||processedByteSize>MAX_PROCESSED_BYTES)throw new IllegalArgumentException("Photo processed byte size is invalid");}
    }
    default PhotoReference previousPhoto(){return null;}
    default PhotoReference currentPhoto(){return null;}
    @Override default int schemaVersion(){return 1;}
    record Added(HistorySubject subject,PhotoReference currentPhoto,Map<String,String> displayArguments) implements ProfilePhotoHistoryEvent {
        public Added{PersonHistoryEvent.requirePerson(subject);Objects.requireNonNull(currentPhoto);displayArguments=arguments(displayArguments);}
        public Added(Person before,Person after,PhotoReference photo,Map<String,String> arguments){this(validSubject(before,after,null,photo),photo,arguments);}
        public String stableType(){return "profile.photo-added";}
        public Deleted inverse(){return new Deleted(subject,currentPhoto,displayArguments);}
    }
    record Replaced(HistorySubject subject,PhotoReference previousPhoto,PhotoReference currentPhoto,Map<String,String> displayArguments) implements ProfilePhotoHistoryEvent {
        public Replaced{PersonHistoryEvent.requirePerson(subject);Objects.requireNonNull(previousPhoto);Objects.requireNonNull(currentPhoto);if(previousPhoto.digest().equals(currentPhoto.digest()))throw new IllegalArgumentException("Photo must change");displayArguments=arguments(displayArguments);}
        public Replaced(Person before,Person after,PhotoReference previous,PhotoReference current,Map<String,String> arguments){this(validSubject(before,after,previous,current),previous,current,arguments);}
        public String stableType(){return "profile.photo-replaced";}
        public Replaced inverse(){return new Replaced(subject,currentPhoto,previousPhoto,displayArguments);}
    }
    record Deleted(HistorySubject subject,PhotoReference previousPhoto,Map<String,String> displayArguments) implements ProfilePhotoHistoryEvent {
        public Deleted{PersonHistoryEvent.requirePerson(subject);Objects.requireNonNull(previousPhoto);displayArguments=arguments(displayArguments);}
        public Deleted(Person before,Person after,PhotoReference photo,Map<String,String> arguments){this(validSubject(before,after,photo,null),photo,arguments);}
        public String stableType(){return "profile.photo-deleted";}
        public Added inverse(){return new Added(subject,previousPhoto,displayArguments);}
    }
    private static HistorySubject validSubject(Person before,Person after,PhotoReference previous,PhotoReference current){
        var expected=new Person(before.id(),before.fullName(),before.email(),before.positionId(),before.supplierName(),before.roles(),before.onboardingState(),before.profile(),before.customValues(),before.hiddenFields(),after.photo());
        if(!expected.equals(after)||!Objects.equals(before.photo(),previous==null?null:previous.digest())||!Objects.equals(after.photo(),current==null?null:current.digest()))throw new IllegalArgumentException("Photo snapshots do not match");
        return PersonHistoryEvent.subject(after);
    }
    private static Map<String,String> arguments(Map<String,String> values){return Collections.unmodifiableMap(new TreeMap<>(Map.copyOf(values)));}
}

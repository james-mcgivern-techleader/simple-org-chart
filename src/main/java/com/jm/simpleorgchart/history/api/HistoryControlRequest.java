package com.jm.simpleorgchart.history.api;

import java.util.UUID;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import com.fasterxml.jackson.annotation.JsonAnySetter;

public record HistoryControlRequest(@NotNull @Min(0) @JsonDeserialize(using=RevisionDeserializer.class) Long expectedRevision, @NotNull UUID targetChangeSetId) {
    @JsonAnySetter public void rejectUnknown(String field,Object value){throw new IllegalArgumentException("Unknown history request field");}
    public static final class RevisionDeserializer extends ValueDeserializer<Long> {
        @Override public Long deserialize(JsonParser parser,DeserializationContext context){
            if(parser.currentToken()!=JsonToken.VALUE_NUMBER_INT)throw new IllegalArgumentException("Revision must be an integer");
            return parser.getLongValue();
        }
    }
}

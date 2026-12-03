package com.jm.simpleorgchart.history;

import java.util.EnumSet;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.generator.*;

/** Ordinary updates retain Hibernate's numeric CAS semantics; only insertion seeding differs. */
public final class MonotonicVersionGenerator implements BeforeExecutionGenerator, AnnotationBasedGenerator<MonotonicVersion> {
    private String table;
    @Override public void initialize(MonotonicVersion annotation, GeneratorCreationContext context){table=annotation.table();}
    @Override public EnumSet<EventType> getEventTypes(){return EnumSet.allOf(EventType.class);}
    @Override public Object generate(SharedSessionContractImplementor session,Object owner,Object current,EventType event){
        if(event==EventType.UPDATE)return Math.incrementExact(((Number)current).longValue());
        var id=session.getEntityPersister(null,owner).getIdentifier(owner,session);
        return session.doReturningWork(connection->{
            try(var statement=connection.prepareStatement("SELECT deleted_version FROM organisation_history_entity_version WHERE entity_type=? AND entity_id=?")){
                statement.setString(1,table);statement.setObject(2,id);
                try(var rows=statement.executeQuery()){return rows.next()?Math.addExact(rows.getLong(1),table.equals("person_profile")?2:1):0L;}
            }
        });
    }
}

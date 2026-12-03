package com.jm.simpleorgchart.history;

import java.lang.annotation.*;
import org.hibernate.annotations.ValueGenerationType;

/**
 * Seeds a recreated entity above its durable deleted-version floor.
 * Use a nullable Long field: Hibernate must seed it during persist, before capturing the insert version.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD})
@ValueGenerationType(generatedBy=MonotonicVersionGenerator.class)
public @interface MonotonicVersion { String table(); }

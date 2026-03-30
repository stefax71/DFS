package com.rgigroup.adjacencytable;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonIgnore;

public class TableRelation {
    private final String relatedTable;
    private final String joinField;
    private final RelationType relationType;

    @JsonCreator
    public TableRelation(
            @JsonProperty("relatedTable") String relatedTable,
            @JsonProperty("joinField") String joinField,
            @JsonProperty("relationType") RelationType relationType) {
        this.relatedTable = relatedTable != null ? relatedTable.toUpperCase() : null;
        this.joinField = joinField != null ? joinField.toUpperCase() : null;
        this.relationType = relationType;
    }

    public String getRelatedTable() {
        return relatedTable;
    }

    public String getJoinField() {
        return joinField;
    }

    public RelationType getRelationType() {
        return relationType;
    }

    @JsonIgnore
    public boolean isFk() {
        return relationType == RelationType.FK;
    }

    @JsonIgnore
    public boolean isReference() {
        return relationType == RelationType.REFERENCE;
    }
}

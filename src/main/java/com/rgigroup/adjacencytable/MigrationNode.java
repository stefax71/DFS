package com.rgigroup.adjacencytable;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

public class MigrationNode {
    private final String sourceTable;
    private final String destTable;
    private final List<FieldMapping> fieldMappings;
    private final List<TableRelation> relations;

    public MigrationNode(String sourceTable, String destTable, List<FieldMapping> fieldMappings, List<TableRelation> relations) {
        this.sourceTable = sourceTable == null ? null : sourceTable.toUpperCase();
        this.destTable = destTable == null ? null : destTable.toUpperCase();
        this.fieldMappings = fieldMappings == null ? Collections.emptyList() : Collections.unmodifiableList(fieldMappings);
        this.relations = relations == null ? Collections.emptyList() : Collections.unmodifiableList(relations);
    }

    public String getSourceTable() {
        return sourceTable;
    }

    public String getDestTable() {
        return destTable;
    }

    public List<FieldMapping> getFieldMappings() {
        return fieldMappings;
    }

    public List<TableRelation> getRelations() {
        return relations;
    }

    public List<TableRelation> getFkRelations() {
        return relations.stream().filter(TableRelation::isFk).collect(Collectors.toList());
    }

    public List<TableRelation> getReferenceRelations() {
        return relations.stream().filter(TableRelation::isReference).collect(Collectors.toList());
    }
}


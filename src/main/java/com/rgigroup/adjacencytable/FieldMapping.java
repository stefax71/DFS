package com.rgigroup.adjacencytable;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

public class FieldMapping {
    private final String sourceField;
    private final String destField;
    private final String referencedSourceTable;
    private final String referencedDestTable;

    @JsonCreator
    public FieldMapping(
            @JsonProperty("sourceField") String sourceField,
            @JsonProperty("destField") String destField,
            @JsonProperty("referencedSourceTable") String referencedSourceTable,
            @JsonProperty("referencedDestTable") String referencedDestTable) {
        this.sourceField = sourceField == null ? null : sourceField.toUpperCase();
        this.destField = destField == null ? null : destField.toUpperCase();
        this.referencedSourceTable = referencedSourceTable == null ? null : referencedSourceTable.toUpperCase();
        this.referencedDestTable = referencedDestTable == null ? null : referencedDestTable.toUpperCase();
    }

    public static FieldMapping of(String srcField, String dstField) {
        return new FieldMapping(srcField, dstField, null, null);
    }

    public FieldMapping references(String srcTable, String dstTable) {
        return new FieldMapping(this.sourceField, this.destField, srcTable, dstTable);
    }

    public String getSourceField() {
        return sourceField;
    }

    public String getDestField() {
        return destField;
    }

    public String getReferencedSourceTable() {
        return referencedSourceTable;
    }

    public String getReferencedDestTable() {
        return referencedDestTable;
    }
}


package com.rgigroup.adjacencytable;

import java.util.HashMap;
import java.util.Map;

public class SimpleTranslationMap implements TranslationMap {
    private final Map<String, String> tableTranslations = new HashMap<>();
    private final Map<String, Map<String, String>> fieldTranslations = new HashMap<>();

    public void addTableTranslation(String sourceTable, String destTable) {
        tableTranslations.put(sourceTable.toUpperCase(), destTable.toUpperCase());
    }

    public void addFieldTranslation(String sourceTable, String sourceField, String destField) {
        fieldTranslations.computeIfAbsent(sourceTable.toUpperCase(), k -> new HashMap<>())
                .put(sourceField.toUpperCase(), destField.toUpperCase());
    }

    @Override
    public String resolveTable(String sourceTable) {
        String upper = sourceTable.toUpperCase();
        return tableTranslations.getOrDefault(upper, upper);
    }

    @Override
    public String resolveField(String sourceTable, String sourceField) {
        String tableUpper = sourceTable.toUpperCase();
        String fieldUpper = sourceField.toUpperCase();
        Map<String, String> fields = fieldTranslations.get(tableUpper);
        if (fields == null) return fieldUpper;
        return fields.getOrDefault(fieldUpper, fieldUpper);
    }
}


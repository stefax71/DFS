package com.rgigroup.adjacencytable;

public interface TranslationMap {
    String resolveTable(String sourceTable);
    String resolveField(String sourceTable, String sourceField);
}


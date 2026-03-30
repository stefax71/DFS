package com.rgigroup.adjacencytable;

import java.util.Collections;
import java.util.Map;
import java.util.Set;

public class AdjacencyTable {
    private final Map<String, AdjacencyEntry> entries;
    private final String prefix;

    // package-private constructor
    AdjacencyTable(Map<String, AdjacencyEntry> entries, String prefix) {
        this.entries = Collections.unmodifiableMap(entries);
        this.prefix = prefix != null ? prefix.toUpperCase() : null;
    }

    public AdjacencyEntry get(String table) {
        if (table == null) return null;
        return entries.get(table.toUpperCase());
    }

    public Set<String> tables() {
        return entries.keySet();
    }

    public String getPrefix() {
        return prefix;
    }
}


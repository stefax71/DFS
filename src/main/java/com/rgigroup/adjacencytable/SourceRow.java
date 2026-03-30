package com.rgigroup.adjacencytable;

import java.util.Collections;
import java.util.Map;

public class SourceRow {
    private final Long id;
    private final Map<String, Object> fields;

    public SourceRow(Long id, Map<String, Object> fields) {
        this.id = id;
        this.fields = fields == null ? Collections.emptyMap() : Collections.unmodifiableMap(fields);
    }

    public Long getId() {
        return id;
    }

    public Object get(String field) {
        if (field == null) return null;
        return fields.get(field.toUpperCase());
    }

    public Map<String, Object> getFields() {
        return fields;
    }
}


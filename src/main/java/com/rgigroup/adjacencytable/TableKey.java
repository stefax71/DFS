package com.rgigroup.adjacencytable;

import java.util.Objects;

public class TableKey {
    private final String table;
    private final Long id;

    public TableKey(String table, Long id) {
        this.table = Objects.requireNonNull(table).toUpperCase();
        this.id = Objects.requireNonNull(id);
    }

    public static TableKey of(String table, Long id) {
        return new TableKey(table, id);
    }

    public String getTable() {
        return table;
    }

    public Long getId() {
        return id;
    }

    @Override
    public String toString() {
        return table + "::" + id;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TableKey tableKey = (TableKey) o;
        return Objects.equals(table, tableKey.table) && Objects.equals(id, tableKey.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(table, id);
    }
}


package com.rgigroup.adjacencytable;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.Reader;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public class AdjacencyTableBuilder {
    private final DataSource dataSource;
    private final String prefix;

    public AdjacencyTableBuilder(DataSource dataSource, String prefix) {
        this.dataSource = Objects.requireNonNull(dataSource);
        this.prefix = prefix == null ? null : prefix.toUpperCase();
    }

    public AdjacencyTable build(String seedTable) throws SQLException {
        Map<String, AdjacencyEntry> entries = new HashMap<>();
        DatabaseMetaData meta = dataSource.getConnection().getMetaData();
        visit(meta, seedTable.toUpperCase(), entries);
        return new AdjacencyTable(entries, prefix);
    }

    public AdjacencyTable load(Reader in, AdjacencyTableSerializer serializer) throws IOException {
        Map<String, AdjacencyEntry> entries = serializer.deserialize(in);
        return new AdjacencyTable(entries, prefix);
    }

    void visit(DatabaseMetaData meta, String table, Map<String, AdjacencyEntry> entries) throws SQLException {
        if (!isAllowed(table) || entries.containsKey(table)) return;

        // mark as visiting to avoid infinite recursion on cyclic FKs
        entries.put(table, new AdjacencyEntry(java.util.Collections.emptyList(), java.util.Collections.emptyList()));

        // FK: imported keys
        java.util.List<TableRelation> fkRelations = new java.util.ArrayList<>();
        ResultSet imported = meta.getImportedKeys(null, null, table);
        while (imported.next()) {
            String pkTable = imported.getString("PKTABLE_NAME");
            String fkColumn = imported.getString("FKCOLUMN_NAME");
            if (isAllowed(pkTable)) {
                fkRelations.add(new TableRelation(pkTable.toUpperCase(), fkColumn.toUpperCase(), RelationType.FK));
                visit(meta, pkTable.toUpperCase(), entries);
            }
        }

        // References: exported keys
        java.util.List<TableRelation> refs = new java.util.ArrayList<>();
        ResultSet exported = meta.getExportedKeys(null, null, table);
        while (exported.next()) {
            String fkTable = exported.getString("FKTABLE_NAME");
            String fkColumn = exported.getString("FKCOLUMN_NAME");
            if (isAllowed(fkTable)) {
                refs.add(new TableRelation(fkTable.toUpperCase(), fkColumn.toUpperCase(), RelationType.REFERENCE));
                visit(meta, fkTable.toUpperCase(), entries);
            }
        }

        // replace placeholder with actual relations
        entries.put(table, new AdjacencyEntry(fkRelations, refs));
    }

    boolean isAllowed(String table) {
        if (table == null) return false;
        if (prefix == null || prefix.isEmpty()) return true;
        return table.toUpperCase().startsWith(prefix);
    }
}

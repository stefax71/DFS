package com.rgigroup.adjacencytable;

import javax.sql.DataSource;
import java.sql.*;
import java.util.*;

public class MigrationWriter {
    private final DataSource source;
    private final DataSource destination;
    private final TranslationMap translationMap;
    private final List<FieldTypeHandler> typeHandlers;
    private final AdjacencyTable adjacencyTable;
    private final Map<String, String> sourcePkFields = new HashMap<>();
    private final Map<String, String> destTablePkFields = new HashMap<>();

    public MigrationWriter(DataSource source, DataSource destination, TranslationMap translationMap, AdjacencyTable adjacencyTable, String seedTablePkField) {
        this.source = source;
        this.destination = destination;
        this.translationMap = translationMap;
        this.adjacencyTable = adjacencyTable;
        // PK fields will be discovered dynamically from DatabaseMetaData

        this.typeHandlers = new ArrayList<>();
        typeHandlers.add(new DateFieldTypeHandler());
        typeHandlers.add(new TimestampFieldTypeHandler());
        typeHandlers.add(new ClobFieldTypeHandler());
        typeHandlers.add(new DefaultFieldTypeHandler());
    }

    public void write(RowContext ctx) throws Exception {
        // Topological sort based on FK dependencies
        List<TableKey> orderedKeys = topologicalSort(ctx);
        
        for (TableKey key : orderedKeys) {
            SourceRow row = ctx.get(key);
            if (row == null) continue;

            String destTable = translationMap.resolveTable(key.getTable());
            String destPkField = getDestPkField(destTable);
            Map<String, Object> destFields = new LinkedHashMap<>();

            for (Map.Entry<String, Object> entry : row.getFields().entrySet()) {
                String srcField = entry.getKey();
                Object value = entry.getValue();

                // Skip PK field - let it auto-generate
                if (srcField.equals(getSourcePkField(key.getTable()))) {
                    continue;
                }

                // Resolve FK: translate srcId → dstId
                if (isFkField(key.getTable(), srcField)) {
                    String referencedTable = getReferencedTable(key.getTable(), srcField);
                    if (referencedTable != null && value instanceof Number) {
                        Long fkId = ((Number) value).longValue();
                        TableKey fkKey = TableKey.of(referencedTable, fkId);
                        Long dstId = ctx.resolveId(fkKey);
                        if (dstId != null) {
                            value = dstId;
                        } else {
                            // This should not happen after topological sort
                            System.out.println("ERROR: FK mapping still not available for " + fkKey);
                            continue;
                        }
                    }
                }

                String destField = translationMap.resolveField(key.getTable(), srcField);
                destFields.put(destField, value);
            }

            Long dstId = insertRow(destTable, destPkField, destFields);
            ctx.registerIdMapping(key, dstId);
        }
    }

    private List<TableKey> topologicalSort(RowContext ctx) throws Exception {
        Map<TableKey, List<TableKey>> dependencies = new HashMap<>();
        Set<TableKey> visited = new HashSet<>();
        List<TableKey> result = new ArrayList<>();

        // Build dependency graph
        for (TableKey key : ctx.getInsertionOrder()) {
            List<TableKey> deps = new ArrayList<>();
            SourceRow row = ctx.get(key);
            if (row != null) {
                AdjacencyEntry entry = adjacencyTable.get(key.getTable());
                if (entry != null) {
                    // Add all FK dependencies
                    for (TableRelation fk : entry.getFkRelations()) {
                        Object fkVal = row.get(fk.getJoinField());
                        if (fkVal instanceof Number) {
                            Long fkId = ((Number) fkVal).longValue();
                            TableKey fkKey = TableKey.of(fk.getRelatedTable(), fkId);
                            if (ctx.getVisited().containsKey(fkKey)) {
                                deps.add(fkKey);
                            }
                        }
                    }
                }
            }
            dependencies.put(key, deps);
        }

        // DFS topological sort
        for (TableKey key : ctx.getInsertionOrder()) {
            if (!visited.contains(key)) {
                dfsSort(key, dependencies, visited, result);
            }
        }

        return result;
    }

    private void dfsSort(TableKey key, Map<TableKey, List<TableKey>> dependencies, Set<TableKey> visited, List<TableKey> result) {
        if (visited.contains(key)) return;
        visited.add(key);

        // Visit dependencies first
        List<TableKey> deps = dependencies.get(key);
        if (deps != null) {
            for (TableKey dep : deps) {
                dfsSort(dep, dependencies, visited, result);
            }
        }

        result.add(key);
    }

    private Long insertRow(String destTable, String destPkField, Map<String, Object> fields) throws Exception {
        StringBuilder cols = new StringBuilder();
        StringBuilder vals = new StringBuilder();
        List<Object> values = new ArrayList<>();

        for (Map.Entry<String, Object> entry : fields.entrySet()) {
            // Skip null values
            if (entry.getValue() == null) continue;
            
            if (cols.length() > 0) {
                cols.append(", ");
                vals.append(", ");
            }
            cols.append(entry.getKey());
            vals.append("?");
            values.add(entry.getValue());
        }

        String sql = "INSERT INTO " + destTable + " (" + cols + ") VALUES (" + vals + ")";

        try (Connection conn = destination.getConnection()) {
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                for (int i = 0; i < values.size(); i++) {
                    Object val = values.get(i);
                    FieldTypeHandler handler = typeHandlers.stream()
                            .filter(h -> h.canHandle(val, Types.VARCHAR))
                            .findFirst()
                            .orElseThrow(() -> new IllegalStateException("No FieldTypeHandler found for value: " + val));
                    handler.setParameter(ps, i + 1, val, Types.VARCHAR);
                }

                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) {
                        return rs.getLong(1);
                    }
                }
            }
        }
        throw new Exception("Failed to insert row into " + destTable);
    }

    private String getSourcePkField(String srcTable) throws Exception {
        if (sourcePkFields.containsKey(srcTable)) {
            return sourcePkFields.get(srcTable);
        }
        // Discover PK from source DatabaseMetaData
        try (Connection conn = source.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet pkRs = meta.getPrimaryKeys(null, null, srcTable)) {
                if (pkRs.next()) {
                    String pkField = pkRs.getString("COLUMN_NAME").toUpperCase();
                    sourcePkFields.put(srcTable, pkField);
                    return pkField;
                }
            }
        }
        throw new Exception("Cannot determine primary key for source table: " + srcTable);
    }

    private String getDestPkField(String destTable) throws Exception {
        if (destTablePkFields.containsKey(destTable)) {
            return destTablePkFields.get(destTable);
        }
        // Discover PK from DatabaseMetaData
        try (Connection conn = destination.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet pkRs = meta.getPrimaryKeys(null, null, destTable)) {
                if (pkRs.next()) {
                    String pkField = pkRs.getString("COLUMN_NAME").toUpperCase();
                    destTablePkFields.put(destTable, pkField);
                    return pkField;
                }
            }
        }
        throw new Exception("Cannot determine primary key for table: " + destTable);
    }

    private boolean isFkField(String table, String field) {
        AdjacencyEntry entry = adjacencyTable.get(table);
        if (entry == null) return false;
        for (TableRelation fk : entry.getFkRelations()) {
            if (fk.getJoinField().equals(field)) return true;
        }
        return false;
    }

    private String getReferencedTable(String table, String field) {
        AdjacencyEntry entry = adjacencyTable.get(table);
        if (entry == null) return null;
        for (TableRelation fk : entry.getFkRelations()) {
            if (fk.getJoinField().equals(field)) {
                return fk.getRelatedTable();
            }
        }
        return null;
    }
}

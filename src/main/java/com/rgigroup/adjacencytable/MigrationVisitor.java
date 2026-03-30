package com.rgigroup.adjacencytable;

import javax.sql.DataSource;
import java.sql.*;
import java.util.*;

public class MigrationVisitor {
    private final AdjacencyTable adjacencyTable;
    private final DataSource source;
    private final Map<String, String> tablePkFields = new HashMap<>();

    public MigrationVisitor(AdjacencyTable adjacencyTable, DataSource source, String seedTablePkField) {
        this.adjacencyTable = adjacencyTable;
        this.source = source;
        // PK fields will be discovered dynamically from DatabaseMetaData
    }

    public void visit(TableKey key, RowContext ctx) throws Exception {
        if (ctx.isVisited(key)) return;

        SourceRow row = fetchRow(key.getTable(), key.getId());
        ctx.put(key, row);

        AdjacencyEntry entry = adjacencyTable.get(key.getTable());
        if (entry == null) return;

        // Visit FK relations
        for (TableRelation fk : entry.getFkRelations()) {
            Object val = row.get(fk.getJoinField());
            if (val instanceof Number) {
                Long fkId = ((Number) val).longValue();
                visit(TableKey.of(fk.getRelatedTable(), fkId), ctx);
            }
        }

        // Visit reference relations (children)
        for (TableRelation ref : entry.getReferenceRelations()) {
            List<SourceRow> children = fetchChildren(ref.getRelatedTable(), ref.getJoinField(), key.getId());
            for (SourceRow child : children) {
                visit(TableKey.of(ref.getRelatedTable(), child.getId()), ctx);
            }
        }

        ctx.addInsertionOrder(key);
    }

    private String getPkField(String table) throws Exception {
        if (tablePkFields.containsKey(table)) {
            return tablePkFields.get(table);
        }
        // Discover PK from DatabaseMetaData
        try (Connection conn = source.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet pkRs = meta.getPrimaryKeys(null, null, table)) {
                if (pkRs.next()) {
                    String pkField = pkRs.getString("COLUMN_NAME").toUpperCase();
                    tablePkFields.put(table, pkField);
                    return pkField;
                }
            }
        }
        throw new Exception("Cannot determine primary key for table: " + table);
    }

    private SourceRow fetchRow(String table, Long id) throws Exception {
        String pkField = getPkField(table);
        try (Connection conn = source.getConnection()) {
            String sql = "SELECT * FROM " + table + " WHERE " + pkField + " = " + id;
            try (Statement stmt = conn.createStatement()) {
                try (ResultSet rs = stmt.executeQuery(sql)) {
                    if (rs.next()) {
                        Map<String, Object> fields = new LinkedHashMap<>();
                        int colCount = rs.getMetaData().getColumnCount();
                        for (int i = 1; i <= colCount; i++) {
                            String colName = rs.getMetaData().getColumnName(i).toUpperCase();
                            Object value = rs.getObject(i);
                            fields.put(colName, value);
                        }
                        return new SourceRow(id, fields);
                    }
                }
            }
        }
        throw new Exception("Row not found: " + table + "::" + id);
    }

    private List<SourceRow> fetchChildren(String table, String joinField, Long parentId) throws Exception {
        String pkField = getPkField(table);
        List<SourceRow> result = new ArrayList<>();
        try (Connection conn = source.getConnection()) {
            String sql = "SELECT * FROM " + table + " WHERE " + joinField + " = " + parentId;
            try (Statement stmt = conn.createStatement()) {
                try (ResultSet rs = stmt.executeQuery(sql)) {
                    while (rs.next()) {
                        Map<String, Object> fields = new LinkedHashMap<>();
                        int colCount = rs.getMetaData().getColumnCount();
                        Long id = null;
                        for (int i = 1; i <= colCount; i++) {
                            String colName = rs.getMetaData().getColumnName(i).toUpperCase();
                            Object value = rs.getObject(i);
                            fields.put(colName, value);
                            if (colName.equals(pkField) && value instanceof Number) {
                                id = ((Number) value).longValue();
                            }
                        }
                        if (id != null) {
                            result.add(new SourceRow(id, fields));
                        }
                    }
                }
            }
        }
        return result;
    }
}

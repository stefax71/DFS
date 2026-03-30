package com.rgigroup.adjacencytable;

import org.junit.Before;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

public class AdjacencyPrinterTest {
    private Connection conn;

    @Before
    public void setUp() throws Exception {
        // Use unique DB name to avoid conflicts with other tests
        conn = DriverManager.getConnection("jdbc:h2:mem:adjacencyprinter_test;DB_CLOSE_DELAY=-1");
        try (Statement s = conn.createStatement()) {
            java.nio.file.Path ddl = java.nio.file.Paths.get("docs", "ddl.sql");
            String sql = new String(java.nio.file.Files.readAllBytes(ddl), StandardCharsets.UTF_8);
            sql = sql.replace("`", "");
            for (String stmt : sql.split(";")) {
                String t = stmt.trim();
                if (!t.isEmpty()) s.execute(t);
            }
        }
    }

    @Test
    public void printAdjacencyTable() throws Exception {
        javax.sql.DataSource ds = new TestDataSource("jdbc:h2:mem:test;DB_CLOSE_DELAY=-1");
        AdjacencyTableBuilder builder = new AdjacencyTableBuilder(ds, null);
        AdjacencyTable table = builder.build("SOGGETTO");

        com.fasterxml.jackson.databind.ObjectMapper m = SerializationConfig.jsonMapper();
        System.out.println("\n========== ADJACENCY TABLE (JSON) ==========\n");
        m.writerWithDefaultPrettyPrinter().writeValue(System.out, normalize(table));
        System.out.println("\n========== END ADJACENCY TABLE ==========\n");
    }

    private java.util.Map<String,Object> normalize(AdjacencyTable table) {
        java.util.Map<String,Object> root = new java.util.LinkedHashMap<>();
        root.put("prefix", table.getPrefix());
        java.util.Map<String,Object> entries = new java.util.TreeMap<>();
        for (String t : table.tables()) {
            AdjacencyEntry e = table.get(t);
            java.util.Map<String,Object> em = new java.util.LinkedHashMap<>();
            java.util.List<java.util.Map<String,Object>> fks = new java.util.ArrayList<>();
            for (TableRelation r : e.getFkRelations()) {
                java.util.Map<String,Object> m = new java.util.LinkedHashMap<>();
                m.put("relatedTable", r.getRelatedTable());
                m.put("joinField", r.getJoinField());
                m.put("relationType", r.getRelationType().name());
                fks.add(m);
            }
            fks.sort(java.util.Comparator.comparing(o -> (String)o.get("joinField")));
            java.util.List<java.util.Map<String,Object>> refs = new java.util.ArrayList<>();
            for (TableRelation r : e.getReferenceRelations()) {
                java.util.Map<String,Object> m = new java.util.LinkedHashMap<>();
                m.put("relatedTable", r.getRelatedTable());
                m.put("joinField", r.getJoinField());
                m.put("relationType", r.getRelationType().name());
                refs.add(m);
            }
            refs.sort(java.util.Comparator.comparing(o -> (String)o.get("joinField")));
            em.put("fkRelations", fks);
            em.put("referenceRelations", refs);
            entries.put(t, em);
        }
        root.put("entries", entries);
        return root;
    }

    private static class TestDataSource implements javax.sql.DataSource {
        private final String url;
        TestDataSource(String url) { this.url = url; }
        @Override
        public java.sql.Connection getConnection() throws java.sql.SQLException {
            return java.sql.DriverManager.getConnection(url);
        }
        @Override
        public java.sql.Connection getConnection(String user, String password) throws java.sql.SQLException {
            return java.sql.DriverManager.getConnection(url, user, password);
        }
        @Override
        public java.io.PrintWriter getLogWriter() throws java.sql.SQLException { return null; }
        @Override
        public void setLogWriter(java.io.PrintWriter out) throws java.sql.SQLException {}
        @Override
        public void setLoginTimeout(int seconds) throws java.sql.SQLException {}
        @Override
        public int getLoginTimeout() throws java.sql.SQLException { return 0; }
        @Override
        public java.util.logging.Logger getParentLogger() throws java.sql.SQLFeatureNotSupportedException {
            throw new java.sql.SQLFeatureNotSupportedException();
        }
        @Override
        public <T> T unwrap(Class<T> iface) throws java.sql.SQLException {
            if (iface.isInstance(this)) return iface.cast(this);
            throw new java.sql.SQLException("Not a wrapper");
        }
        @Override
        public boolean isWrapperFor(Class<?> iface) throws java.sql.SQLException {
            return iface.isInstance(this);
        }
    }
}


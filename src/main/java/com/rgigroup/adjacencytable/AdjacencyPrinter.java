package com.rgigroup.adjacencytable;

import com.fasterxml.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Logger;

public class AdjacencyPrinter {
    /**
     * Usage:
     * java -cp target/DAGTransfer-1.0-SNAPSHOT.jar:$CLASSPATH com.rgigroup.adjacencytable.AdjacencyPrinter [seedTable]
     * (ensure H2 jar is in classpath, e.g., during test/dev)
     * Default seedTable: SOGGETTO
     */
    public static void main(String[] args) throws Exception {
        String seed = args.length > 0 ? args[0] : "SOGGETTO";
        // create in-memory H2 and run docs/ddl.sql
        String url = "jdbc:h2:mem:dump;DB_CLOSE_DELAY=-1";
        try (Connection c = DriverManager.getConnection(url)) {
            try (java.sql.Statement s = c.createStatement()) {
                java.nio.file.Path ddl = java.nio.file.Paths.get("docs", "ddl.sql");
                String sql = new String(java.nio.file.Files.readAllBytes(ddl), StandardCharsets.UTF_8);
                sql = sql.replace("`", "");
                for (String stmt : sql.split(";")) {
                    String t = stmt.trim();
                    if (!t.isEmpty()) s.execute(t);
                }
            }
        }

        // simple DataSource wrapper around DriverManager
        DataSource ds = new DriverManagerDataSource(url);

        AdjacencyTableBuilder builder = new AdjacencyTableBuilder(ds, null);
        AdjacencyTable table = builder.build(seed.toUpperCase());

        // normalize and print as pretty JSON
        ObjectMapper m = SerializationConfig.jsonMapper();
        Map<String, Object> normalized = normalize(table);
        m.writerWithDefaultPrettyPrinter().writeValue(System.out, normalized);
    }

    private static Map<String,Object> normalize(AdjacencyTable table) {
        // reuse same normalization as tests to produce stable output
        Map<String, Object> root = new LinkedHashMap<>();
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

    /**
     * Simple DataSource implementation wrapping DriverManager
     */
    private static class DriverManagerDataSource implements DataSource {
        private final String url;

        DriverManagerDataSource(String url) {
            this.url = url;
        }

        @Override
        public Connection getConnection() throws SQLException {
            return DriverManager.getConnection(url);
        }

        @Override
        public Connection getConnection(String user, String password) throws SQLException {
            return DriverManager.getConnection(url, user, password);
        }

        @Override
        public PrintWriter getLogWriter() throws SQLException {
            return null;
        }

        @Override
        public void setLogWriter(PrintWriter out) throws SQLException {}

        @Override
        public void setLoginTimeout(int seconds) throws SQLException {}

        @Override
        public int getLoginTimeout() throws SQLException {
            return 0;
        }

        @Override
        public Logger getParentLogger() throws SQLFeatureNotSupportedException {
            throw new SQLFeatureNotSupportedException();
        }

        @Override
        public <T> T unwrap(Class<T> iface) throws SQLException {
            if (iface.isInstance(this)) return iface.cast(this);
            throw new SQLException("Not a wrapper for " + iface);
        }

        @Override
        public boolean isWrapperFor(Class<?> iface) throws SQLException {
            return iface.isInstance(this);
        }
    }
}

package com.rgigroup.adjacencytable;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.*;

import static org.junit.Assert.assertEquals;

public class AdjacencyTableBuilderTest {
    private Connection conn;

    @Before
    public void setUp() throws Exception {
        conn = DriverManager.getConnection("jdbc:h2:mem:test;DB_CLOSE_DELAY=-1");
        try (Statement s = conn.createStatement()) {
            // execute DDL from docs/ddl.sql
            java.nio.file.Path ddl = java.nio.file.Paths.get("docs", "ddl.sql");
            String sql = new String(java.nio.file.Files.readAllBytes(ddl), StandardCharsets.UTF_8);
            // H2 expects standard identifiers; remove backticks used in the original DDL
            sql = sql.replace("`", "");
            for (String stmt : sql.split(";")) {
                String t = stmt.trim();
                if (!t.isEmpty()) s.execute(t);
            }
        }
    }

    @After
    public void tearDown() throws Exception {
        if (conn != null) conn.close();
    }

    private Map<String, Object> normalize(AdjacencyTable table) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("prefix", table.getPrefix());
        Map<String, Object> entries = new TreeMap<>();
        for (String t : table.tables()) {
            AdjacencyEntry e = table.get(t);
            Map<String, Object> em = new LinkedHashMap<>();
            List<Map<String, Object>> fks = new ArrayList<>();
            for (TableRelation r : e.getFkRelations()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("relatedTable", r.getRelatedTable());
                m.put("joinField", r.getJoinField());
                m.put("relationType", r.getRelationType().name());
                fks.add(m);
            }
            fks.sort(Comparator.comparing(o -> (String)o.get("joinField")));
            List<Map<String, Object>> refs = new ArrayList<>();
            for (TableRelation r : e.getReferenceRelations()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("relatedTable", r.getRelatedTable());
                m.put("joinField", r.getJoinField());
                m.put("relationType", r.getRelationType().name());
                refs.add(m);
            }
            refs.sort(Comparator.comparing(o -> (String)o.get("joinField")));
            em.put("fkRelations", fks);
            em.put("referenceRelations", refs);
            entries.put(t, em);
        }
        root.put("entries", entries);
        return root;
    }

    @Test
    public void buildsExpectedAdjacency() throws Exception {
        javax.sql.DataSource ds = new org.h2.jdbcx.JdbcDataSource();
        ((org.h2.jdbcx.JdbcDataSource) ds).setURL("jdbc:h2:mem:test;DB_CLOSE_DELAY=-1");

        AdjacencyTableBuilder builder = new AdjacencyTableBuilder(ds, null);
        AdjacencyTable table = builder.build("SOGGETTO");

        // load expected
        com.fasterxml.jackson.databind.ObjectMapper m = SerializationConfig.jsonMapper();
        Map rawExpected = m.readValue(java.nio.file.Files.newBufferedReader(java.nio.file.Paths.get("src/test/resources/expected_adjacency.json"), StandardCharsets.UTF_8), Map.class);
        Map expected = normalizeExpected(rawExpected);

        Map actual = normalize(table);
        assertEquals(expected, actual);
    }

    @SuppressWarnings("unchecked")
    private Map<String,Object> normalizeExpected(Map raw) {
        Map<String,Object> root = new LinkedHashMap<>();
        Object prefix = raw.get("prefix");
        root.put("prefix", prefix);
        Map<?,?> entriesRaw = (Map<?,?>) raw.get("entries");
        Map<String,Object> entries = new TreeMap<>();
        for (Object keyObj : entriesRaw.keySet()) {
            String t = keyObj.toString();
            Map<?,?> emRaw = (Map<?,?>) entriesRaw.get(keyObj);
            Map<String,Object> em = new LinkedHashMap<>();
            List<Map<String,Object>> fks = new ArrayList<>();
            List<Map<String,Object>> refs = new ArrayList<>();
            java.util.List<?> fkRaw = (java.util.List<?>) emRaw.get("fkRelations");
            if (fkRaw != null) {
                for (Object o : fkRaw) {
                    Map<?,?> m0 = (Map<?,?>) o;
                    Map<String,Object> m1 = new LinkedHashMap<>();
                    m1.put("relatedTable", m0.get("relatedTable"));
                    m1.put("joinField", m0.get("joinField"));
                    m1.put("relationType", m0.get("relationType"));
                    fks.add(m1);
                }
            }
            java.util.List<?> refRaw = (java.util.List<?>) emRaw.get("referenceRelations");
            if (refRaw != null) {
                for (Object o : refRaw) {
                    Map<?,?> m0 = (Map<?,?>) o;
                    Map<String,Object> m1 = new LinkedHashMap<>();
                    m1.put("relatedTable", m0.get("relatedTable"));
                    m1.put("joinField", m0.get("joinField"));
                    m1.put("relationType", m0.get("relationType"));
                    refs.add(m1);
                }
            }
            fks.sort(Comparator.comparing(o -> (String)o.get("joinField")));
            refs.sort(Comparator.comparing(o -> (String)o.get("joinField")));
            em.put("fkRelations", fks);
            em.put("referenceRelations", refs);
            entries.put(t, em);
        }
        root.put("entries", entries);
        return root;
    }
}

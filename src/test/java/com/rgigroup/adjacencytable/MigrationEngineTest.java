package com.rgigroup.adjacencytable;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

import static org.junit.Assert.*;

public class MigrationEngineTest {
    private Connection italianConn;
    private Connection englishConn;

    @Before
    public void setUp() throws Exception {
        // Italian DB (source)
        italianConn = DriverManager.getConnection("jdbc:h2:mem:italian;DB_CLOSE_DELAY=-1");
        try (Statement s = italianConn.createStatement()) {
            java.nio.file.Path ddl = java.nio.file.Paths.get("docs", "ddl.sql");
            String sql = new String(java.nio.file.Files.readAllBytes(ddl), StandardCharsets.UTF_8);
            sql = sql.replace("`", "");
            for (String stmt : sql.split(";")) {
                String t = stmt.trim();
                if (!t.isEmpty()) s.execute(t);
            }

            // Insert test data
            s.execute("INSERT INTO Soggetto (IdSoggetto, Nome, Cognome) VALUES (1, 'Mario', 'Rossi')");
            s.execute("INSERT INTO DatiVariabili (IdDatiVariabili, Indirizzo, Telefono) VALUES (1, 'Via Roma 1', '123456')");
            s.execute("INSERT INTO Versione (IdVersione, IdSoggetto, IdDatiVariabili) VALUES (1, 1, 1)");
            s.execute("UPDATE Soggetto SET UltimaVersione = 1, UltimiDatiVariabili = 1 WHERE IdSoggetto = 1");
        }

        // English DB (destination) - create English schema
        englishConn = DriverManager.getConnection("jdbc:h2:mem:english;DB_CLOSE_DELAY=-1");
        try (Statement s = englishConn.createStatement()) {
            s.execute("CREATE TABLE Subject (" +
                    "  IdSubject integer PRIMARY KEY AUTO_INCREMENT," +
                    "  FirstName varchar(255)," +
                    "  LastName varchar(255)," +
                    "  LastVersion integer," +
                    "  LastVariableData integer" +
                    ")");
            s.execute("CREATE TABLE VariableData (" +
                    "  IdVariableData integer PRIMARY KEY AUTO_INCREMENT," +
                    "  Address varchar(255)," +
                    "  Phone varchar(255)" +
                    ")");
            s.execute("CREATE TABLE Version (" +
                    "  IdVersion integer PRIMARY KEY AUTO_INCREMENT," +
                    "  IdSubject integer," +
                    "  IdVariableData integer" +
                    ")");
            s.execute("ALTER TABLE Subject ADD FOREIGN KEY (LastVersion) REFERENCES Version (IdVersion)");
            s.execute("ALTER TABLE Subject ADD FOREIGN KEY (LastVariableData) REFERENCES VariableData (IdVariableData)");
            s.execute("ALTER TABLE Version ADD FOREIGN KEY (IdSubject) REFERENCES Subject (IdSubject)");
            s.execute("ALTER TABLE Version ADD FOREIGN KEY (IdVariableData) REFERENCES VariableData (IdVariableData)");
        }
    }

    @After
    public void tearDown() throws Exception {
        if (italianConn != null) italianConn.close();
        if (englishConn != null) englishConn.close();
    }

    @Test
    public void migrateWithTranslation() throws Exception {
        System.out.println("\n" + "=".repeat(70));
        System.out.println("START MIGRATION TEST: ITALIAN -> ENGLISH");
        System.out.println("=".repeat(70) + "\n");

        // Print source data (Italian DB)
        System.out.println("--- SOURCE DATA (ITALIAN DB) ---\n");
        printItalianData();

        // Italian datasource
        javax.sql.DataSource italianDS = new TestDataSource("jdbc:h2:mem:italian;DB_CLOSE_DELAY=-1");
        // English datasource
        javax.sql.DataSource englishDS = new TestDataSource("jdbc:h2:mem:english;DB_CLOSE_DELAY=-1");

        // Build adjacency table from Italian schema
        System.out.println("\n--- BUILDING ADJACENCY TABLE ---\n");
        AdjacencyTableBuilder builder = new AdjacencyTableBuilder(italianDS, null);
        AdjacencyTable adjacencyTable = builder.build("SOGGETTO");
        System.out.println("Adjacency table built. Tables: " + adjacencyTable.tables());

        // Create translation map: Italian → English
        System.out.println("\n--- CREATING TRANSLATION MAP ---\n");
        SimpleTranslationMap translationMap = new SimpleTranslationMap();
        
        // Table translations
        translationMap.addTableTranslation("SOGGETTO", "SUBJECT");
        translationMap.addTableTranslation("DATIVARIABILI", "VARIABLEDATA");
        translationMap.addTableTranslation("VERSIONE", "VERSION");
        System.out.println("Table translations:");
        System.out.println("  SOGGETTO -> SUBJECT");
        System.out.println("  DATIVARIABILI -> VARIABLEDATA");
        System.out.println("  VERSIONE -> VERSION");
        
        // Field translations
        translationMap.addFieldTranslation("SOGGETTO", "IDSOGGETTO", "IDSUBJECT");
        translationMap.addFieldTranslation("SOGGETTO", "NOME", "FIRSTNAME");
        translationMap.addFieldTranslation("SOGGETTO", "COGNOME", "LASTNAME");
        translationMap.addFieldTranslation("SOGGETTO", "ULTIMAVERSIONE", "LASTVERSION");
        translationMap.addFieldTranslation("SOGGETTO", "ULTIMIDATIVARIABILI", "LASTVARIABLEDATA");

        translationMap.addFieldTranslation("DATIVARIABILI", "IDDATIVARIABILI", "IDVARIABLEDATA");
        translationMap.addFieldTranslation("DATIVARIABILI", "INDIRIZZO", "ADDRESS");
        translationMap.addFieldTranslation("DATIVARIABILI", "TELEFONO", "PHONE");

        translationMap.addFieldTranslation("VERSIONE", "IDVERSIONE", "IDVERSION");
        translationMap.addFieldTranslation("VERSIONE", "IDSOGGETTO", "IDSUBJECT");
        translationMap.addFieldTranslation("VERSIONE", "IDDATIVARIABILI", "IDVARIABLEDATA");
        
        System.out.println("\nField translations for SOGGETTO:");
        System.out.println("  IDSOGGETTO -> IDSUBJECT");
        System.out.println("  NOME -> FIRSTNAME");
        System.out.println("  COGNOME -> LASTNAME");

        // Create visitor and writer
        System.out.println("\n--- EXECUTING MIGRATION ---\n");
        MigrationVisitor visitor = new MigrationVisitor(adjacencyTable, italianDS, "IDSOGGETTO");
        MigrationWriter writer = new MigrationWriter(italianDS, englishDS, translationMap, adjacencyTable, "IDSUBJECT");

        // Create and run engine
        MigrationEngine engine = new MigrationEngine("SOGGETTO", visitor, writer);
        RowContext ctx = engine.migrate(1L);

        System.out.println("Migration completed!");
        System.out.println("Insertion order: " + ctx.getInsertionOrder());
        System.out.println("Number of rows visited: " + ctx.getVisited().size());
        System.out.println("ID mappings: ");
        for (TableKey key : ctx.getInsertionOrder()) {
            Long mappedId = ctx.resolveId(key);
            System.out.println("  " + key + " -> dst_id=" + mappedId);
        }

        // Print destination data (English DB)
        System.out.println("\n--- DESTINATION DATA (ENGLISH DB) ---\n");
        printEnglishData(englishDS);

        // Verify data in English DB
        System.out.println("\n--- VERIFICATION ASSERTIONS ---\n");
        try (java.sql.Connection conn = englishDS.getConnection()) {
            try (java.sql.Statement stmt = conn.createStatement()) {
                // Check VariableData (should be inserted first due to topological sort)
                java.sql.ResultSet rs = stmt.executeQuery("SELECT * FROM VariableData");
                assertTrue("VariableData should exist", rs.next());
                long varDataId = rs.getLong("IdVariableData");
                assertEquals("Via Roma 1", rs.getString("Address"));
                assertEquals("123456", rs.getString("Phone"));
                System.out.println("✓ VariableData verified: ID=" + varDataId + ", Address=" + rs.getString("Address") + ", Phone=" + rs.getString("Phone"));
                rs.close();

                // Check Subject (should have FK references to Version and VariableData)
                rs = stmt.executeQuery("SELECT * FROM Subject WHERE IdSubject = 1");
                assertTrue("Subject should exist", rs.next());
                assertEquals("Mario", rs.getString("FirstName"));
                assertEquals("Rossi", rs.getString("LastName"));
                long lastVersionId = rs.getLong("LastVersion");
                long lastVarDataId = rs.getLong("LastVariableData");
                assertNotNull("LastVersion should be set", lastVersionId);
                assertNotNull("LastVariableData should be set", lastVarDataId);
                assertEquals("LastVariableData should point to the migrated VariableData", varDataId, lastVarDataId);
                System.out.println("✓ Subject verified: ID=1, FirstName=" + rs.getString("FirstName") + ", LastName=" + rs.getString("LastName"));
                System.out.println("  - LastVersion FK points to: " + lastVersionId);
                System.out.println("  - LastVariableData FK points to: " + lastVarDataId);
                rs.close();

                // Check Version (should reference Subject and VariableData with correct IDs)
                rs = stmt.executeQuery("SELECT * FROM Version WHERE IdVersion = 1");
                assertTrue("Version should exist", rs.next());
                long versionSubjectId = rs.getLong("IdSubject");
                long versionVarDataId = rs.getLong("IdVariableData");
                assertEquals("Version.IdSubject should point to migrated Subject", 1L, versionSubjectId);
                assertEquals("Version.IdVariableData should point to migrated VariableData", varDataId, versionVarDataId);
                System.out.println("✓ Version verified: ID=1, IdSubject=" + versionSubjectId + ", IdVariableData=" + versionVarDataId);
                rs.close();

                // Count total rows migrated
                rs = stmt.executeQuery("SELECT COUNT(*) as cnt FROM Subject");
                rs.next();
                int subjectCount = rs.getInt("cnt");
                rs.close();
                
                rs = stmt.executeQuery("SELECT COUNT(*) as cnt FROM VariableData");
                rs.next();
                int varDataCount = rs.getInt("cnt");
                rs.close();
                
                rs = stmt.executeQuery("SELECT COUNT(*) as cnt FROM Version");
                rs.next();
                int versionCount = rs.getInt("cnt");
                rs.close();

                System.out.println("\n✓ Row counts:");
                System.out.println("  - Subject: " + subjectCount + " row(s)");
                System.out.println("  - VariableData: " + varDataCount + " row(s)");
                System.out.println("  - Version: " + versionCount + " row(s)");

                assertEquals("Should have 1 Subject", 1, subjectCount);
                assertEquals("Should have 1 VariableData", 1, varDataCount);
                assertEquals("Should have 1 Version", 1, versionCount);
            }
        }

        System.out.println("\n" + "=".repeat(70));
        System.out.println("TEST PASSED: All data successfully migrated and verified!");
        System.out.println("=".repeat(70) + "\n");
    }

    private void printItalianData() throws Exception {
        try (java.sql.Connection conn = italianConn.createStatement().getConnection()) {
            try (java.sql.Statement stmt = conn.createStatement()) {
                System.out.println("Soggetto table:");
                java.sql.ResultSet rs = stmt.executeQuery("SELECT * FROM Soggetto");
                while (rs.next()) {
                    System.out.println("  ID=" + rs.getLong("IdSoggetto") + ", Nome=" + rs.getString("Nome") +
                            ", Cognome=" + rs.getString("Cognome") + ", UltimaVersione=" + rs.getLong("UltimaVersione") +
                            ", UltimiDatiVariabili=" + rs.getLong("UltimiDatiVariabili"));
                }
                rs.close();

                System.out.println("\nDatiVariabili table:");
                rs = stmt.executeQuery("SELECT * FROM DatiVariabili");
                while (rs.next()) {
                    System.out.println("  ID=" + rs.getLong("IdDatiVariabili") + ", Indirizzo=" + rs.getString("Indirizzo") +
                            ", Telefono=" + rs.getString("Telefono"));
                }
                rs.close();

                System.out.println("\nVersione table:");
                rs = stmt.executeQuery("SELECT * FROM Versione");
                while (rs.next()) {
                    System.out.println("  ID=" + rs.getLong("IdVersione") + ", IdSoggetto=" + rs.getLong("IdSoggetto") +
                            ", IdDatiVariabili=" + rs.getLong("IdDatiVariabili"));
                }
                rs.close();
            }
        }
    }

    private void printEnglishData(javax.sql.DataSource englishDS) throws Exception {
        try (java.sql.Connection conn = englishDS.getConnection()) {
            try (java.sql.Statement stmt = conn.createStatement()) {
                System.out.println("Subject table:");
                java.sql.ResultSet rs = stmt.executeQuery("SELECT * FROM Subject");
                while (rs.next()) {
                    System.out.println("  ID=" + rs.getLong("IdSubject") + ", FirstName=" + rs.getString("FirstName") +
                            ", LastName=" + rs.getString("LastName") + ", LastVersion=" + rs.getObject("LastVersion") +
                            ", LastVariableData=" + rs.getObject("LastVariableData"));
                }
                rs.close();

                System.out.println("\nVariableData table:");
                rs = stmt.executeQuery("SELECT * FROM VariableData");
                while (rs.next()) {
                    System.out.println("  ID=" + rs.getLong("IdVariableData") + ", Address=" + rs.getString("Address") +
                            ", Phone=" + rs.getString("Phone"));
                }
                rs.close();

                System.out.println("\nVersion table:");
                rs = stmt.executeQuery("SELECT * FROM Version");
                while (rs.next()) {
                    System.out.println("  ID=" + rs.getLong("IdVersion") + ", IdSubject=" + rs.getLong("IdSubject") +
                            ", IdVariableData=" + rs.getLong("IdVariableData"));
                }
                rs.close();
            }
        }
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


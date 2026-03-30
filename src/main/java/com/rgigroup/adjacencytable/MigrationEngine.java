package com.rgigroup.adjacencytable;

public class MigrationEngine {
    private final String seedTable;
    private final MigrationVisitor visitor;
    private final MigrationWriter writer;

    public MigrationEngine(String seedTable, MigrationVisitor visitor, MigrationWriter writer) {
        this.seedTable = seedTable;
        this.visitor = visitor;
        this.writer = writer;
    }

    public RowContext migrate(Long seedId) throws Exception {
        RowContext ctx = new RowContext();
        visitor.visit(TableKey.of(seedTable, seedId), ctx);
        writer.write(ctx);
        return ctx;
    }
}


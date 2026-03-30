package com.rgigroup.adjacencytable;

import java.util.Collections;
import java.util.List;

public class AdjacencyEntry {
    private final List<TableRelation> fkRelations;
    private final List<TableRelation> referenceRelations;

    public AdjacencyEntry(List<TableRelation> fkRelations, List<TableRelation> referenceRelations) {
        this.fkRelations = fkRelations == null ? Collections.emptyList() : Collections.unmodifiableList(fkRelations);
        this.referenceRelations = referenceRelations == null ? Collections.emptyList() : Collections.unmodifiableList(referenceRelations);
    }

    public List<TableRelation> getFkRelations() {
        return fkRelations;
    }

    public List<TableRelation> getReferenceRelations() {
        return referenceRelations;
    }
}


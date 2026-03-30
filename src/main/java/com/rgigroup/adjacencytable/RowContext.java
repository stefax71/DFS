package com.rgigroup.adjacencytable;

import java.util.*;

public class RowContext {
    private final Map<TableKey, SourceRow> visited = new LinkedHashMap<>();
    private final Map<TableKey, Long> idMaps = new HashMap<>();
    private final List<TableKey> insertionOrder = new ArrayList<>();

    public boolean isVisited(TableKey key) {
        return visited.containsKey(key);
    }

    public void put(TableKey key, SourceRow row) {
        visited.put(key, row);
    }

    public void registerIdMapping(TableKey key, Long dstId) {
        idMaps.put(key, dstId);
    }

    public Long resolveId(TableKey key) {
        return idMaps.get(key);
    }

    public SourceRow get(TableKey key) {
        return visited.get(key);
    }

    public void addInsertionOrder(TableKey key) {
        insertionOrder.add(key);
    }

    public List<TableKey> getInsertionOrder() {
        return Collections.unmodifiableList(insertionOrder);
    }

    public Map<TableKey, SourceRow> getVisited() {
        return Collections.unmodifiableMap(visited);
    }
}

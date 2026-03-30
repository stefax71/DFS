package com.rgigroup.adjacencytable;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.util.HashMap;
import java.util.Map;

public class JsonAdjacencyTableSerializer implements AdjacencyTableSerializer {
    private final ObjectMapper mapper;

    public JsonAdjacencyTableSerializer(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void serialize(AdjacencyTable table, Writer out) throws IOException {
        Map<String, Object> root = new HashMap<>();
        root.put("prefix", table.getPrefix());
        Map<String, AdjacencyEntry> entries = new HashMap<>();
        for (String t : table.tables()) {
            entries.put(t, table.get(t));
        }
        root.put("entries", entries);
        mapper.writeValue(out, root);
    }

    @Override
    public Map<String, AdjacencyEntry> deserialize(Reader in) throws IOException {
        Map<String, Object> root = mapper.readValue(in, new TypeReference<Map<String, Object>>() {});
        Object entriesObj = root.get("entries");
        // convert entriesObj into the correct typed map
        return mapper.convertValue(entriesObj, new TypeReference<Map<String, AdjacencyEntry>>() {});
    }
}

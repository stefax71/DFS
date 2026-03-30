package com.rgigroup.adjacencytable;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.util.Map;

public interface AdjacencyTableSerializer {
    void serialize(AdjacencyTable table, Writer out) throws IOException;
    Map<String, AdjacencyEntry> deserialize(Reader in) throws IOException;
}


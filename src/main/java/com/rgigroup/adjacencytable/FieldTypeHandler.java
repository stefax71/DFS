package com.rgigroup.adjacencytable;

import java.sql.PreparedStatement;
import java.sql.SQLException;

public interface FieldTypeHandler {
    boolean canHandle(Object value, int targetSqlType);
    void setParameter(PreparedStatement ps, int index, Object value, int targetSqlType) throws SQLException;
}


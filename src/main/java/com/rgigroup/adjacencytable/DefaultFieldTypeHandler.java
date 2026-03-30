package com.rgigroup.adjacencytable;

import java.sql.PreparedStatement;
import java.sql.SQLException;

public class DefaultFieldTypeHandler implements FieldTypeHandler {
    @Override
    public boolean canHandle(Object value, int targetSqlType) {
        return true;
    }

    @Override
    public void setParameter(PreparedStatement ps, int index, Object value, int targetSqlType) throws SQLException {
        ps.setObject(index, value, targetSqlType);
    }
}


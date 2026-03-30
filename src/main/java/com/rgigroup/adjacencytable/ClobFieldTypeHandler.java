package com.rgigroup.adjacencytable;

import java.sql.Clob;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;

public class ClobFieldTypeHandler implements FieldTypeHandler {
    @Override
    public boolean canHandle(Object value, int targetSqlType) {
        if (value == null) return false;
        if (value instanceof Clob) return true;
        if (value instanceof String && targetSqlType == Types.CLOB) return true;
        return false;
    }

    @Override
    public void setParameter(PreparedStatement ps, int index, Object value, int targetSqlType) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.CLOB);
        } else if (value instanceof Clob) {
            ps.setClob(index, (Clob) value);
        } else if (value instanceof String) {
            ps.setString(index, (String) value);
        }
    }
}


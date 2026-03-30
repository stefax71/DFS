package com.rgigroup.adjacencytable;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;

public class TimestampFieldTypeHandler implements FieldTypeHandler {
    @Override
    public boolean canHandle(Object value, int targetSqlType) {
        if (value == null) return false;
        if (value instanceof Timestamp) return true;
        if (value instanceof java.util.Date && targetSqlType == Types.TIMESTAMP) return true;
        return false;
    }

    @Override
    public void setParameter(PreparedStatement ps, int index, Object value, int targetSqlType) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.TIMESTAMP);
        } else if (value instanceof Timestamp) {
            ps.setTimestamp(index, (Timestamp) value);
        } else if (value instanceof java.util.Date) {
            ps.setTimestamp(index, new Timestamp(((java.util.Date) value).getTime()));
        }
    }
}


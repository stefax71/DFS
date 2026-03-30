package com.rgigroup.adjacencytable;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;

public class DateFieldTypeHandler implements FieldTypeHandler {
    @Override
    public boolean canHandle(Object value, int targetSqlType) {
        if (value == null) return false;
        if (value instanceof Date) return true;
        if (value instanceof java.util.Date && targetSqlType == Types.DATE) return true;
        return false;
    }

    @Override
    public void setParameter(PreparedStatement ps, int index, Object value, int targetSqlType) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.DATE);
        } else if (value instanceof Date) {
            ps.setDate(index, (Date) value);
        } else if (value instanceof java.util.Date) {
            ps.setDate(index, new Date(((java.util.Date) value).getTime()));
        }
    }
}


package com.data.bridge.dialect;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

public class OracleDialect implements DbDialect {

    @Override
    public PreparedStatement prepareStreamStatement(Connection conn, String sql) throws SQLException {
        PreparedStatement ps = conn.prepareStatement(sql, java.sql.ResultSet.TYPE_FORWARD_ONLY, java.sql.ResultSet.CONCUR_READ_ONLY);
        ps.setFetchSize(1000);
        return ps;
    }

    @Override
    public String buildExtractSql(String tableName, String pkColumn) {
        if (pkColumn == null) return "SELECT * FROM \"" + tableName + "\"";
        return "SELECT * FROM \"" + tableName + "\" ORDER BY \"" + pkColumn + "\" ASC";
    }

    @Override
    public String buildUpsertSql(String tableName, List<String> columns, String pkColumn) {
        String colsMapped = columns.stream().map(c -> "\"" + c + "\"").collect(Collectors.joining(", "));
        String marks = columns.stream().map(c -> "?").collect(Collectors.joining(", "));
        
        if (pkColumn == null) {
            return "INSERT INTO \"" + tableName + "\" (" + colsMapped + ") VALUES (" + marks + ")";
        }

        // Oracle MERGE statement
        String updates = columns.stream()
                .filter(c -> !c.equalsIgnoreCase(pkColumn))
                .map(c -> "tgt.\"" + c + "\" = src.\"" + c + "\"")
                .collect(Collectors.joining(", "));
        
        String srcCols = columns.stream().map(c -> "? \"" + c + "\"").collect(Collectors.joining(", "));

        if (updates.isEmpty()) {
            return "INSERT INTO \"" + tableName + "\" (" + colsMapped + ") VALUES (" + marks + ")";
        }

        return "MERGE INTO \"" + tableName + "\" tgt " +
               "USING (SELECT " + srcCols + " FROM dual) src " +
               "ON (tgt.\"" + pkColumn + "\" = src.\"" + pkColumn + "\") " +
               "WHEN MATCHED THEN UPDATE SET " + updates + " " +
               "WHEN NOT MATCHED THEN INSERT (" + colsMapped + ") VALUES (" + columns.stream().map(c -> "src.\"" + c + "\"").collect(Collectors.joining(", ")) + ")";
    }

    @Override
    public String buildCreateTableSql(String tableName, java.sql.ResultSetMetaData metaData, String pkColumn) throws SQLException {
        // Oracle does not support IF NOT EXISTS natively before 23c, so we ignore it here or assume table doesnt exist and catch it in Executor
        StringBuilder sql = new StringBuilder("CREATE TABLE \"").append(tableName).append("\" (\n");
        int count = metaData.getColumnCount();
        for (int i = 1; i <= count; i++) {
            String colName = metaData.getColumnName(i);
            int colType = metaData.getColumnType(i);
            int size = metaData.getPrecision(i);
            
            String nativeType = "VARCHAR2(255)";
            switch(colType) {
                case java.sql.Types.INTEGER:
                case java.sql.Types.BIGINT:
                case java.sql.Types.SMALLINT: 
                case java.sql.Types.TINYINT: nativeType = "NUMBER"; break;
                case java.sql.Types.DOUBLE: 
                case java.sql.Types.FLOAT:
                case java.sql.Types.REAL:
                case java.sql.Types.DECIMAL: 
                case java.sql.Types.NUMERIC: nativeType = "NUMBER"; break;
                case java.sql.Types.VARCHAR: 
                case java.sql.Types.CHAR:
                case java.sql.Types.NVARCHAR:
                    if (size > 0 && size <= 4000) nativeType = "VARCHAR2(" + size + " CHAR)";
                    else nativeType = "CLOB";
                    break;
                case java.sql.Types.LONGVARCHAR:
                case java.sql.Types.CLOB: nativeType = "CLOB"; break;
                case java.sql.Types.DATE: 
                case java.sql.Types.TIMESTAMP: nativeType = "TIMESTAMP"; break;
                case java.sql.Types.BOOLEAN: 
                case java.sql.Types.BIT: nativeType = "NUMBER(1)"; break;
                case java.sql.Types.BLOB:
                case java.sql.Types.BINARY:
                case java.sql.Types.VARBINARY: nativeType = "BLOB"; break;
                default: nativeType = "CLOB";
            }
            sql.append("  \"").append(colName).append("\" ").append(nativeType);
            if (i < count) sql.append(",\n");
            else if (pkColumn != null) sql.append(",\n  PRIMARY KEY (\"").append(pkColumn).append("\")");
            sql.append("\n");
        }
        sql.append(")");
        return sql.toString();
    }
}

package com.data.bridge.dialect;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

/**
 * MySQL specific implementation of the Database Dialect.
 */
public class MySqlDialect implements DbDialect {

    @Override
    public PreparedStatement prepareStreamStatement(Connection conn, String sql) throws SQLException {
        // MySQL requires TYPE_FORWARD_ONLY and CONCUR_READ_ONLY with fetchSize = Integer.MIN_VALUE to stream
        PreparedStatement ps = conn.prepareStatement(sql, 
                java.sql.ResultSet.TYPE_FORWARD_ONLY, 
                java.sql.ResultSet.CONCUR_READ_ONLY);
        ps.setFetchSize(Integer.MIN_VALUE);
        return ps;
    }

    @Override
    public String buildExtractSql(String tableName, String pkColumn) {
        if (pkColumn == null) return "SELECT * FROM `" + tableName + "`";
        return "SELECT * FROM `" + tableName + "` ORDER BY `" + pkColumn + "` ASC";
    }

    @Override
    public String buildUpsertSql(String tableName, List<String> columns, String pkColumn) {
        // MySQL ON DUPLICATE KEY UPDATE syntax
        String cols = columns.stream().map(c -> "`" + c + "`").collect(Collectors.joining(", "));
        String marks = columns.stream().map(c -> "?").collect(Collectors.joining(", "));
        
        String updates = pkColumn == null ? "" : columns.stream()
                .filter(c -> !c.equalsIgnoreCase(pkColumn))
                .map(c -> "`" + c + "` = VALUES(`" + c + "`)")
                .collect(Collectors.joining(", "));

        if (updates.isEmpty() || pkColumn == null) {
            return "INSERT INTO `" + tableName + "` (" + cols + ") VALUES (" + marks + ")";
        }

        return "INSERT INTO `" + tableName + "` (" + cols + ") VALUES (" + marks + ") " +
               "ON DUPLICATE KEY UPDATE " + updates;
    }

    @Override
    public String buildCreateTableSql(String tableName, java.sql.ResultSetMetaData metaData, String pkColumn) throws SQLException {
        StringBuilder sql = new StringBuilder("CREATE TABLE IF NOT EXISTS `").append(tableName).append("` (\n");
        int count = metaData.getColumnCount();
        for (int i = 1; i <= count; i++) {
            String colName = metaData.getColumnName(i);
            int colType = metaData.getColumnType(i);
            int size = metaData.getPrecision(i);
            
            String nativeType = "VARCHAR(255)";
            switch(colType) {
                case java.sql.Types.INTEGER: nativeType = "INT"; break;
                case java.sql.Types.BIGINT: nativeType = "BIGINT"; break;
                case java.sql.Types.SMALLINT: 
                case java.sql.Types.TINYINT: nativeType = "TINYINT"; break;
                case java.sql.Types.DOUBLE: 
                case java.sql.Types.FLOAT:
                case java.sql.Types.REAL: nativeType = "DOUBLE"; break;
                case java.sql.Types.DECIMAL: 
                case java.sql.Types.NUMERIC: nativeType = "DECIMAL(20,4)"; break;
                case java.sql.Types.VARCHAR: 
                case java.sql.Types.CHAR:
                case java.sql.Types.NVARCHAR:
                    if (size > 0 && size <= 16383) nativeType = "VARCHAR(" + size + ")";
                    else nativeType = "LONGTEXT";
                    break;
                case java.sql.Types.LONGVARCHAR:
                case java.sql.Types.CLOB: nativeType = "LONGTEXT"; break;
                case java.sql.Types.DATE: nativeType = "DATE"; break;
                case java.sql.Types.TIMESTAMP: nativeType = "DATETIME"; break;
                case java.sql.Types.BOOLEAN: 
                case java.sql.Types.BIT: nativeType = "TINYINT(1)"; break;
                case java.sql.Types.BLOB:
                case java.sql.Types.BINARY:
                case java.sql.Types.VARBINARY: nativeType = "LONGBLOB"; break;
                default: nativeType = "LONGTEXT";
            }
            sql.append("  `").append(colName).append("` ").append(nativeType);
            if (i < count) sql.append(",\n");
            else if (pkColumn != null) sql.append(",\n  PRIMARY KEY (`").append(pkColumn).append("`)");
            sql.append("\n");
        }
        sql.append(")");
        return sql.toString();
    }
}

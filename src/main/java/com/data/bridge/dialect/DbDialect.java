package com.data.bridge.dialect;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

/**
 * Database Dialect SPI interface
 * Defines database-specific operations for extracting and loading data.
 */
public interface DbDialect {
    
    /**
     * Prepares a statement for stream reading.
     * For instance, MySQL uses Integer.MIN_VALUE as fetch size to enable stream reading.
     */
    PreparedStatement prepareStreamStatement(Connection conn, String sql) throws SQLException;

    /**
     * Builds the SQL statement for data extraction.
     * Usually includes checkpoint/pagination queries for large tables.
     */
    String buildExtractSql(String tableName, String pkColumn);

    /**
     * Builds the Upsert (Insert or Update) SQL statement.
     * e.g., ON DUPLICATE KEY UPDATE in MySQL, MERGE in Oracle/SQLServer.
     */
    String buildUpsertSql(String tableName, List<String> columns, String pkColumn);

    /**
     * Builds the CREATE TABLE SQL using source metadata.
     */
    String buildCreateTableSql(String tableName, java.sql.ResultSetMetaData metaData, String pkColumn) throws SQLException;
}

package com.data.bridge.dialect;

public class DialectFactory {
    
    public static DbDialect getDialect(String dbType) {
        if ("MySQL".equalsIgnoreCase(dbType)) {
            return new MySqlDialect();
        } else if ("Oracle".equalsIgnoreCase(dbType)) {
            return new OracleDialect();
        }
        throw new UnsupportedOperationException("Dialect not supported yet: " + dbType);
    }
}

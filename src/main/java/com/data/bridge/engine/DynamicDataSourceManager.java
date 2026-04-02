package com.data.bridge.engine;

import com.data.bridge.entity.DataSource;
import com.data.bridge.mapper.DataSourceMapper;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class DynamicDataSourceManager {

    private final DataSourceMapper dataSourceMapper;
    
    // Simple concurrent map cache for connections, Caffeine could be used for eviction if lots of connections are created
    private final Map<Integer, HikariDataSource> dataSources = new ConcurrentHashMap<>();

    public DynamicDataSourceManager(DataSourceMapper dataSourceMapper) {
        this.dataSourceMapper = dataSourceMapper;
    }

    /**
     * Gets or creates a Hikari connection pool for the given data source ID.
     */
    public HikariDataSource getDataSource(Integer dsId) {
        return dataSources.computeIfAbsent(dsId, this::createDataSource);
    }

    private HikariDataSource createDataSource(Integer dsId) {
        DataSource dsConfig = dataSourceMapper.findAll().stream()
                .filter(ds -> ds.getId().equals(dsId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("DataSource not found: " + dsId));

        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(dsConfig.getJdbcUrl());
        config.setUsername(dsConfig.getUsername());
        config.setPassword(dsConfig.getPassword());
        
        // Optimize for ETL pipeline batching
        config.setMaximumPoolSize(2); // Local desktop sync doesn't need huge pools per task
        config.setMinimumIdle(1);
        config.setConnectionTimeout(10000);
        
        if ("MySQL".equalsIgnoreCase(dsConfig.getDbType())) {
            config.setDriverClassName("com.mysql.cj.jdbc.Driver");
            config.addDataSourceProperty("cachePrepStmts", "true");
            config.addDataSourceProperty("prepStmtCacheSize", "250");
            config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
            config.addDataSourceProperty("useServerPrepStmts", "true");
        } else if ("PostgreSQL".equalsIgnoreCase(dsConfig.getDbType())) {
            config.setDriverClassName("org.postgresql.Driver");
        } else if ("Oracle".equalsIgnoreCase(dsConfig.getDbType())) {
            config.setDriverClassName("oracle.jdbc.OracleDriver");
        }

        return new HikariDataSource(config);
    }

    public void evict(Integer dsId) {
        HikariDataSource ds = dataSources.remove(dsId);
        if (ds != null && !ds.isClosed()) {
            ds.close();
        }
    }
}

package com.data.bridge.controller;

import com.data.bridge.engine.DynamicDataSourceManager;
import com.data.bridge.entity.DataSource;
import com.data.bridge.mapper.DataSourceMapper;
import com.data.bridge.mapper.SyncTaskMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/datasource")
@CrossOrigin(origins = "*") // Allow Electron frontend to access
public class DataSourceController {

    private final DataSourceMapper dataSourceMapper;
    private final SyncTaskMapper syncTaskMapper;
    private final DynamicDataSourceManager dsManager;

    public DataSourceController(DataSourceMapper dataSourceMapper, SyncTaskMapper syncTaskMapper, DynamicDataSourceManager dsManager) {
        this.dataSourceMapper = dataSourceMapper;
        this.syncTaskMapper = syncTaskMapper;
        this.dsManager = dsManager;
    }

    @GetMapping
    public List<DataSource> getAllDataSources() {
        return dataSourceMapper.findAll();
    }

    @PostMapping
    public DataSource createDataSource(@RequestBody DataSource dataSource) {
        dataSourceMapper.insert(dataSource);
        return dataSource;
    }

    @PutMapping("/{id}")
    public DataSource updateDataSource(@PathVariable Integer id, @RequestBody DataSource dataSource) {
        dataSource.setId(id);
        dataSourceMapper.update(dataSource);
        // Evict any old connection pool since the details might have changed
        dsManager.evict(id);
        return dataSource;
    }

    @PostMapping("/test")
    public ResponseEntity<String> testConnection(@RequestBody DataSource ds) {
        try {
            // Configure strict timeout of 3 seconds so UI doesn't freeze
            java.sql.DriverManager.setLoginTimeout(3); 
            
            // Explicitly load drivers
            if ("MySQL".equalsIgnoreCase(ds.getDbType())) {
                Class.forName("com.mysql.cj.jdbc.Driver");
            } else if ("PostgreSQL".equalsIgnoreCase(ds.getDbType())) {
                Class.forName("org.postgresql.Driver");
            } else if ("Oracle".equalsIgnoreCase(ds.getDbType())) {
                Class.forName("oracle.jdbc.OracleDriver");
            }
            
            // Try connecting directly
            try (java.sql.Connection conn = java.sql.DriverManager.getConnection(ds.getJdbcUrl(), ds.getUsername(), ds.getPassword())) {
                boolean valid = conn.isValid(3);
                if (valid) return ResponseEntity.ok("Connection testing completed successfully.");
                else return ResponseEntity.badRequest().body("Connection testing completed, but validity check failed.");
            }
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<String> deleteDataSource(@PathVariable Integer id) {
        dsManager.evict(id);
        // Cascade delete tasks relying on this data source
        syncTaskMapper.deleteByDataSourceId(id);
        dataSourceMapper.delete(id);
        return ResponseEntity.ok("Deleted");
    }
}

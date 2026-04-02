package com.data.bridge.engine;

import com.data.bridge.dialect.DbDialect;
import com.data.bridge.dialect.DialectFactory;
import com.data.bridge.entity.DataSource;
import com.data.bridge.entity.SyncTask;
import com.data.bridge.mapper.DataSourceMapper;
import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

@Slf4j
@Service
public class SyncTaskExecutor {

    private final DynamicDataSourceManager dsManager;
    private final DataSourceMapper dsMapper;
    private final SyncProgressCache progressCache;

    private final Map<Integer, AtomicBoolean> activeTasks = new ConcurrentHashMap<>();
    private final Map<Integer, Object> taskLocks = new ConcurrentHashMap<>();
    
    // Global pool for table-level parallelism. Use 5 so we don't exhaust the 10-connection default Hikari pools.
    private final ExecutorService tableWorkerPool = Executors.newFixedThreadPool(5);

    public SyncTaskExecutor(DynamicDataSourceManager dsManager, DataSourceMapper dsMapper, SyncProgressCache progressCache) {
        this.dsManager = dsManager;
        this.dsMapper = dsMapper;
        this.progressCache = progressCache;
    }

    @Async
    public void execute(SyncTask task) {
        AtomicBoolean isRunning = new AtomicBoolean(true);
        activeTasks.put(task.getId(), isRunning);
        Object lock = new Object();
        taskLocks.put(task.getId(), lock);
        progressCache.clearLogs(task.getId());
        progressCache.updateProgress(task.getId(), 0L, "STARTING_CRAWL");
        progressCache.addLog(task.getId(), "--- New Sync Execution Started ---");
        progressCache.addLog(task.getId(), "Spawning background execution crawler...");

        AtomicLong totalRows = new AtomicLong(0);
        try {
            DataSource sourceDs = dsMapper.findAll().stream().filter(d -> d.getId().equals(task.getSourceDsId())).findFirst().orElseThrow(() -> new RuntimeException("Source config missing"));
            DataSource targetDs = dsMapper.findAll().stream().filter(d -> d.getId().equals(task.getTargetDsId())).findFirst().orElseThrow(() -> new RuntimeException("Target config missing"));

            DbDialect sourceDialect = DialectFactory.getDialect(sourceDs.getDbType());
            DbDialect targetDialect = DialectFactory.getDialect(targetDs.getDbType());

            HikariDataSource sourcePool = dsManager.getDataSource(sourceDs.getId());
            HikariDataSource targetPool = dsManager.getDataSource(targetDs.getId());

            List<String> tables = new ArrayList<>();
            // Retrieve all tables in the source database via a dedicated connection
            try (Connection sConn = sourcePool.getConnection()) {
                DatabaseMetaData meta = sConn.getMetaData();
                String catalog = sConn.getCatalog();
                String schema = sConn.getSchema();
                if (sourceDs.getDbType().equalsIgnoreCase("Oracle")) {
                    catalog = null;
                    schema = meta.getUserName();
                } else if (sourceDs.getDbType().equalsIgnoreCase("MySQL")) {
                    schema = null;
                }
                
                try (ResultSet tablesRs = meta.getTables(catalog, schema, "%", new String[]{"TABLE"})) {
                    while (tablesRs.next()) {
                        tables.add(tablesRs.getString("TABLE_NAME"));
                    }
                }
            }

            log.info("Task {}: Discovered {} tables", task.getTaskName(), tables.size());
            progressCache.updateProgress(task.getId(), 0L, "MIGRATING (" + tables.size() + " tables)");
            progressCache.addLog(task.getId(), "JDBC Spider discovered " + tables.size() + " tables. Queueing threads.");

            List<CompletableFuture<Void>> futures = new ArrayList<>();

            for (String tableName : tables) {
                if (!isRunning.get()) break;

                // Submit to parallel pool
                CompletableFuture<Void> future = CompletableFuture.runAsync(() -> {
                    if (!isRunning.get()) return;

                    try (Connection subS = sourcePool.getConnection();
                         Connection subT = targetPool.getConnection()) {
                        
                        // Disable auto commit for batch upserts
                        subT.setAutoCommit(false);

                        // 1. Discover Primary Key
                        String pk = null;
                        DatabaseMetaData sm = subS.getMetaData();
                        try (ResultSet pkRs = sm.getPrimaryKeys(subS.getCatalog(), subS.getSchema(), tableName)) {
                            if (pkRs.next()) {
                                pk = pkRs.getString("COLUMN_NAME");
                            }
                        }

                        // 2. Extract Data & Generate Table
                        String extractSql = sourceDialect.buildExtractSql(tableName, pk);
                        progressCache.addLog(task.getId(), "Thread " + Thread.currentThread().getId() + " assigned table `" + tableName + "` (PK: " + pk + ")");
                        
                        try (PreparedStatement sStmt = sourceDialect.prepareStreamStatement(subS, extractSql);
                             ResultSet rs = sStmt.executeQuery()) {

                            ResultSetMetaData rsm = rs.getMetaData();
                            int colCount = rsm.getColumnCount();
                            List<String> headers = new ArrayList<>();
                            for (int i = 1; i <= colCount; i++) headers.add(rsm.getColumnName(i));

                            // Auto-create target table (ignores if exists usually)
                            String ddl = targetDialect.buildCreateTableSql(tableName, rsm, pk);
                            try (Statement stmt = subT.createStatement()) {
                                stmt.execute(ddl);
                                subT.commit(); // commit DDL
                                progressCache.addLog(task.getId(), "Generated DDL and created `" + tableName + "` natively.");
                            } catch (Exception e) {
                                log.debug("Table creation warning for {}: {}", tableName, e.getMessage());
                                progressCache.addLog(task.getId(), "DDL Warning `" + tableName + "` (It might not exist!): " + e.getMessage());
                            }

                            // Prevent extracting 1M rows if the target table doesn't even exist!
                            boolean tableExists = false;
                            try (ResultSet checkRs = subT.getMetaData().getTables(subT.getCatalog(), subT.getSchema(), tableName, new String[]{"TABLE", "VIEW"})) {
                                if (checkRs.next()) tableExists = true;
                            }
                            if (!tableExists) {
                                try (ResultSet checkRs = subT.getMetaData().getTables(subT.getCatalog(), subT.getSchema(), tableName.toLowerCase(), new String[]{"TABLE", "VIEW"})) {
                                    if (checkRs.next()) tableExists = true;
                                }
                            }
                            if (!tableExists) {
                                try (ResultSet checkRs = subT.getMetaData().getTables(subT.getCatalog(), subT.getSchema(), tableName.toUpperCase(), new String[]{"TABLE", "VIEW"})) {
                                    if (checkRs.next()) tableExists = true;
                                }
                            }

                            if (!tableExists) {
                                progressCache.addLog(task.getId(), "ERROR: Target table `" + tableName + "` could not be validated. Skipping data transfer.");
                                return;
                            }

                            // 3. Upsert execution
                            String upsertSql = targetDialect.buildUpsertSql(tableName, headers, pk);
                            try (PreparedStatement tStmt = subT.prepareStatement(upsertSql)) {

                                int batchCount = 0;
                                int fetchSize = task.getFetchSize() != null ? task.getFetchSize() : 1000;

                                while (rs.next() && isRunning.get()) {
                                    for (int i = 1; i <= colCount; i++) {
                                        int sqlTypeCode = rsm.getColumnType(i);
                                        if (sqlTypeCode == java.sql.Types.TIMESTAMP || sqlTypeCode == java.sql.Types.TIMESTAMP_WITH_TIMEZONE || sqlTypeCode == java.sql.Types.DATE) {
                                            java.sql.Timestamp ts = rs.getTimestamp(i);
                                            tStmt.setTimestamp(i, ts);
                                        } else if (sqlTypeCode == java.sql.Types.CLOB || sqlTypeCode == java.sql.Types.LONGVARCHAR) {
                                            String str = rs.getString(i);
                                            tStmt.setString(i, str);
                                        } else if (sqlTypeCode == java.sql.Types.BLOB || sqlTypeCode == java.sql.Types.LONGVARBINARY) {
                                            byte[] bytes = rs.getBytes(i);
                                            tStmt.setBytes(i, bytes);
                                        } else {
                                            tStmt.setObject(i, rs.getObject(i));
                                        }
                                    }
                                    tStmt.addBatch();
                                    batchCount++;

                                    if (batchCount % fetchSize == 0) {
                                        try {
                                            tStmt.executeBatch();
                                            subT.commit();
                                            tStmt.clearBatch();
                                            totalRows.addAndGet(fetchSize);
                                            progressCache.updateProgress(task.getId(), totalRows.get(), "RUNNING (" + tableName + ")");
                                        } catch (SQLException e) {
                                            if (e.getMessage() != null && e.getMessage().toLowerCase().contains("doesn't exist")) {
                                                progressCache.addLog(task.getId(), "CRITICAL: Table `" + tableName + "` explicitly does not exist. Aborting to prevent infinite loops.");
                                                break;
                                            }
                                            handleConflict(task.getId(), tableName, e, lock, isRunning);
                                            tStmt.clearBatch(); // Skip on resume
                                        }
                                    }
                                }

                                if (batchCount % fetchSize != 0 && isRunning.get()) {
                                    try {
                                        tStmt.executeBatch();
                                        subT.commit();
                                        totalRows.addAndGet(batchCount % fetchSize);
                                    } catch (SQLException e) {
                                        if (e.getMessage() != null && e.getMessage().toLowerCase().contains("doesn't exist")) {
                                            progressCache.addLog(task.getId(), "CRITICAL: Table `" + tableName + "` explicitly does not exist. Aborting.");
                                            return;
                                        }
                                        handleConflict(task.getId(), tableName, e, lock, isRunning);
                                    }
                                }
                                progressCache.addLog(task.getId(), "SUCCESS: Transported `" + tableName + "` (" + batchCount + " rows)");
                            }
                        }
                    } catch (Exception e) {
                        log.error("Fatal error processing table {}", tableName, e);
                        progressCache.addLog(task.getId(), "ERROR: Table `" + tableName + "` failed mapping: " + e.getMessage());
                    }
                }, tableWorkerPool);
                
                futures.add(future);
            }

            // Wait for all tables to finish
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

            if (isRunning.get()) {
                progressCache.updateProgress(task.getId(), totalRows.get(), "COMPLETED");
                progressCache.addLog(task.getId(), "Migration Engine completed successfully.");
                log.info("Task {} finished entirely with {} rows", task.getTaskName(), totalRows.get());
            } else {
                progressCache.updateProgress(task.getId(), totalRows.get(), "STOPPED");
                progressCache.addLog(task.getId(), "Migration Engine was ABORTED by user.");
                log.info("Task {} was aborted by user. Rows: {}", task.getTaskName(), totalRows.get());
            }

        } catch (Exception e) {
            log.error("Task execution failed completely: {}", task.getTaskName(), e);
            progressCache.updateProgress(task.getId(), totalRows.get(), "FAILED");
            progressCache.addLog(task.getId(), "CRITICAL FAULT: " + e.getMessage());
        } finally {
            activeTasks.remove(task.getId());
            taskLocks.remove(task.getId());
        }
    }

    private void handleConflict(Integer taskId, String tableName, Exception e, Object lock, AtomicBoolean isRunning) {
        log.warn("Conflict detected for {}. Pausing thread waiting for user.", tableName);
        progressCache.updateProgress(taskId, progressCache.getProgress(taskId), "PAUSED_CONFLICT|[" + tableName + "] " + e.getMessage());
        
        synchronized (lock) {
            try {
                lock.wait(); // Blocks until UI triggers /resume or /stop
                if (!isRunning.get()) {
                    throw new RuntimeException("Task aborted by user during conflict resolution.");
                }
                progressCache.updateProgress(taskId, progressCache.getProgress(taskId), "RESUMING (" + tableName + ")");
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public void resumeTask(Integer taskId) {
        Object lock = taskLocks.get(taskId);
        if (lock != null) {
            synchronized (lock) {
                lock.notifyAll(); // Wakes up all threads waiting on this task's lock
            }
        }
    }

    public void stopTask(Integer taskId) {
        AtomicBoolean flag = activeTasks.get(taskId);
        if (flag != null) {
            flag.set(false);
            progressCache.updateProgress(taskId, progressCache.getProgress(taskId), "STOPPING");
        }
        
        // Unblock any paused threads so they can die
        Object lock = taskLocks.get(taskId);
        if (lock != null) {
            synchronized (lock) {
                lock.notifyAll();
            }
        }
    }
}

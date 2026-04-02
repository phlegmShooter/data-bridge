-- 1. Create Data Source Table
CREATE TABLE IF NOT EXISTS t_datasource (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name VARCHAR(50) NOT NULL,
    db_type VARCHAR(20) NOT NULL,
    jdbc_url VARCHAR(500) NOT NULL,
    username VARCHAR(100) NOT NULL,
    password VARCHAR(255) NOT NULL
);

-- 2. Create Sync Task Table
CREATE TABLE IF NOT EXISTS t_sync_task (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    task_name VARCHAR(100) NOT NULL UNIQUE,
    source_ds_id INTEGER NOT NULL,
    source_table VARCHAR(200) NOT NULL,
    target_ds_id INTEGER NOT NULL,
    target_table VARCHAR(200) NOT NULL,
    sync_mode VARCHAR(20) DEFAULT 'FULL',
    pk_column VARCHAR(100) NOT NULL,
    fetch_size INTEGER DEFAULT 1000,
    status VARCHAR(20) DEFAULT 'ENABLED'
);

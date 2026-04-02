package com.data.bridge.entity;

import lombok.Data;

@Data
public class SyncTask {
    private Integer id;
    private String taskName;
    private Integer sourceDsId;
    private String sourceTable;
    private Integer targetDsId;
    private String targetTable;
    private String syncMode;
    private String pkColumn;
    private Integer fetchSize;
    private String status;
}

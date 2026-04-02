package com.data.bridge.entity;

import lombok.Data;

@Data
public class DataSource {
    private Integer id;
    private String name;
    private String dbType;
    private String jdbcUrl;
    private String username;
    private String password;
}

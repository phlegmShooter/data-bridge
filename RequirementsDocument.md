# 多数据源跨平台桌面端数据同步工具需求文档

**项目名称**：DataBridge - 跨平台多数据源同步客户端  
**版本**：v3.0（重构为 C/S 跨平台桌面客户端架构）  
**技术定位**：Electron/Tauri (前端 UI) + Spring Boot (本地核心引擎) + SQLite (内嵌配置) + DbDialect (策略模式方言)  

---

## 一、项目背景与目标

### 1.1 项目背景

DataBridge 是一款轻量级、企业级的**多数据源跨平台桌面客户端**工具。与传统的 Web B/S 架构平台不同，DataBridge 专为 DBA、数据工程师和实施人员在**本地工作站**上设计，能够无缝桥接并支持**任意主流关系型数据库（MySQL, Oracle, PostgreSQL, SQL Server 等）之间的两两互传**。

它提供了一键运行的桌面应用体验（完美支持 Windows, macOS, Linux），无需额外部署复杂的服务器环境，保障了企业内网数据的绝对安全与隐私。

### 1.2 核心价值

| 痛点 | DataBridge 桌面端解决方案 |
|------|---------------------------|
| 数据安全&连通性 | 纯本地客户端运行，数据不上传云端，完美天然穿透企业内网与 VPN |
| 使用门槛高 | 告别繁琐的 Docker/脚本部署，提供 `.exe` / `.dmg` / `.AppImage` 开箱即用 |
| 内部管理依赖重 | 摒弃笨重的 MySQL + Redis，内置 **SQLite** 存储配置，实现**零外部依赖** |
| 深翻页 OOM/变慢 | 引擎层采用 JDBC 游标流式读取 (Cursor/FetchSize)，丝滑处理亿级大表 |
| 字段与类型不兼容 | 标准化中间形态类型转换网络，轻松跨越各类异构数据库 |

---

## 二、系统架构

采用前后端分离的**本地跨平台桌面架构**：前端负责高颜值与交互，嵌入式后端负责硬核的数据抽取加载运算。

### 2.1 技术栈

| 模块 | 技术选型 | 功能说明 |
|------|----------|----------|
| 客户端外壳 | Electron / Tauri | 跨平台桌面应用外壳与打包 |
| 前端 UI | Vue 3 + TypeScript / React | 提供现代化的视图与交互仪表盘 |
| 本地同步引擎 | Spring Boot 3.x + MyBatis | 独立运行在本地的 Background Service |
| 内部元数据库 | **SQLite 3 (本地单文件)** | 替代原有的 MySQL 配置库，静默存储任务状态和账密 |
| 进度与缓存 | **Caffeine / 内存 MapDB** | 替代原有的 Redis，轻量级管理本地进度与断点缓存 |
| 数据库方言层 | 自研 `DbDialect` SPI | 动态兼容任意异构数据库语法 |

### 2.2 桌面端运行架构图

```text
[ DataBridge Desktop Client (Windows/macOS/Linux) ]
    │
    ├── 前端UI层 (Electron/Tauri Renderer)
    │     ├── 任务管理台 (Task Manager)
    │     └── 实时大屏 (Sync Dashboard)
    │           ↓ (Local HTTP / IPC)
    └── 嵌入式后端引擎 (Spring Boot)
          ├── DynamicDataSourceManager (动态连接池)
          ├── 内部 SQLite (读取/写入配置)
          ├── Caffeine Cache (保存实时进度)
          └── 流式处理管道 (Source -> Cursor -> Target)
```

---

## 三、内部管控数据库设计 (SQLite)

由于工具是单机客户端，**禁止强迫用户安装数据库来启动工具**。所有任务配置和状态保存在本地的文件数据库 `databridge.db`（SQLite格式）中。

```sql
-- 1. 数据源连接表
CREATE TABLE t_datasource (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  name VARCHAR(50) NOT NULL,
  db_type VARCHAR(20) NOT NULL,
  jdbc_url VARCHAR(500) NOT NULL,
  username VARCHAR(100) NOT NULL,
  password VARCHAR(255) NOT NULL
);

-- 2. 同步任务表
CREATE TABLE t_sync_task (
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
```

*(错误日志与执行历史同理，保存在 SQLite 或本地 `.log` 文件中)*

---

## 四、核心功能与引擎设计

### 4.1 动态连接与方言自适应 (DbDialect SPI)

不管用户在客户端上配置了连接哪个厂家的数据库，底层不写死任何特定 SQL：

```java
public interface DbDialect {
    // 流式游标准备 (如 MySQL 的 MIN_VALUE)
    PreparedStatement prepareStreamStatement(Connection conn, String sql);
    // 生成提取与续传 SQL
    String buildExtractSql(String tableName, String pkColumn);
    // 方言级别的 Upsert (如 Oracle的MERGE, MySQL的ON DUPLICATE)
    String buildUpsertSql(String tableName, List<String> columns, String pkColumn);
}
```

### 4.2 SQLite 替代 Redis 解决断点续传

- 原有架构依赖 Redis 存储 `checkpoint`。
- 新架构中，全量同步期间实时产生的主键最大值（`max_pk`），利用 **内存缓存 + 定时刷写到 SQLite** 的方式保存。
- 即使客户端进程意外被主管杀掉或电脑断电，下次启动客户端依然可以通过读取本地 SQLite 得到断点，继续跑同步。

### 4.3 OOM 防御与流式管道

作为跑在用户桌面的软件，绝对不能吃光电脑内存。DataBridge 引擎强制：
1. `statement.setFetchSize()` 流式提取，不在内存中堆积 ResultSet。
2. 满批次（如 1000 条）即触发 `loadService` 异步批量持久化，处理完立刻可被 GC。
3. 承诺单任务堆内存占用始终不超过绝对安全线（如 200MB），不影响个人电脑上其他应用的运行。

---

## 五、打包与分发部署 (Distribution)

- **Windows**: 提供 `.exe` 安装包（NSIS / MSI）。
- **macOS**: 提供 `.dmg` 安装包，无缝适配 Apple Silicon (M 系列芯片)。
- **Linux**: 提供 `.AppImage` 或 `.deb`，开箱即用。

运行启动流：双击应用图标 ➡️ 外壳进程运行 ➡️ 静默拉起内置引擎进程 (Spring Boot 或转 Go) ➡️ 打开精美 UI。

---
*文档版本：v3.0 | 更新日期：2024 (重构为免安装本地客户端架构)*

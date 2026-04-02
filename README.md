# 🌉 DataBridge

![Version](https://img.shields.io/badge/version-1.0.0-blue.svg)
![License](https://img.shields.io/badge/license-MIT-green.svg)
![Platform](https://img.shields.io/badge/platform-Windows-lightgrey.svg)

[English](#english) | [中文](#中文)

---

<a id="english"></a>
## English

**DataBridge** is a high-performance, purely standalone Desktop GUI application engineered specifically for seamless, high-speed data migration and synchronization between **MySQL** and **Oracle** databases. 

Under the hood, it pairs a lightning-fast **Spring Boot / Java 17** migration engine with a beautifully crafted, highly responsive **Vue 3 + Electron** graphical user interface.

### ✨ Features
- **Zero-Dependency Architecture**: Distributed as a single unified `.exe` installer. It silently bundles its own Eclipse Temurin JRE 17, meaning it requires zero external environment setup on the host Windows machine.
- **Dedicated Dual-Database Support**: Expertly fine-tuned exclusively for **MySQL** and **Oracle** dialects, ensuring data type integrity and massive throughput.
- **Glassmorphism Interface**: A modern, sleek, and highly reactive UI.
- **Robust Error Handling**: Real-time log streaming and a built-in conflict resolution overlay. Guarantees zero silent data corruption.
- **Background Daemon Management**: The Electron wrapper intelligently manages the lifecycle of the Spring Boot backend, spawning it upon boot and surgically terminating the JVM gracefully upon closure.

### 🚀 Quick Start (For Users)
1. Open the [Releases](../../releases) tab on GitHub.
2. Download the latest `DataBridge Setup 1.0.0.exe`.
3. Double click the installer to run the setup wizard.
4. Open **DataBridge** from your desktop and configure your Data Sources directly.

### 🛠️ Build from Source (For Developers)
The project leverages a decoupled dual-stack architecture.
#### Step 1: Build the Backend Engine
```bash
# Clean and package the Spring Boot JAR
mvn clean package -DskipTests
```
#### Step 2: Build the UI and Electron Wrapper
```bash
cd ui
npm install
npm run electron:build
```
*The standalone executable will be exported to `ui/dist-electron-release/`.*

---

<a id="中文"></a>
## 中文

**DataBridge** 是一款高性能、绿色的单机版桌面客户端程序，专为解决 **MySQL** 与 **Oracle** 数据库平台之间的无缝、超高速数据同步与物理迁移而生。

在底层架构上，它巧妙地结合了速度极快的 **Spring Boot / Java 17** 数据泵引擎引擎，以及现代化的 **Vue 3 + Electron** 高颜值图形客户端。

### ✨ 核心特性
- **零环境依赖打包**：这是一款真正的独立桌面软件！它会在打包时自动内嵌微型版 Java 17 (JRE) 环境。目标服务器/工作电脑上不需要独立安装任何 Java 环境即可直接双击运行。
- **纯血统双库互换**：砍掉一切冗余，极致专精于对 **MySQL** 和 **Oracle** 底层数据结构的双向解析映射与并发提速。
- **全局沉浸反馈设计**：极致的毛玻璃渲染UI，带来现代商业化软件的操作体验。
- **高级防灾减灾机制**：不仅可以提供详尽的实时运行日志抓取，还在引擎层介入了极度健壮的报错管理悬浮窗。如果是数据类型或超限引发的数据插值报错，绝不静默吞掉，而是强制让您选择跳过还是终止，保障数据绝对零腐烂。
- **隐藏式系统守护**：Electron 主程序化身守护进程。从您双击打开图标那一秒起为您唤醒底层 Spring Boot 引擎，在您按下关闭软件大红叉的最后一秒，强制终结发往 Java 的所有系统内存占用。

### 🚀 极速上手 (纯小白用户)
1. 进入本项目的 [Releases](../../releases) 页面。
2. 下载目前最新版的安装包：`DataBridge Setup 1.0.0.exe`。
3. 双击跟随“下一步”向导完成安装。
4. 在桌面找到 **DataBridge** 快捷方式并打开，添加您的数据库即可立刻开跑。

### 🛠️ 二次编译与发版 (开发人员)
#### 步骤 1: 提炼后端内核
回到根目录：
```bash
# 构建核心的 Spring Boot JAR 包
mvn clean package -DskipTests
```
#### 步骤 2: 套壳注模并压包
```bash
cd ui
npm install
# 此步将自动拉取 JRE 系统，封装并压制成 Windows Native 安装包
npm run electron:build
```
*最终压出的 `.exe` 程序位于 `ui/dist-electron-release/` 目录中。*

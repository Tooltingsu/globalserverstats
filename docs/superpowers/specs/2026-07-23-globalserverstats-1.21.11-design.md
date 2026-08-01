# GlobalServerStats 1.21.11 多版本设计

**日期：** 2026-07-23  
**目标：** 在不破坏现有 1.21.8 构建的前提下，为 Fabric、Paper、Velocity 三个端增加可独立部署的 1.21.11 构建。

## 当前状态

- 根工程已有 `common`、`fabric`、`paper`、`velocity` 四个模块。
- 当前 Fabric 和 Paper 以 Minecraft/Paper 1.21.8 为目标；Velocity API 与 Minecraft 版本无直接绑定。
- `common` 中的统计协议、HTTP 客户端、批量上报和导入逻辑不依赖具体服务器 API，应继续共享。
- HAW 使用按 Minecraft 版本拆分模块的方式；本次采用同样的“版本目录 + 平台模块”方向，但不移动现有模块，降低回归风险。

## 方案

保留现有模块作为 1.21.8 基线，新增以下三个模块：

```text
global-server-stats/
├─ common/
├─ fabric/                 # 现有 1.21.8
├─ paper/                  # 现有 1.21.8
├─ velocity/               # 现有构建
└─ 1.21.11/
   ├─ fabric/
   ├─ paper/
   └─ velocity/
```

根 `settings.gradle.kts` 注册 `fabric12111`、`paper12111`、`velocity12111` 三个 Gradle 子项目。三个新模块分别复用根 `common`，但拥有自己的平台依赖、资源描述文件和输出名称。现有模块不改路径、不改输出名称。

## 平台实现

### Fabric

- Minecraft：`1.21.11`
- Yarn：`1.21.11+build.6`
- Fabric Loader：`0.19.3`
- Fabric API：`0.141.4+1.21.11`
- Java：`21`
- 以现有 Fabric 实现为基线；仅在 1.21.11 子模块中修正编译或 Mixin 签名差异。
- `fabric.mod.json` 的 Minecraft 依赖固定为 `1.21.11`。

### Paper

- 编译 API 使用 Paper `1.21.11-R0.1-SNAPSHOT`，优先使用父目录 `libs` 中的本地 API 包，找不到时回退到 Maven。
- 保留现有插件入口、配置格式、全息墙和统计上报行为。
- `plugin.yml` 的 `api-version` 更新为 `1.21.11`（若 Paper API 要求使用兼容主版本，则以构建输出为准）。

### Velocity

- 继续使用 Velocity API `3.4.0`。
- 复制现有 Velocity 入口、HTTP 服务、命令和持久化实现到 1.21.11 模块。
- 输出单独带有 `1.21.11` 标识，避免和旧包混淆；运行时行为不因 Minecraft 版本改变。

## 构建产物

新增构建产物使用明确的版本名：

- `GlobalServerStats-Fabric-1.21.11-1.0.0.jar`
- `GlobalServerStats-Paper-1.21.11-1.0.0.jar`
- `GlobalServerStats-Velocity-1.21.11-1.0.0.jar`

三个包都嵌入同一份 `common` 类，避免部署时额外放置公共 JAR。现有 1.21.8 包继续按原名称生成。

## 数据流与兼容性

1. Fabric/Paper 子服继续收集挖掘、放置、死亡、在线时间和移动距离。
2. 子服通过现有 HTTP 协议向 Velocity 上报批次数据。
3. Velocity 继续聚合、持久化并通过命令/全息墙展示数据。
4. 配置键、Token、服务器 ID 和历史统计导入格式保持兼容。
5. 1.21.11 构建失败时只调整对应平台模块；不把新 API 改动回写到 1.21.8 模块。

## 验证

- 分别运行 `:fabric12111:build`、`:paper12111:build`、`:velocity12111:build`。
- 检查三个 JAR 的入口描述、Minecraft/Paper 版本元数据和公共类是否存在。
- 运行根工程构建，确认现有 1.21.8 模块仍可编译。
- 对比新旧模块的命令、配置和 HTTP 字段，确保协议没有意外变化。

## 不在本次范围

- 不改变统计指标、HTTP 接口、数据库/TSV 格式或玩家可见功能。
- 不升级 Velocity API 或重构公共业务逻辑。
- 不删除或覆盖现有 1.21.8 构建。

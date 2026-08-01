# GlobalServerStats

## 支持版本

- Minecraft 1.21.8：继续使用现有 `fabric`、`paper`、`velocity` 模块。
- Minecraft 1.21.11：使用 `fabric12111`、`paper12111`、`velocity12111` 模块。

1.21.11 构建产物：

- `GlobalServerStats-Fabric-1.21.11-1.0.0.jar`
- `GlobalServerStats-Paper-1.21.11-1.0.0.jar`
- `GlobalServerStats-Velocity-1.21.11-1.0.0.jar`

使用 Gradle 9.5.0 构建：

```powershell
gradle :fabric12111:build :paper12111:build :velocity12111:build
```

Velocity + Paper + Fabric 1.21.8 全服统计组件。

## 放置位置

- `GlobalServerStats-Velocity-1.0.0.jar` 放进 Velocity 的 `plugins/`
- `GlobalServerStats-Paper-1.0.0.jar` 放进 Paper 子服的 `plugins/`
- `GlobalServerStats-Fabric-1.0.0.jar` 放进 Fabric 子服的 `mods/`

## 工作方式

Velocity 插件开启一个带 token 的 HTTP 接口，所有子服按批次上报增量。Velocity 聚合并持久化玩家挖掘次数、放置次数、移动距离；Paper 大厅子服会定时拉取快照并在全息文字墙中轮播：

1. 挖掘次数：左侧全服总数，右侧前十名玩家列表
2. 放置次数：左侧全服总数，右侧前十名玩家列表
3. 移动距离：左侧全服总数，右侧前十名玩家列表

玩家在任意子服聊天栏输入 `/gstats`、`/globalstats` 或 `/serverstats`，由 Velocity 直接响应。

历史原版统计会导入所有 `world/stats/*.json`。Velocity 会维护 `plugins/globalserverstats/real_players.tsv`，只用于把榜单中的真实玩家标成蓝色；假人保留白色并照常进榜。

## 配置

首次启动后会生成配置：

- Velocity: `plugins/globalserverstats/config.properties`
- Paper: `plugins/GlobalServerStats/config.yml`
- Fabric: `config/global-server-stats.properties`

把三端的 `token` 改成同一个随机值。若子服不在 Velocity 同一台机器，把 Paper/Fabric 的 `proxy-url` 改成 Velocity 机器的内网地址，例如 `http://10.0.0.5:25765`。

Paper 全息墙位置在 `hologram` 配置里改：

```yaml
hologram:
  enabled: true
  world: "world"
  x: 0.5
  y: 80.0
  z: 0.5
  facing: "south"
```

`facing` 表示文字面向的方向，可填 `north`、`south`、`east`、`west`。

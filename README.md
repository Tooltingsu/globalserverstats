# GlobalServerStats

Minecraft 多平台全服统计插件，支持 Velocity、Paper 和 Fabric。子服务器上报玩家统计增量，由 Velocity 聚合并持久化，再向各子服务器提供全服数据。

## 功能

- 聚合挖掘次数、放置次数和移动距离等玩家统计。
- 支持历史 `world/stats/*.json` 数据导入。
- Velocity 提供带 token 的 HTTP 数据接口。
- Paper 可在全息文字中显示全服总量和排行榜。
- 玩家可使用 `/gstats`、`/globalstats` 或 `/serverstats` 查询统计。
- 支持 Minecraft 1.21.8 和 1.21.11 构建目标。

## 模块

| 平台 | 目录 | 安装位置 |
| --- | --- | --- |
| Velocity | `velocity/` 或 `1.21.11/velocity/` | `plugins/` |
| Paper | `paper/` 或 `1.21.11/paper/` | `plugins/` |
| Fabric | `fabric/` 或 `1.21.11/fabric/` | `mods/` |

## 构建

需要 Java 21。使用 Gradle Wrapper 构建默认版本：

```powershell
./gradlew build
```

构建 1.21.11 版本：

```powershell
./gradlew :fabric12111:build :paper12111:build :velocity12111:build
```

产物位于对应模块的 `build/libs/` 目录。

## 部署

1. 将 Velocity、Paper、Fabric 三端的 token 设置为同一个随机值。
2. 将 Paper/Fabric 的 `proxy-url` 指向 Velocity HTTP 服务地址。
3. 首次启动后编辑生成的配置文件：
   - Velocity：`plugins/globalserverstats/config.properties`
   - Paper：`plugins/GlobalServerStats/config.yml`
   - Fabric：`config/global-server-stats.properties`
4. 重启服务器并确认子服务器能够向 Velocity 上报数据。

Paper 全息文字示例：

```yaml
hologram:
  enabled: true
  world: "world"
  x: 0.5
  y: 80.0
  z: 0.5
  facing: "south"
```

## 目录结构

- `common/`：跨平台统计协议、数据模型和导入逻辑。
- `velocity/`：聚合、持久化和 HTTP 服务。
- `paper/`：Paper 展示与命令集成。
- `fabric/`：Fabric 统计采集与上报。
- `1.21.11/`：Minecraft 1.21.11 的平台模块。

## 注意事项

请确保所有平台使用兼容的版本和相同的 token。生产环境中不要将 token 提交到公开仓库或分享给无关人员。

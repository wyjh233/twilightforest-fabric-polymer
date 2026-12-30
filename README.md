# The Twilight Forest — Polymer Server-Side Edition

[![CI](https://github.com/wyjh233/twilightforest-fabric-polymer/actions/workflows/ci.yml/badge.svg?branch=polymer-26.3)](https://github.com/wyjh233/twilightforest-fabric-polymer/actions/workflows/ci.yml)

> **非官方服务端 Polymer 适配分叉** | **Unofficial Server-Side Polymer Fork**
>
> 基于 [TeamTwilight/twilightforest-fabric](https://github.com/TeamTwilight/twilightforest-fabric)（Minecraft `26.3`）与 [Polymer](https://github.com/Patbox/polymer)（`0.18.8+26.3`）构建。  
> **仅需安装在 Fabric 服务端，纯原版 Minecraft 26.3 客户端免装任何模组即可通过服务器资源包直接进入并完整体验暮色森林。**
>
> Built on [TeamTwilight/twilightforest-fabric](https://github.com/TeamTwilight/twilightforest-fabric) (Minecraft `26.3`) and [Polymer](https://github.com/Patbox/polymer) (`0.18.8+26.3`).  
> **Server-side only — pure vanilla Minecraft 26.3 clients can join and experience The Twilight Forest without installing any client-side mods.**

---

## 核心特性 / Highlights

- **纯原版客户端直连 / Vanilla Client Compatible**
  - 客户端无需安装任何 Mod，首次进服自动加载服务端生成的 Polymer 资源包。
  - 完整保留暮色森林维度、2×2 传送门仪式、进度锁区提示、魔法地图/迷宫地图（含已攻克红叉标记）、拆解台、矿石探测仪与唱片机音乐。
- **构建期模型自动转换管线 / Build-Time Model Conversion Pipeline** (`src/modelExport/`)
  - 构建阶段将原版 Java 实体/方块实体/盔甲/特殊物品模型批量无损导出为原版 26.3 JSON 几何与骨骼清单，并经原版 `CuboidModel` / `ItemModels.CODEC` 全量校验。
  - 覆盖 **19,425 个方块状态**（原版模型池 + 虚拟展示模型混合映射，含连体方块、巨型方块、栏杆、萤火虫罐子、城堡符文门、激活态恶魂陷阱自发光等）、**665 个物品模型**（支持动态 `custom_model_data`、药水瓶、旅行者装备修饰符与 3D 穿戴盔甲/双翼/腰带）以及 **96 种实体**。
- **全八大 Boss 原版深度适配 / Full Adaptation for All 8 Bosses**
  - 覆盖 **娜迦、巫妖、米诺菇、九头蛇、幻影骑士、暮色恶魂、雪怪首领、冰雪女王** 及其召唤物、部件与弹丸：
    - 精确四元数插值骨骼动画（杜绝静止震颤与武器反拿）、生物死亡倒下动画、服务端权威 Boss 血条。
    - 基于隐形静默蝙蝠的**无阻塞可缩放虚拟碰撞箱**（`TFHitboxElement`），瞄准 Boss/多部件/弹丸时可正常举盾、拉弓、吃药、使用权杖。
    - 服务端同步全部 Boss 战斗预警、投射物尾迹/区域与死亡宝箱汇聚粒子演出；支持九头蛇断头再生与扫尾破墙。
- **纯原版服务端菜单 / Vanilla-Compatible Creative Browser**
  - 内置自定义字体皮肤的 6 标签页暮色物品创造浏览器，纯原版界面即可分页检索与取用全部暮色物品。

---

## 环境要求 / Requirements

| 组件 / Component | 版本要求 / Requirement |
| --- | --- |
| Minecraft | `26.3`（服务端与纯原版客户端） |
| Java | `25` |
| Fabric Loader | `>= 0.20.1` |
| Fabric API | `>= 0.170.0+26.3` |
| Polymer / FCAP | 已内嵌打包进 `universal` JAR（无需单独安装） |

---

## 从源码构建 / Build From Source

```bash
./gradlew test shadowJar
```

构建产物位于：

```text
build/libs/twilightforest-fabric-26.3.0-4.11.0+polymer.1-universal.jar
```

---

## 开服配置 / Server Setup

1. 准备一台运行 **Minecraft 26.3 + Fabric Loader 0.20.1+** 的服务端（Java 25）。
2. 将 `fabric-api` 与构建好的 `twilightforest-fabric-*-universal.jar` 放入服务端 `mods/` 目录。
3. 启动一次服务端后，Polymer 会自动在 `polymer/resource_pack.zip` 生成客户端资源包。
4. 推荐开启 Polymer 内置资源包分发：编辑 `config/polymer/auto-host.json`，将 `"enabled"` 设为 `true`（或将 `polymer/resource_pack.zip` 托管至你的静态 HTTP 服务并在 `server.properties` 中配置 `resource-pack` 与 `resource-pack-sha1`）。
5. 使用**纯原版 Minecraft 26.3 客户端**连接服务器并接受服务器资源包即可游玩。

---

## 已知上游边界 / Known Upstream Notes

本分叉尽量保持对上游 `twilightforest-fabric` 主体逻辑最小侵入，所有 Polymer 转换器与适配代码均集中在 `src/main/java/twilightforest/compat/polymer/`、`src/modelExport/` 与 `Polymer*` Mixin 中。以下上游 `twilightforest-fabric` 自身残留问题暂保持与上游一致，建议向上游仓库反馈：

- `YetiRampageGoal`：雪怪首领暴走阶段抛出的 `IceBomb` 构造未设置出生位置与归属。
- `HydraPart.deactivate()`：服务端回调重置碰撞箱尺寸（纯原版客户端碰撞箱已由 `TFPartHolder` 实时移除）。
- `ThrownWep` / `PhantomThrowWeaponGoal`：投掷武器构造未设置 `owner`，`launchAxeAt` 的 `snapTo` 会覆盖 `shoot` 航向。
- `Naga.setSegmentsPerHealth()`：死亡瞬间 `newSegments == 0` 触发除零。

---

## 许可证与版权声明 / Licensing & Credits

> 请勿将本分叉的问题提交到官方 TeamTwilight 仓库；与 Polymer 服务端适配相关的 Bug 请在本仓库 [Issues](https://github.com/wyjh233/twilightforest-fabric-polymer/issues) 提交。  
> Please report Polymer server-side issues to [this fork's issue tracker](https://github.com/wyjh233/twilightforest-fabric-polymer/issues) rather than upstream TeamTwilight.

本仓库严格保留上游 [TeamTwilight/twilightforest-fabric](https://github.com/TeamTwilight/twilightforest-fabric) 的许可证与版权声明：

- **Everything not stated below is All Rights Reserved by default**（包括但不限于原版暮色森林贴图、音效、本地化与模型资源，版权归原作者 Benimatic / TeamTwilight 所有）。请勿在未经原作者许可的情况下，将包含上游 All Rights Reserved 资源文件的预编译整合包分发到第三方模组平台。
- 以下 Java 源码目录遵循 **GNU Lesser General Public License v2.1**（详见 [LICENSE](LICENSE)）：
  - [src/main/java](src/main/java)
  - [src/modelExport/java](src/modelExport/java)
  - [src/test/java](src/test/java)

### 致谢 / Credits
- **The Twilight Forest** by Benimatic & TeamTwilight ([twilightforest-fabric](https://github.com/TeamTwilight/twilightforest-fabric))
- **Polymer** by Patbox ([Patbox/polymer](https://github.com/Patbox/polymer))
- **Forge Config API Port** by Fuzs

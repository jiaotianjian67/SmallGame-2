# SmallGame

**Minecraft 26.1.2 · Fabric · Java 25 · 服务端 1.0.1 · 兼容增强端 1.0.0**

同一台服务器上运行 13 款小游戏。原版客户端可以直接参加，安装 1.0.0 客户端模组后可使用增强面板、主题和地图预览。进服输入 `/sg` 选择游戏和房间。

[玩家指令](指令树.md) · [更新记录](CHANGELOG.md) · [功能文档](docs/INDEX.md) · [开发入口](project/START_HERE.md) · [当前交接](HANDOFF.md)

## 游戏目录

点击游戏名称查看配置。人数为默认模式的房间范围，其他模式以各包配置为准。

| 玩法 | 人数 | 默认模式 |
| --- | ---: | --- |
| [方块躲猫猫](gamepacks/blockhide/src/) | 2–32 | 经典 |
| [天降方块](gamepacks/blockrain/src/) | 1–32 | 经典 |
| [建筑猜猜乐](gamepacks/buildguess/src/) | 3–32 | 经典 |
| [建筑大师](gamepacks/buildmaster/src/) | 4–32 | 单人匿名建筑赛 |
| [色盲派对](gamepacks/colorparty/src/) | 2–32 | 淘汰 |
| [疯狂抓捕](gamepacks/doghunt/src/) | 1–32 | 经典 |
| [极限跳水](gamepacks/dropzone/src/) | 1–32 | 经典 |
| [烫手山芋](gamepacks/hotpotato/src/) | 2–32 | 经典 |
| [幸运之柱](gamepacks/luckypillars/src/) | 2–32 | 经典 |
| [涂色大战](gamepacks/paintwar/src/) | 2–32 | 经典 |
| [密室杀手](gamepacks/shadowmanor/src/) | 4–32 | 经典 |
| [雪球大战](gamepacks/snowfight/src/) | 2–32 | 经典 |
| [TNT Run](gamepacks/tntrun/src/) | 2–32 | 生存 |

建筑猜猜乐仍使用测试标识，需与建筑大师一起安装。

## 构建与安装

使用 JDK 25。在 Windows 上运行 `gradlew.bat clean build paths`，其他系统使用 `./gradlew clean build paths`。

- `build/libs/` 生成服务端与增强客户端共用的 JAR。两端分别放入 mods，避免同时加载多个版本。
- `build/gamepacks/` 生成 13 个玩法 ZIP，放入服务端存档的 `smallgame/packs/`。旧的 `build/packs/` 仅供示例回归，勿混装。
- 私有地图、主城、预建区、建筑模板和音乐单独管理。源码构建无法还原这些资源。升级前停服并备份，保留存档、维度绑定和服内编辑。启动后用 `/sg status` 和 `/sg scene map list` 核对载入结果。

## 仓库导航

日常开发使用 [dev](https://github.com/jiaotianjian67/SmallGame-2/tree/dev)，[main](https://github.com/jiaotianjian67/SmallGame-2/tree/main) 保存通过检查的同步点。开发版与历史正式发布分开管理。

[分支约定](project/BRANCH_POLICY.md) · [玩法制作](project/GAMEPACK_GUIDE.md) · [接口清单](API_REGISTRY.md) · [验收矩阵](docs/testing/acceptance.md) · [贡献说明](CONTRIBUTING.md)

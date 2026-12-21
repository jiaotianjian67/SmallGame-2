# 雪球大战 1.4.0 候选 01

[游戏包](snowfight.zip) · [校验值](SHA256SUMS.txt) · [玩法和维护](../../../README.md) · [回退包](../../1.3.0/candidate-02/snowfight.zip)

SHA-256 `EA85547ECF6ABB271F33374AF1512799A685E5D2EB25DECD80A67EC57AD2D29A`。需要 0.2.0-rc.6 的三项能力 rules:finish_on_last_alive、arena:cover_terrain、items:field_pickups。首轮验证使用 b6b4b77728e5f187134105e01cb114773c3a4667 预览 JAR，SHA-256 为 3166F44D15563EA7286F533ECDCA21C53534FBB993509595D73B0A462CC98F38。

## 离线检查

使用 Java 25，编译 checks 下的 RevisionCheck、LargeSnowCheck、BatchCheck、ReliefCheck、LastAliveCheck、MountainCheck、PartyCheck，类路径为预览 JAR 和服务器依赖。工作目录为本游戏根目录，启用 -ea，类名前缀为 io.github.jiaotianjian67.smallgame。以下命令参数均通过。

- LastAliveCheck accept 对照旧包和仅改终局的临时包，覆盖单人不自动胜、双人先后出局或同刻全灭、退出、三人剩二继续、截止时仅剩一人和多人超时。旧包仍锁胜后续玩。
- PartyCheck accept releases/1.4.0/candidate-01/snowfight.zip 检查四文件与源码一致、冷热加载、两模式、开局工具和双人终局、旧房隔离及回退。2–16 人逐批检查容量、首刷与补刷、三种物品、同点唯一领取、满槽、挖空撤点和盾的 59/60 tick 边界。
- MountainCheck releases/1.4.0/candidate-01/snowfight.zip 覆盖 120 个种子共 630168 列，其中 79951 列抬高，1624 根冰锥。每个人数档的 8 局山体指纹各异，同种子复现。验证中心及出生环净空、冰锥站立 40 tick 触发、破冰不采雪、山体逐列挖空和底雪四铲。抽样无法保证未来任意两局都不同。
- ReliefCheck、BatchCheck accept 对照 1.3.0 和更早的包。切换到 rc.5 运行同一 PartyCheck reject，冷载缺少新能力，热载保留 1.3.0 候选 02。

以上检查未连接服务器。仍需主对话在原服核对两端开局与坡面碰撞、投掷及木铲碎冰、道具显示与按键、空中二段跳、冲击和防护的实际击退、跨房离场清理和即时战报。保留旧版修订及全部未测项。

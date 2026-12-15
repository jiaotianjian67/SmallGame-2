# TNT Run 1.0.2 · 供主对话验收

最低平台 SmallGame 0.1.0-rc.4，format 1、L1。Refs #6，依赖 #3、#5。平台核心 c03cc1805be7e04c76ef221b1037e6a007b7441f，文档 5c883e95439618f1f82e96cb0af3def181217727。平台须先集成。本包未经共享服实测，未部署、未发布。

## 与 1.0.1 的差异

|文件|变更|
|---|---|
|manifest.json|版本升至 1.0.2，更新介绍，新增 arena:circle、effects:step_sound、room:modes、items:timed、items:knockback_snowball、items:double_jump_feather。id 与 alias 均保留 tntrun，2–8 人，开局倒计时 5 秒。|
|arena.json|17 格方形改为半径 16 的圆，允许边缘跌落，外扩 3 格水平限位。层顶间距从 5 改为 6。人数 × 2，默认上限 20，因此当前自然开局 4–16 层。沙子、沙砾和 TNT 底层保留。|
|rules.json|同格首次踩踏加引燃声，保留粒子与 8 tick 延时移除。新增经典和派对预设。保留无局限时、lastAlive、tie none。|
|views.json|字节不变。原版 Boss 条与增强端时间区由核心按定时发放配置生成，无额外计时变量。|

## 操作图解与主对话验收单

准备区 → 第一位在线成员选模式 → 全员准备 → 完成建场 → 开始计时

- [ ] 原服 127.0.0.1:25585 确认核心版本、包摘要和无编辑草稿。原版和增强端进入同一房间。验证默认经典，准备页或 /sg mode party 切换清空准备，/sg mode classic 切回。非首位和局中不可切换。
- [ ] 经典运行超过 20 秒，无道具与发放计时。检查圆面、沙砾混铺、TNT 底层、层间距及边缘跌落。水平超出半径 19 时受限，不应挡住向下跌落。两人同格验证声音只响一次，8 tick 后表面和底层消失。记录听测结果。
- [ ] 派对从建场完成开始，每 400 tick（正常 20 TPS 时 20 秒）发放。原版 Boss 条、增强时间区分别截取发放前倒计时和获得提示。每名在线存活者独立随机一件，未使用则替换。连续看两周期，注意离线、淘汰、离房和结算清理。
- [ ] 选第 1–8 格右键投掷雪球，验证仅击退同场有效玩家。羽毛在空中右键二段跳，落地再重置。第 9 格仍是控制中心。退房后不带出道具。原版和增强端分别 F2 取图，目前无实机截图。
- [ ] 同名重载前先让一号房占座，二号房重载后再入。核对日志的旧新修订、方圆差异与回退效果。不得同时装两个同 ID 包。

### 管理员调参

每条等上条返回。下列是默认值，间隔可调 20–72000 tick，半径 4–16，外扩 0–6，上限 1–20，间距 4–6。

```text
/sg edit tntrun set arena.radius 16
/sg edit tntrun set arena.outerMargin 3
/sg edit tntrun set arena.layers "players * 2"
/sg edit tntrun set arena.maxLayers 20
/sg edit tntrun set arena.spacing 6
/sg edit tntrun set rules.modes.1.grant.intervalTicks 400
/sg edit tntrun validate
/sg edit tntrun save
```

rc.4 的 shape 只接受 circle。方形要求去掉圆形字段并增加 size，草稿指令不能增删字段或整体替换 arena。切成方形需另制兼容修订，不能单条指令完成。失败时用 /sg edit tntrun discard 丢弃草稿。

## 离线证据

Java 25，临时目录复制 build/packs 和 gamepacks。主工作区已转入其他开发分支，按交接运行工作区 VerifyGamepacks.java，并另取 5c883e9 的同名校验脚本以 rc.4 交付 JAR 验证，均退出 0。四个根 JSON 逐字节等于 src。校验器重打的临时 ZIP 不作为交付摘要。

另用 java -ea RunCheck 调用交付 JAR 实际加载本 ZIP。初次运行过滤类路径导致缺少 Minecraft Entity，退出 1。改用 rc.4 JAR 优先并附完整 server.cp 后复测退出 0。旧房保留间距 5，经典 2–8 人每层 797 格、间距 6、4–16 层。模拟相同落脚触发一次声音回调和延时移除。派对 399 不发、400 发一次、800 再发，离线与淘汰过滤、结束清理。半径 17、上限 21、间隔 0 和 shape=square 校验拒绝。上限调为 3 实际裁剪至三层。旧包同名恢复摘要一致。以上均为离线逻辑检查，不含真实显示、物理或网络验证。

## 同名升级和回退

由主对话备份已核验旧包至加载目录外，替换 world/smallgame/packs/TNTRun.zip，执行 /sg reload 后核对 /sg status 和新房。回退用原 1.0.1 同名覆盖并重载，旧房清空后复核。之前的 1.0.2 未发布草稿保留在提交 fe6e744，不用作回退包。

- 1.0.1 SHA-256 A07E5BFC4CEA64A03B6169693679FF581AF41196837F65945451A8BF0063A4F2
- 1.0.2 SHA-256 1EF041A1237318411165B4F79DB63C594363D891A55A38AC53B048ADCDC06631

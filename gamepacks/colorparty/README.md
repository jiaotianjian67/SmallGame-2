# 色盲派对 1.0.2 · 候选 02

[任务 #4](https://github.com/jiaotianjian67/SmallGame-2/issues/4) · [Draft PR #8](https://github.com/jiaotianjian67/SmallGame-2/pull/8) · [依赖 #3](https://github.com/jiaotianjian67/SmallGame-2/issues/3) · [候选 ZIP](releases/1.0.2/candidate-02/ColorParty.zip) · [验证与实机清单](checks/候选02.md)

**待主对话实机验收。** 需要 SmallGame 0.1.0-rc.5 的回合扩展。平台与 CI 修订先合入，游戏包后合入。未部署、未发布。候选 01 和 02 共用玩法版本 1.0.2，请核对 [SHA-256](releases/1.0.2/candidate-02/SHA256SUMS.txt)，不能只看版本号。

## 试玩图解

下载并打开[交互预览](回合预览.html)。选择经典或派对模式，拖动至任意一轮，勾选“查看撤地后”观察剩余方块。白点标出目标格。数据由 rc.5 规则引擎离线生成，不代表客户端实测。

1. 通过大厅或 `/sg game colorparty` 进入，2–8 人同房。首位在线成员在准备页选择模式，或用 `/sg mode classic`、`/sg mode party`。切换模式清空准备，全员准备后倒计时 5 秒。
2. 奇数轮随机散点，偶数轮随机使用条纹、棋盘或方环。第一轮随机选色，此后每轮有 5% 概率沿用上一轮目标色。前八格显示安全羊毛，第九格为控制中心。
3. 首轮有 6 秒找颜色，每轮减少半秒，最短 2 秒。到时撤去其余羊毛，经过 2 秒换图。跌落即淘汰，最后一人获胜，全员淘汰无冠军。
4. 派对模式的存活在线玩家获得副手虚拟击退雪球。选中第 1–8 格右键投掷。未使用的雪球最多保留一枚，补给不会叠加。

|轮次|经典模式|派对模式安全格|派对补给|
|---|---|---|---|
|1–10|常规，无道具|常规|无|
|11–20|常规，无道具|常规|11 首发，16、19 补给|
|21–25|常规，无道具|36 格|22、25|
|26–30|常规，无道具|24 格|28|
|31 起|常规，无道具|16 格，持续到结束|31、34、37…|

常规阶段的目标格数随图案与颜色自然变化。派对按交接建议选用 36 → 24 → 16。17×17 地板划分为 16 个区域，末阶段仍保证每区一个安全格。可达性按格中心的直线距离验证，不保证所有玩家都能在倒计时内抵达。

## 相对候选 01 的四文件差异

|文件|变化|
|---|---|
|manifest.json|移除 rules:exclude_previous，追加 arena:scatter、rules:repeat_chance、items:repeat_from、room:sparse_stages。保留其他 5 项能力、format 1、L1、版本、名称、描述、ID 和 alias（colorparty）、人数、倒计时与掉线策略。|
|arena.json|逐字节不变。单层 17×17，六色羊毛。|
|rules.json|start 与 next 的 choose 都把 scatter 加入原三模板池，去掉 excludePrevious 和全局 sparseFrom，改用 repeatChance=5。派对 grant 保留 from=11、every=3，增加 repeatFrom=16 和本模式的三段 sparseStages。经典不配置发放或阶段。变量、计时、撤地、跌落、lastAlive 与 tie=none 不变。|
|views.json|逐字节不变。保留目标栏、轮次、存活人数、生存时间及离房按钮。|

## 同名回退

由主对话在固定服安排测试。先核对磁盘包、服内草稿和原始哈希，在加载目录外备份。只保留一个 ColorParty.zip。若出现异常，以备份同名替换，执行 `/sg reload`，再用 `/sg status` 和新开房验证恢复的修订。已占座的房间保留各自修订至释放。包替换本身无需重启，若需回退核心先退出所有房间并恢复配套包。不能把本候选放到不支持新能力的旧核心。

## 历史

[1.0.1 原件](releases/1.0.1/ColorParty.zip) · [候选 01 ZIP](releases/1.0.2/candidate-01/ColorParty.zip) · [候选 01 验证证据](checks/验证.md) · [候选 01 预览](checks/候选01预览.html)

原提交 946d137 保存候选 01 当时的完整源码、说明与测试。复现历史断言请使用该提交及 rc.3。当前 src 仅对应候选 02。

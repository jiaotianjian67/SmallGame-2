# 涂色大战 1.0.0 · candidate-01

面向 SmallGame 0.1.0-rc.44 的本机和远程验收候选，未正式发布。原 dev.3-03 直接复制，SHA-256 见 SHA256SUMS.txt。两处统一使用 paintwar.zip，不解包、不改名。仅四个 L1 JSON，无额外客户端依赖。禁止在 rc.43 单独加载。

## 安装和回退

由集成人确认最终核心支持 arena:territory、items:floor_tool、rules:territory、room:modes、items:area_tools、rules:area_events 及 core:1，并执行整组兼容检查。保存备份世界、配置、现有包和编辑记录，检查同 ID、别名、同名文件与服内编辑冲突。将单份 ZIP 放入实际世界的 smallgame/packs/。沿用既有维度绑定，初次启用按平台指南初始化。在没有进行中比赛和编辑冲突时按平台流程加载，检查 /sg reload、/sg status、/sg game paintwar。远程包仅按对应世界目录携带同一文件，保留服主配置。

若异常，停止新开局，待现有比赛结束，移出新增 ZIP 或恢复备份中的同名原包并重载核查。核心回退须按主线停服备份流程配套恢复，不删除世界或重置绑定。

## 范围与证据

2–16 人，木锄主手右键，第二格使用活动道具。经典、争夺、消退、团队自动及固定 2/3/4 队、派对、圣诞双队及个人。详细规则和维护说明见游戏目录 README。

核心 dev.3 4034bf04f6a0b1e1a0c309fa3ba1ac4823be1166，JAR SHA-256 9f9a09b78b411a7890b027d42579a492cf0617eb75e0b74faa6225f764d61a03。JDK 25，Gson 2.13.2，Minecraft 26.1.2 运行库。按 dev/dev.3-02 的 PaintCheck 命令以本候选为归档输入验证。重建字节一致，实际 Packs/Game 离线 300 组，满图、并列、热更拒绝与回退通过，rc.43 原七包摘要不变。Node 参考模型 9 组通过。

交接时尚未取得最终 rc.44 JAR。待主线整组验证和双端实测，重点为实际木锄输入、队伍和排行榜、投射与冲刺碰撞、节日音画、重连、清理、负载。暂无实体装饰。旁路未部署。

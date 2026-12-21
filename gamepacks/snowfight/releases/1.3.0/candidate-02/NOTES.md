# 雪球大战 1.3.0 候选 02

[场地 #138](https://github.com/jiaotianjian67/SmallGame-2/issues/138) · [底雪 #141](https://github.com/jiaotianjian67/SmallGame-2/issues/141) · [校验](SHA256SUMS.txt)

沿用[候选 01](../candidate-01/NOTES.md) 的三倍半径和密集起伏。只新增 arena:harvest_base 与 cover.baseLayers=8。表层 1–8 片，中层 8 片，最底部另有 8 片。中层剩一片时仅采该片，底雪完整露出。保持每 1 tick 最多 2 片，每片得 2 枚。底雪单独需要四次成功采集，按住可连铲，实际耗时另计换层重新瞄准。整列共 9–12 次。

## 离线验证

Java 25，在本游戏目录编译 checks 中 RevisionCheck、LargeSnowCheck、ReliefCheck，使用对应服务端 JAR 和 server.cp，运行时加 -ea。

- rc.42 运行 LargeSnowCheck，核对四文件、旧包原件及两份候选摘要，缺能力冷载拒绝，热载保留 1.2.0。rc.43 首轮 EB3133E4 运行 ReliefCheck reject，缺少 arena:harvest_base 时同样保留旧件。
- rc.43 构建 09BF2B92E04C4A3B995522BA59A94F641DB811C48A6E17795A985961D8A5DB67 运行 ReliefCheck 通过。2–16 人各 8 个种子，120 组、630168 列，逐列验证目标高度、剩余片数和耗尽拒绝。每列底雪均为 8→6→4→2→0。同种子复现，正交和对角最大落差分别 2 和 4 片。原半径内沿行列统计坡度变向，忽略平段，共 18937→37882 次。回退原包成功。
- 未由本旁路连接服务器。世界实际方块、薄层碰撞、采集收益、跨区、清场和双端显示由主对话协调实测。

## 维护与回退

源文件位于 src，打包命令为 pwsh -File checks/Pack.ps1 -Candidate 2。原候选不可覆盖。安装前核对核心能力并备份世界、原件和服内编辑，加载目录仅同名放一份 snowfight.zip。重载核对新房完整摘要，区分同号候选。回退恢复 [1.2.0](../../1.2.0/snowfight.zip) 并重载，旧房保持绑定至结束。

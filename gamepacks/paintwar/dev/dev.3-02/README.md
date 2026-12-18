# 涂色大战 1.0.0 开发验证 02

仅供离线复验。依赖 0.1.0-dev.3 提交 775090e384d8a43a8a74dbdfbbfd4c02f266282e，核心 SHA-256 a984bd00e294daf6703d3c4aac41cbf2f5fe29edbd6f4a5b698a84f59f1e3907。旧 dev.3 同名版本不具备新契约，回退需配套恢复 dev.3-01 与 68037bb。未部署。

- 房主通过切换模式选择经典、争夺、消退、团队自动或团队 2/3/4 队。自动按 2–5、6–8、9–16 人分为 2、3、4 队。固定队数超过人数时核心按人数截断。对局仍为 120 秒，经典涂满提前结束。
- 新增剩余秒数。战况合并名次、占比及净领先，正数为领先最佳对手，负数为落后。已用时间为核心要求的 time 字段，remaining 表示中立格数。
- JDK 25、Gson 2.13.2。工作目录 gamepacks/paintwar。首次按第一版命令验证战报退出 1，缺少 Brigadier Message。将核心 JAR、Gson、Minecraft 26.1.2 common 与该版本运行库（含 Brigadier）组成 Windows 分号分隔的 $cp，$previous 指向 rc.42 原七包目录后重跑通过。

```powershell
javac -encoding UTF-8 -cp $cp -d build/views86 tests/PaintCheck.java
java -ea -cp "build/views86;$cp" io.github.jiaotianjian67.smallgame.PaintCheck $previous
node --test tests/*.test.mjs
```

实际核心离线验证 7 入口 × 15 人数 × 圆方两形状共 210 组，核对队数、归属、倒计时和排名。另验房主循环切换、非房主拒绝、满图、末刻同分战报、热更失败保护、方形切换与回退。七包共存摘要保持。参考模型 9 组通过。未测真实双端、重连、网络性能及服内清场。派对、圣诞仍待 #97 #98。

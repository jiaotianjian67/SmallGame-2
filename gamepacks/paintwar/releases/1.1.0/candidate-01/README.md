# 涂色大战 1.1.0 · candidate-01

Refs #82、#178、#179。原有六种玩法、十个入口。新增 rules:territory_expansion 依赖，仅默认经典采用 expandFromSpawn。自动占领出生格得 1 分，之后只能右键涂己方任意格同层八邻的中立格。先按本刻开始时的归属过滤，再按距离仲裁。其他入口保持自由选格规则。

## 特殊工具

核心按道具类型在第二格显示不同物品，中文名称保留。大画笔用刷子，油漆桶用桶，极速颜料用糖，保护用盾牌，橡皮擦用海绵，彩虹画笔用荧光墨囊，礼物用箱子，星星用下界之星，颜料雪球用雪球，染色冲刺用羽毛。第一格木锄、第九格菜单不变。

## 安装与回退

仅交集成人安排。需匹配 0.2.0-rc.11 接口的核心。核对本目录 SHA256SUMS.txt、备份旧包及编辑记录，确认无冲突后在实际世界 smallgame/packs/ 同名替换 paintwar.zip，禁止并存两份。按主线流程升级核心、检查目录与新开局修订。回退请恢复 releases/1.0.0/candidate-01 原包，降级核心前确保没有依赖新接口的修订或运行局。勿覆盖服内编辑。

## 验证记录

联调核心 6d7c39bc443d9b5ea8c9b41cd50aada0354f9cff，JAR SHA-256 09ad1041ca006c0b1de0b9cb8556d77768e86bf7cc624303dc05d4342ab287fe。JDK 25、Minecraft 26.1.2 common 和运行库。工作目录 gamepacks/paintwar。将 $cp 指向核心与依赖，$previous 指向 rc.10 十包目录。

    javac -encoding UTF-8 -cp "$cp" -d build/verify tests/PaintCheck.java
    java -ea -cp "build/verify;$cp" io.github.jiaotianjian67.smallgame.PaintCheck $previous
    node --test tests/*.test.mjs

- 实际 Packs/Game 离线 300 组通过，覆盖 2–16 人、圆方、十入口。八方向、隔格拒绝、资格先于距离、满图、末刻并列、旧局隔离、热更回退及其他九包摘要保持通过。归档与重建字节相同。
- 换用 rc.10 核心编译运行，末尾加 reject，确认拒绝缺失扩张能力的新包且保留旧包。Node 模型 10 组通过。
- #178 已核源码与 JAR 物品映射。未实测双端图标、桶盾雪球原版副作用、真实点击、断线重连及满载。未自行部署。

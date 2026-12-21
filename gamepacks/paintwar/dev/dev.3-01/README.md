# paintwar 1.0.0 开发验证 01

仅供离线验证，未部署，不能作为正式候选。基线 0.1.0-dev.3 68037bb076f17b5d72229936f8d61e9729146d47，核心 SHA-256 为 0b4f1bebdc9b27ac6b8278e8a80c48493b7c878419f02da4831cdc12bfccac67。ZIP 摘要见 SHA256SUMS.txt。

经典、争夺、消退和团队双队，各 2400 tick。经典满图提前结束，消退 300 tick 先到期，末刻先命中后结算。团队轮分，首两色红蓝。HUD 按核心现有字段显示已用时间、中立格数、在场人数、颜色编号、积分和排名。倒计时、占比、领先差距、完整战报待核。仅提供圆形默认包，方形按同一配置替换 shape 和四档 size 进行验证。

## 复验

在 gamepacks/paintwar 目录，用 JDK 25、Gson 2.13.2、Node 24。在 PowerShell 将 $core、$gson、$previous 分别指向上述 JAR、Gson JAR 与 rc.42 七包目录。只在 build 下临时加载，验证通过后打印圆形包位置。新修订另建目录，不覆盖已存 ZIP。

```powershell
node --test tests/*.test.mjs
javac -encoding UTF-8 -cp "$core;$gson" -d build/classes tests/PaintCheck.java
java -ea -cp "build/classes;$core;$gson" io.github.jiaotianjian67.smallgame.PaintCheck $previous
```

- 实际 Packs 和 Game 离线验证 2 形状 × 4 模式 × 15 人数共 120 组。另验两形状满图、末刻平局、独立局、直径 53 拒绝保留旧版、方形热更和圆形回退。rc.42 七包共存且摘要未变。
- Node 参考模型 9 组通过。原模型拒绝第 2400 tick 的点击，已按 dev.3 允许末刻命中，2401 冻结。
- 命中由测试直接提交，未验证真实右键、断线重连、双端可见性、网络、视距、实际负载和服内恢复。尚缺队数选择及自动分队档位、派对和圣诞模式。不得安装到固定服，回退仅需弃用验证包。

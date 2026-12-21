# 雪球大战 1.5.0 候选 01

关联 #239 与公共接口 #240、#241、#242。格式 1，L1，游戏 ID 与别名均为 snowfight。仅替换游戏数据。投掷、冷却、挖掘、胜负及 120 秒时限不变。

- [游戏说明及安装回退](../../../README.md)
- [验收清单](../../../checks/收圈验收.md)
- [校验值](SHA256SUMS.txt)
- [旧包](../../1.4.0/candidate-01/snowfight.zip)

## 包侧离线记录

在本游戏目录下使用 Java 25。编译时使用待验核心和其运行依赖，检查类输出到 checks/build。临时目录只包含单个同名 ZIP。

- 0.3.0-rc.14 运行 EdgeCheck reject。旧核心拒绝 plan，热加载失败仍使用 1.4.0，冷启动不注册新包。
- #240 开发构建运行 EdgeCheck accept。对照两种模式、六档半径、每档 16 个种子。1.4.0 的 192 局外圈雪山均为零，1.5.0 的 192 局均有内外雪山。出生格无凸起。检查首刷与补刷、同点争抢、旧房修订、双人胜负和同名回退。
- CollapseCheck 覆盖两种模式、六档半径及四种形状共 48 局。每局挖空一列，九次预警和塌陷后圆面剩 196 列，环面剩 167 列。初验把上局轮廓和同一随机种子传给新局时，环形 12 组重复。复现已转交 #241。

- 复测使用 smallgame-0.3.0-rc.14+api240.jar，SHA-256 为 CEE7D207A2AD6766A051647EF9748D9EDF296F99B7BEE97361EF3BC34599F685。核心修正 ring3 排除规则后，同一 ZIP 运行 EdgeCheck accept 与 CollapseCheck 均退出 0。1–16 人道具补齐验证通过，48 组轮廓重抽中连重 0 组。此为开发构建，不能用原版 rc.14 替代。

## 复验入口

```powershell
# 在本目录上三级的游戏目录执行。$cp 为待验核心及其依赖组成的类路径。
$zip = "releases/1.5.0/candidate-01/snowfight.zip"
$pkg = "io.github.jiaotianjian67.smallgame"
javac -proc:none -encoding UTF-8 -cp $cp -d checks/build checks/RevisionCheck.java checks/LastAliveCheck.java checks/PartyCheck.java checks/EdgeCheck.java
java -ea -cp "checks/build;$cp" "$pkg.EdgeCheck" accept $zip
# 旧核心将上一条 accept 改为 reject，跳过下两条。
javac -proc:none -encoding UTF-8 -cp "checks/build;$cp" -d checks/build checks/CollapseCheck.java
java -ea -cp "checks/build;$cp" "$pkg.CollapseCheck" $zip
```

## 实机待验

由主对话协调固定服。以上检查没有运行图形客户端，未验证光柱的可见距离、拾取和塌陷时显示清理、跨房隔离、实际方块移除及大场性能。

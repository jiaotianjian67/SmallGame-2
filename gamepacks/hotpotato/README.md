# 烫手山芋 · Hot Potato

[玩法 #22](https://github.com/jiaotianjian67/SmallGame-2/issues/22) · [迭代 #188](https://github.com/jiaotianjian67/SmallGame-2/issues/188) · 1.2.0 · L1 · 2～16 人

**[1.2.0 候选 01](releases/1.2.0/candidate-01/NOTES.md)** 依赖 [#187](https://github.com/jiaotianjian67/SmallGame-2/issues/187)。已在 0.2.0-rc.8 固定服留用。新旧移动对照与双端验收范围见[验收记录](checks/记录.md)。

**[1.1.1 候选 02](releases/1.1.1/candidate-02/NOTES.md)** 为 rc.43 起的旧版对照包。五模式使用 4 格传递距离和成功交接声光。需要 [#143](https://github.com/jiaotianjian67/SmallGame-2/issues/143) 与 [#25](https://github.com/jiaotianjian67/SmallGame-2/issues/25)。[旧候选 01](releases/1.1.1/candidate-01/NOTES.md) 仅 3 格，勿混用。详见[验证记录](checks/记录.md)。

**历史版本 1.1.0 曾在 rc.37 固定服验收，五模式双端双人到期结算通过。** [1.1.0 候选](releases/1.1.0/candidate-01/NOTES.md) 依赖 [#89](https://github.com/jiaotianjian67/SmallGame-2/issues/89)。原 1.0.0 四模式 ZIP 保留。详见[原服验收范围](checks/记录.md#原服验收范围)。

## 临近爆炸的警示音

0.2.0-rc.7 上，极速模式双端声音事件验证通过。五种模式沿用原包的 5 秒和 2 秒危险阶段。最后 5 秒每 0.5 秒响一次，最后 2 秒升调并加快到每 0.25 秒一次。每次从当前持有者位置发声。多枚时，自己持有就听自己的，否则听最近的同房持有者。转手继承节奏，同一刻优先播放交接或淘汰音。神秘模式仍隐藏精确倒计时。仅升级游戏包不能为旧核心启用此功能。

## 怎么玩

选择房间，由首位在线玩家选择模式。准备倒计时 5 秒。开局随机抽持有者，持有者移速提高 10%。瞄准 4 格内另一位存活玩家，点击左键传递，稍微瞄偏也有机会传中。单纯靠近不会传递。传递不造成伤害，也不增加剩余时间。玩家不可把山芋丢在地上。

默认经典模式没有额外传递冷却，接到后下一 tick 即可传给第三人。其他模式接到山芋后等待 0.5 秒。传出者在 0.75 秒内不接受任何玩家回传，双人决赛缩短为 0.4 秒。非经典模式还须等接收后的 0.5 秒冷却结束。持有者可以追近假装要传，接近到期时再出手，但最后一刻以服务端为准。

### 五种模式

|模式|时长|持有者与提示|
|---|---|---|
|经典|20 秒起，每轮减 2 秒，最低 6 秒|1 人，公开剩余时间|
|神秘|在当轮经典时长的 75%～100% 内随机，最低 6 秒|1 人，不显示精确秒数或进度，仅在最后 5 秒、2 秒加强声光和危险等级|
|多重危机|沿用经典时长，共用一个公开截止时间|每轮开局存活 2～5 人抽 1 枚、6～10 人抽 2 枚、11～16 人抽 3 枚。不可传给已有持有者，到点同时淘汰|
|极速|12 秒起，每轮减 1 秒，最低 5 秒|1 人，公开计时，保护同经典|
|缓冲|与经典相同|保留 1.0.0 经典的 0.5 秒传递冷却|

每轮重新抽取。倒计时结束时仍持有者被淘汰。最后一人获胜，无人存活则无冠军。沿用个人战报的名次、存活时长与胜负。16 人全程不退场，经典最多 15 轮共 146 秒，多重危机 8 轮共 104 秒，极速 15 轮共 103 秒，均未计准备和结算。

## 服务端裁决与显示要求

- 按同房在线存活名单无放回等概率抽取。轮次从 1 开始，20 tick 为 1 秒。经典时长 C = max(120, 400 − 40 × (轮次 − 1))。神秘取 [max(120, ceil(3C/4)), C] 的均匀整数 tick，经典降到 6 秒后神秘也固定为 6 秒。极速为 max(100, 240 − 20 × (轮次 − 1))。
- 交接优先认左键明确点中的目标。对移动目标最多回看 3 tick，水平和垂直容差分别为 0.25、0.15 格。轻微瞄偏时允许主动左键在 8° 内辅助选择。保留 4 格和遮挡检查，明确目标失败不得改投。移动靠近不会自动传递。
- 不再强制两人身体分开后才能回传。仍受冷却、传出者免接、现时存活、同 tick 去重和截止时间限制。失败短提示仅给本人，持续 12 tick 后恢复原信息。
- 成功 tick 为 t，经典 t+1 起可再传，其余模式 t+10 起可再传。按传出时存活数设置 t+15 或 t+8 起允许接回。到期 tick D 不再受理转移，D−1 的成功仍有效。所有到期者按同一快照淘汰，先判断剩余人数再换轮。
- 离场、断线或死亡立即淘汰，grace=0。截止前即使仅余 1 tick 也立即从剩余未持有者中重新抽取，沿用本轮截止。保护针对玩家回传。rc.14 系统补抽在全部空闲存活者中随机选择，可能抽中刚传出者。绝不允许重连恢复本局资格。轮中仅在人数不足时减少到不超过存活数减一，下轮重新查档。已到截止则不为过期实例补抽。
- 地板固定，单层无障碍，半径按开局人数 2、4、6、8、10、12、14 分档为 6～12。局中不缩圈。圆周缺格风险见 #26，须有受保护的内边界才开放。已配置一格内缩。现有外扩 0 不能保证封闭。
- 头顶粒子、同房名单、虚拟副手烤马铃薯、个人警告、成功传递和危险音效需双端可辨。淘汰只发视觉和音效，绝不生成真实爆炸。保留第 9 格指南针。神秘模式禁止在控制页、Boss 条或网络帧中泄露精确截止。计时淘汰不能误报为跌出场地。
- 仅持有者可发有效意图，最多 3 枚、每枚至多检查其他 15 人，不为全场逐对持续查距离。建议每实例每 5 tick 至多一组 4 粒子，提示按状态变化更新，声音按接收人合并。预算为接口验收目标，未实测。

## 依赖与续做

|申请|1.0.0 必须满足的能力|
|---|---|
|[#23](https://github.com/jiaotianjian67/SmallGame-2/issues/23)|持有状态、随机分配、多枚同步、计时淘汰、退场立即重抽继承余时。**以此处后续确认的补抽规则为准，覆盖原单中的退场提案**|
|[#24](https://github.com/jiaotianjian67/SmallGame-2/issues/24)|无伤害左键点人、距离、重叠、冷却及保护|
|[#25](https://github.com/jiaotianjian67/SmallGame-2/issues/25)|角色投影、危险阶段、期限保密及准确淘汰提示|
|[#26](https://github.com/jiaotianjian67/SmallGame-2/issues/26)|安全封闭圆场，不从缺格边缘跌落|
|[#27](https://github.com/jiaotianjian67/SmallGame-2/issues/27)|持有者局内临时移速与撤销|

1.0.0 首个已验证核心为 0.1.0-rc.14（f3a5243）。对照 [验收清单](checks/验收.md) 做五模式回归。保留此目录、ID、alias 和首包历史修订。后续兼容修复递增修订号，兼容功能递增次版本，破坏性改动递增主版本。

## 离线验证

在仓库根使用 Java 25、PowerShell 7 和 Node.js。CoreRoot 指向主工程本地只读目录，需要 dist 下对应运行 JAR、三款原 ZIP 及 .local/server.cp。检查固定 SHA-256，过滤主工程编译输出，测试临时目录仅在本包 checks 内创建并回收。

```powershell
node gamepacks/hotpotato/checks/expectations.mjs
./gamepacks/hotpotato/checks/Pack.ps1
./gamepacks/hotpotato/checks/Preflight.ps1 -CoreRoot <主工程> -RC 10
./gamepacks/hotpotato/checks/Preflight.ps1 -CoreRoot <主工程> -RC 11
./gamepacks/hotpotato/checks/Preflight.ps1 -CoreRoot <主工程> -RC 13
./gamepacks/hotpotato/checks/Positive.ps1 -CoreRoot <主工程>
./gamepacks/hotpotato/checks/Positive.ps1 -CoreRoot <主工程> -Cooldown 36
./gamepacks/hotpotato/checks/Positive.ps1 -CoreRoot <主工程> -Cooldown 37
./gamepacks/hotpotato/checks/Positive.ps1 -CoreRoot <主工程> -Reach
./gamepacks/hotpotato/checks/Positive.ps1 -CoreRoot <主工程> -Four
./gamepacks/hotpotato/checks/Positive.ps1 -CoreRoot <主工程> -Four -TestJar <验证核心> -Digest <对应SHA256>
./gamepacks/hotpotato/checks/Positive.ps1 -CoreRoot <主工程> -Pursuit
./gamepacks/hotpotato/checks/Positive.ps1 -CoreRoot <主工程> -Pursuit -TestJar <支持核心> -Digest <对应SHA256>
```

Positive.ps1 以 Java 25 编译包外测试，在隔离目录内使用指定运行 JAR 和三款对照包。-Pursuit 无参数时验证 rc.7 拒绝和回退，提供核心与摘要后验证新版，不启动服务器。详见[测试记录](checks/记录.md)。预检使用无传递的临时计时器验证旧版基础功能。预检只在内存中为临时夹具去掉新增能力和内界，再用候选原件验证旧核心拒绝与同名恢复。打包使用 PowerShell 7.4+ 和 Node.js 20+，重复运行比对字节，候选有变化时用 -Candidate candidate-02 等新编号。

## 安装、升级与回退计划

由主对话协调验收，原件位于 releases/1.2.0/candidate-01/hotpotato.zip，尚无正式发行版。按 SHA256SUMS.txt 核验摘要，确认支持核心和可用维度，备份原目录、检查编辑草稿。由主对话在原服协调同名安装，执行 /sg reload、/sg status、/sg game hotpotato，检查五模式和新房 Started 摘要。不得用不同文件名并存相同 ID。

升级时先在加载目录外留存原件，旧房锁定原修订。需回退时恢复已核验旧 ZIP 再重载，并用新房核对摘要。首次安装没有旧版时，将包移出扫描目录再重载，等待旧局清场，保留维度绑定。回退核心前先撤下依赖新能力的包。未授权旁路部署。

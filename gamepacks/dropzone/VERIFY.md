# 目标与失败用例

在写实现之前登记。下列项目须分开标记模型、加载器和固定服结果。

- 跳台未放行就跌落，超时躲在边缘，传送后旧位置再次计分。
- 40 格高速跨越平面，边线正好相切、压住封格、池外、跨四格、负坐标。
- 同 tick 争抢、重复事件、最后一格多人争抢、耗尽后仍有玩家滞空。
- 生命扣至零、积分到时、回台撞人、真实受伤掉落、断线及切房。
- 无真实流体，连续封格后不回填。取消、满池、重开、跨房及重载不串状态。
- 核心拒载缺文件或缺能力，旧五包摘要与注册不变。原版和增强端同房显示、手感、计分、战报及恢复由主线排期。

## rc.39 离线验证

- 在本目录运行 `node tests/check.mjs`。3 模式 × 1–16 人共 48 局，逐局封完 121 格。边界、抢格、顺序、重试、超时、全灭及截止刻断言通过。模型按每玩家每刻一个权威动作输入，穿面插值独立验证，不模拟完整运动和网络。
- Java 25 下执行 `java -cp "<rc.39 JAR>;<Gson 2.13.2 JAR>" tests/Probe.java "<rc.39 交付目录>" tests/legacy-manifest.json`。核心 111d020，JAR SHA256 36a5b17d6c135a711944c180a63516c1fc9e61a909bc8d1f2b2e4e5177a8ff0a。真实 Packs 核对旧五包，只有清单时拒绝且旧目录不变，临时平面正对照共六包加载通过。
- 未测真实跳水规则加载、四边可达性、回台、实际生命与背包、重连、清理、线路、双端反馈和战报。未部署。

## #119–121 离线契约第一批

rc.39 基线 ed3ea860ec955452e653a52fcbd0879ed0fae4e4，独立测试 JAR landing-119.jar 的 SHA-256 为 A602B4EA2FDF5CA1D097D9AA68F2F9EA26DE3166572F1EE6573ADDEFE987680D。仅供测试，不放入 mods 或交付包。

在本目录用 Java 25，将 $jar 指向核准 JAR，$out 指向独立空编译目录，PowerShell 执行以下命令。

```powershell
java -ea -cp $jar io.github.jiaotianjian67.smallgame.LandingCheck
javac -cp $jar -d $out tests/DropCheck.java
java -ea -cp "$jar;$out" io.github.jiaotianjian67.smallgame.DropCheck
```

核心自测和包侧独立断言通过。实际调用 LandingRound，三模式各 1–16 人耗尽共 48 局、5808 次封格。最后一格同时覆盖等距得分、较远者保留连中、空中不罚。核对贴边、跨格、瞬移、旧尝试、全灭、封格失败、换边超时、竞速扣分与第 1800 tick。LandingArena 使用内存 Site，核对 121 格池、四座 3×2 台、分批建撤、中断清理和回台调用去重。未接入实际玩家、世界或 Packs，上一节实机未测项不变。

## candidate-01 · dev.3

- 使用核心 0910de8ae36f2cb8109b8571cb9cf9146ac37afa，SHA-256 A0C49A94948DD53A5C68B97CE25913ED025D28F0FE51037EED8AAEA54EEA3860。Java 25、Gson 2.13.2、PowerShell 7。执行 `./tests/verify.ps1 -Jar <核心> -Gson <依赖> -Dist43 <rc.43交付目录> -JavaHome <JDK25>`。使用 tests/build 中的隔离目录，不读写服务器。
- 打包入口 `./tests/pack.ps1 candidate-01` 只用于全新目录，已有编号拒绝覆盖。ZIP SHA-256 d42c4d24a37eff39f12397de1db851cd74b23962688d2c1087d9f6e5019234c4。
- 实际 Packs 加载原七包和候选，Game 用合成 Foot 与内存 Effects 跑完三模式各 1–16 人共 48 局、5808 个封格。核对 145 格场地、同刻等距、余格、HUD、单人超时与三种截止、损坏同名文件回退、移除恢复。旧核心 rc.43 拒载且保留原七包。首次旧版对照误用相同临时目录，Java 退出 1，改为独立 old 目录复测通过。
- 压测同向换边时 16 人只有 4 个不同传送位置，已反馈 #119。上述耗尽测试使用加速采样，仅验证规则，不证明 90 秒内能实际跳完 121 次。
- 未上服。主线排期后须核对加载修订、四边视野和全池可达、多人碰撞、右键换边、落水粒子音效、边缘、重连、回台、战报、真实生命与物品保护、连续开局清理。原版与增强端均未实测，暂不发布。

## #119 同侧换台复测 · dev.3 926ab2a

原反例为 16 人同转南侧只有 4 个不同位置。使用核心 926ab2a6e13251d4f0af5b7d19cce9a400fa59d6，SHA-256 FBA0984D4EB4E9C956AECFCD07B046A3735658BD6B48E6830B453F26D3A3735C。tests/verify.ps1 现锁定此 JAR，旧基线脚本保留在 22a65a6。

- candidate-01 字节未改。实际 Packs/Game 离线验证三模式 × 1–16 人 × 北东南西共 192 次整房换边，所有席位互异、在跳台上、截止刻仍为 100。期望场地格数改为 121 + 8 × max(3, ceil(人数/2))，16 人时 185 格。
- 原七包共存、48 局耗尽、三个时钟、损坏回退、移除及 rc.43 拒载通过。独立临时 ZIP 在 8 项内替换字段，三模式两人落点后排名、连中、尝试序号均正确。候选仍用原 HUD。
- 验证仅覆盖房间逻辑坐标和字段值，玩家实体碰撞、遮挡、右键、传送、界面与恢复仍待双端实机。

## candidate-02 · dev.3 775090e

使用核心 775090e384d8a43a8a74dbdfbbfd4c02f266282e，SHA-256 A984BD00E294DAF6703D3C4AAC41CBF2F5FE29EDBD6F4A5B698A84F59F1E3907。包摘要 22c69dc79688ddb3147006b95c291bf3d9665a4a02fa289e0cd093c7f445482b。仅替换 views 的 attempt、side 为 progress、rank，八项上限不变。

沿用前述 verify.ps1 命令，-Jar 指向 775090e，另传 -PreviousJar 指向 926ab2a。原七包共存，实际 Packs/Game 从 01 切换到 02。三模式进度从第 1 次、连中 0、5 秒切至 4 秒、空中，再到第 2 次、连中 1、5 秒。另一席计时独立，名次从并列变为第 1 和第 2。48 局、192 次整房换边、截止、损坏回退和移除通过。926ab2a 拒绝 progress 并保留已加载的 01，rc.43 拒载且原七包不变。旧版热更保留仅限内存，回退必须换回磁盘原件。01 测试脚本见 d78dc0c。

未联网、未部署。高台重连修复、双端长进度文本是否截断、方向操作、声音、碰撞、战报和恢复待固定服验证。

## rc.44 · candidate-02 固定服开局

- 已核对主工程 dist/0.1.0-rc.44/ 下的核心与游戏包。核心 67358ce，JAR SHA-256 dbb6760bb88bffb1869fc54dfb68c2eb745313666dc0119192464ce22ac84fa9。dropzone.zip 与本分支 02 的 SHA-256 一致，均为 22c69dc79688ddb3147006b95c291bf3d9665a4a02fa289e0cd093c7f445482b。
- 主对话回传的固定服实测：十包加载无隔离。自动原版与增强客户端 Opening 通过，核对实际开局修订、环绕、悬停、开局、双端 HUD 下发及离场释放。本旁路未连接服务器或重新部署。
- 本旁路另用 rc.44 JAR、Java 25、Gson 2.13.2 直接编译运行 tests/PackCheck.java，以 rc.43 原七包加 01、02 顺序加载。48 局耗尽、192 次整房换边、进度与排名、三模式截止、损坏回退及撤包恢复均离线通过。
- 未实测完整跳水与结算、真人换边和落点手感、同格争抢、真实生命与背包保护、高台重连、头像与 HUD 显示效果、多人满载。后续由主线协调三模式完整双端验收。

## #152 1.0.1 开发前基线

失败用例先登记于 #152。rc.47 核心 DFF0E49D9B6EEC00CB7834EFE2629A563646A4C81DCE15B9057349DF5BD1CE96 与原包 02。在包目录用 Java 25、核心和 Gson 2.13.2 编译 tests/PackCheck.java 与 tests/DeckRegression.java 到独立临时目录。以 -ea 运行 io.github.jiaotianjian67.smallgame.DeckRegression，参数为临时目录和 releases/1.0.0/candidate-02/dropzone.zip。此检查断言旧版行为，不能作为修复通过依据。

- 实际 Packs/Game 加合成 Foot，三模式各 16 席。重复当前方向触发 16 个回台请求。台上短跳 y=41→41.42→41 被判失误，经典与竞速回台，一命淘汰。正常下坠到 y=15 时未触发回台。未实测客户端闪回，现场原因待核。见 #153。
- 16 席同时命中不同格仍只有橙色。再次踩封格后经典与一命保留 1 分，竞速降至 0 分。见 #154。
- model.mjs 单独模拟 16 种非水面标记、同距共享分、最低获分席位展示、逆序仲裁、再次踩格不改色。运行 node tests/check.mjs。现有 02 未变更，不将离线模拟视为加载支持。

### #153 / #154 首批核心联调

临时构建 SHA-256 0C09B4E1CC1D0E4DF0FAF0EC30B1EF9C1FB50A33EDA76F94E30B2B4C8A370FF6，非正式候选。运行 node tests/seat-fixture.mjs tests/build/seat-唯一编号，在该目录内复制 tests/pack.ps1 至同名相对子路径并运行 candidate-01。测试包位于该临时目录内的 releases/1.0.1/candidate-01，摘要 a9be49526a8ea2ef548dd389289d3356693e2331b3d6a8de9eafa449c45f8bac，禁止部署。

用 Java 25、Gson 2.13.2、上述临时核心编译 tests/PackCheck.java 和 tests/SeatCheck.java，以 -ea 运行 io.github.jiaotianjian67.smallgame.SeatCheck，参数为临时目录和测试 ZIP。实际 Packs/Game 加合成 Foot 通过 144 组（3 模式 × 1–16 人 × 自色/轮换目标/出界）和 3 组同刻等距。仅测试假设为踩封格和池外扣 1 分、保留原命数规则。重选自身方向、原台短跳没有新增回台请求，离台优先于换向，时钟没有重置。尚无真人和双端结果。

### rc.48 正式核心离线复测

cac72b75872c945ab6cb6a54fe8f9f03e629de0d，JAR SHA-256 533B97D0BBF062F606275C3383131442ACF8A5CB3104EF7AB31980A97EA7F1BB。沿用上述临时 1.0.1 夹具，SeatCheck 第三个参数传入 rc.48 交付目录，使用隔离副本。对照换用 rc.47 JAR 及其交付目录，第四个参数为 reject。

- rc.48 原十包共存，替换同名夹具、损坏热更保留、撤回原件均通过，其他九包摘要未变。rc.47 拒绝新能力并保留全部原件。
- 三模式 144 组、3 组同距、3 组零分出界均通过，零分不下溢。独立模型 48 局复测通过。
- rc.48 随附包仍为 1.0.0 candidate-02（22c69dc7…482b），没有新配色或扣分声明。未连接固定服，未验证真人闪回。

### rc.48 固定服双端原地起跳（主线回传）

使用原件 1.0.0 candidate-02，独立原版和增强客户端由测试模组触发跳跃。两端 Y 坐标均为 201 → 202.2522 → 201，连续升降后落回原台，本场景未见中途闪回。退出后的预留和结算正常结束，无隔离。旁路未连服或更换包。

未覆盖真人操作、高延迟、改向连点、离台下坠闪回和 1.0.1 配色与扣分，不能推断全部闪回已消除。

### #152 规则确认与 rc.53 负向验证

用户确认只在 CLOSED、OUTSIDE 扣 1 分保底 0，不扣生命。TIMEOUT、MISSED 不受影响。旧夹具的“同时扣命”仅是历史对照，可在 b8b2f7d 查看。按主线预告准备 1.0.1 源稿和 tests/SeatCheck.java。未得到新核心正向结果前不产出正式候选。

- 单人和多人新增反例先运行 node tests/check.mjs 退出 1，经典余命 2 不符合 3。离线模型调整失误分类后复测通过，覆盖同格重复、零分、连续失败后重跳、全灭和超时。
- 沿用上文临时打包方法，rc.53 的 SeatCheck 第四参数 reject。临时 ZIP fcae9e60556556aa08cd21826107dc955e80d1c4887f7ca07b06c664874c7a61 被拒绝并保留十包。尚待新核心验证高速落蓝与越界、有效重跳、超时与异常样本分离、命数、回滚和双端。

## 1.0.1 candidate-01 · rc.54 预览核心

- 核心提交 0a0b2454a650dbf25d1f2a120d7fbed0fe3fc0a0，preview54.jar SHA-256 B4FAC1F335A6EF7E6F0D85A69E0C2725E65007BF493A34F065DE9E9314A0C487。包 releases/1.0.1/candidate-01/dropzone.zip 的 SHA-256 为 fcae9e60556556aa08cd21826107dc955e80d1c4887f7ca07b06c664874c7a61。与前述临时 ZIP 字节一致，已用实际核心通过正向复核。
- 在包目录用 Java 25 运行下列 PowerShell 命令。$out 为新建的测试输出目录，$jar 为上述核心，$gson 为 Gson 2.13.2，$dist 为原 rc.53 交付目录。早期 verify.ps1 仅适用于 1.0.0。

```powershell
$zip='releases/1.0.1/candidate-01/dropzone.zip'
$test='io.github.jiaotianjian67.smallgame.SeatCheck'
javac -cp "$jar;$gson" -d $out tests/PackCheck.java tests/SeatCheck.java
java -ea -cp "$jar;$gson;$out" $test $out $zip $dist
java -ea -cp "$dist/smallgame-0.1.0-rc.53.jar;$gson;$out" $test $out $zip $dist reject
node tests/check.mjs
```

- 使用实际 Packs/Game、合成 Foot 和内存 Effects，三模式共 48 局耗尽，192 次整房换边，144 组按席配色、踩封格及出界，3 组同格争抢、3 组零分，均通过。高速穿面按格处理，一命模式保命后仍能再次命中。TIMEOUT 与 MISSED 保留原扣命规则。十包热更、损坏保留、恢复旧件和 rc.53 拒载通过。
- 仅离线，未部署。待主线验证正式核心、原版和增强端的实际跳跃、换边连点、延迟、色块同步、落点扣分、回台、重连、战报及清场。

## 1.0.1 candidate-01 · rc.54 最终联调构建

- 核心 4b509f3dc7c00170ce64ecd2ea309dc49a9f97bf，smallgame-0.1.0-rc.54.jar SHA-256 7D1BEFA322F7CE665CA7E2826923B3FDDECA57CE247B547D547B2679AFCC9655。交付目录与 6f74263 候选的 dropzone.zip 摘要均为 fcae9e60556556aa08cd21826107dc955e80d1c4887f7ca07b06c664874c7a61。
- 沿用上节命令，改用该 JAR 和空输出目录，保留 rc.53 十包对照。SeatCheck 离线通过三模式 48 局耗尽、192 次换边、144 组按席配色及扣分保命、同格并列、零分下限、高速穿面、异常失误和超时。十包升级、损坏保留、回退和旧核心拒载通过。check.mjs 独立模拟通过 48 局及边界断言。
- 本轮未连服。高延迟起跳闪回、换边连点、双端实际封格与回台待主线实机核验。

## #174 / #175 混合落点改动前对照

- 仅离线。沿用 1.0.1 原包和 rc.53 十包对照，0.1.0-rc.54 与 0.2.0-rc.5（982a948，JAR B2238DBBC46B9CEA43764307D05A90AEE0C927D991B57BB3064F0CF4B5026D30）分别按上节命令执行 SeatCheck，均退出 0。三模式先封 (0,0)，再落 (1.1,0.5)，中心在蓝格但积分 1→0，第二格未封，旧行为已复现。
- 使用相同 $jar 和 $out 执行以下命令。前两条退出 0，两版核心均验证 1800 tick 截止，三人全零、独胜、两人并列且第三人落败、三人同分。末条是新需求的失败断言，在 0.2.0-rc.5 退出 1，格线中心 (1,0.5) 预期命中格 1，实际 CLOSED。待 #175 接入后以新策略重跑，旧包仍须通过原判定。

~~~powershell
javac -cp $jar -d $out tests/MixedCheck.java
java -ea -cp "$jar;$out" io.github.jiaotianjian67.smallgame.MixedCheck
java -ea -cp "$jar;$out" io.github.jiaotianjian67.smallgame.MixedCheck expect-mixed
~~~

## 1.0.2 candidate-01 · #174 #175 #177

- SHA-256 6d23d925fd7763bce8995497a97d570bf2ad554cbafa22c333da30a1ed751ce7。四份 JSON 逐项与源文件核对通过。基线为主线 0.2.0-rc.6 预览 87d23ead7758d7661f4ae89f08f40c5fdf076019，JAR SHA-256 EF3F358D0D2B6621D932A4959F432CD21AFA3ABECC2697BD56E6A41C1AC44405。未升级平台、未部署。
- 先验反例。node tests/mixed.mjs 退出 1，中心落蓝压到封格返回失败。模型修复后 node tests/check.mjs 退出 1，旧断言把 x=11 脚边压蓝误作出界，已区分 x=11 重跳和 x=11.3 全出界。增加虚拟血量断言时旧模型无 health 退出 1，接入后两套模拟退出 0。首次编译 PoolCheck 退出 1，修正 Api.Pack 限定名，重新编译通过。
- Java 25，从包目录执行。$out 是新建的空目录，$jar 是上述预览 JAR，$gson 指向 Gson，$old 指向含 1.0.1 原件的 0.2.0-rc.5 目录。更早的 SeatCheck 用 1.0.1 candidate-01 与原 0.1.0-rc.53 十包，仍通过。历史 1.0.1 模拟源码见 7167e0b。

~~~powershell
$zip='releases/1.0.2/candidate-01/dropzone.zip'
$pkg='io.github.jiaotianjian67.smallgame'
javac -cp "$jar;$gson" -d $out tests/PackCheck.java tests/SeatCheck.java tests/MixedCheck.java tests/PoolCheck.java
java -ea -cp "$jar;$gson;$out" "$pkg.PoolCheck" $out $zip $old
java -ea -cp "$old/smallgame-0.2.0-rc.5.jar;$gson;$out" "$pkg.PoolCheck" $out $zip $old reject
node tests/check.mjs
node tests/mixed.mjs
~~~

实际 Packs/Game 离线，合成 Foot、内存 Effects。三模式 1–16 人 48 局耗尽、192 次整房换边、同刻先判混合重跳再封格、压边与格线、超时只扣分、截止刻四档并列和独胜、旧十包升级与回退均通过。rc.5 拒绝新包并保留原十包。预览 #175 单接口夹具仅作过渡，不交付。

一命模式验证 20→18→0，踩封格与出界交替扣血，余血不同同分并列，截止刻高分死亡者被排除，同刻全灭无冠军，仅剩一人仍继续到 1800 tick。未测正式核心、真人操作、延迟闪回、双端血量和结算显示、真实背包与生命保护、重连及清场，待主线安排。

## 1.1.0 · #189 #190 覆盖模式

- 改动前 node tests/cover.mjs 退出 1，未注册 cover。CoverCheck 使用 0.2.0-rc.7 与 1.0.2 原件检查第四模式，退出 1，只有三个模式。rc.7 的 PoolCheck 回归 1.0.2 通过。
- 独立模拟 node tests/check.mjs、node tests/mixed.mjs、node tests/cover.mjs 均退出 0。覆盖模式 1–16 席共 14400 批 122400 次落点，另验反复落自己格、同时互抢、空格与有主格等距、超时出界、池满继续、截止刻 61 比 60 反超、同分并列。模拟没有真实网络和世界写入。
- 复验使用 Java 25。$old 为主工程 dist/0.2.0-rc.7 十包目录，$jar 为待验证核心，$out 是新空目录，$zip 为待测 dropzone.zip，$gson 为 Gson 依赖。

~~~powershell
javac -encoding UTF-8 -cp "$jar;$gson" -d $out tests/PackCheck.java tests/SeatCheck.java tests/MixedCheck.java tests/PoolCheck.java tests/CoverCheck.java
java -ea -cp "$old/smallgame-0.2.0-rc.7.jar;$gson;$out" io.github.jiaotianjian67.smallgame.CoverCheck $out $zip $old reject
java -ea -cp "$jar;$gson;$out" io.github.jiaotianjian67.smallgame.CoverCheck $out $zip $old
~~~

候选 candidate-01 SHA-256 cbd061ca1ecef802b25c2fad32987a48c066709221394097860cc0353de4625a，仅四份 JSON，逐项核对源文件通过。0.2.0-dev.9 独立核心 f6370437f273aa0393b6af3c6c59c7e0c30b43aa，JAR SHA-256 D89A5CF53BDBAEA2C1D5AC489469F203DD3EE8421B6EDC68925788AB0A72E20F。

- 实际 Packs/Game 离线，合成 Foot、内存 Effects。CoverCheck 退出 0。覆盖 1–16 席 14400 批，逐格校验可见颜色、积分及持有格总数，另验夺回、重复占领、同时互抢、最近与等距、超时和出界不扣、满池截止刻反超、并列。新包前三模式 48 局耗尽、192 次整房换边及一命淘汰检查通过。
- 十包加载、升级和恢复 1.0.2 通过。旧包原件 6d23d925…e7 在 dev.9 重跑 PoolCheck 通过，rc.7 拒载新包保留旧十包。开发核未部署。正式核心、原版和增强端实际改色、重连、延迟、战报、清场待主线协调。

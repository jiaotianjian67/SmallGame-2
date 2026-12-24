# 0.1 集成契约

Java 25，同包 io.github.jiaotianjian67.smallgame，公共记录见 Api.java。所有时间均为 long 服务器 tick，0 表示无。物品与方块为 minecraft: 前缀 ID，空气 minecraft:air。页面 lobby/detail/room/hud/result/confirm。View.key 为不透明操作令牌，绑定页面和有效意图，变更数据不必变令牌。动作是服务端发出的短字符串。比赛区域中心地板格为相对 (0,0,0)，向下叠层，玩家脚底站立 y=1，x/z 按格向下取整，中心格中心 0.5。size 为奇数边长 9..25，layers 1..16，spacing 4..6。

## 包与纯运行时

Packs(Path root)，Map<String,Pack> all()，String reload()，String edit(String id,String op,String args)，edit 操作 set/validate/save/reload/discard，set 参数是点路径 + 空格 + JSON 值。根目录下 packs/*.zip。Game(Pack pack,List<UUID> players,long start,long seed)，Board board()，void tick(long now, Map<UUID,Foot> feet, Effects effects)，void quit(UUID id,long now)，boolean alive(UUID id)，boolean done()，UUID winner() 可空，long deadline()，long score(UUID id) 存活 tick，List<Field> fields(UUID id) 含目标人数等，String title()，List<Button> buttons() 供 HUD，其他页面由集成人实现。所有类方法 public。开局前 board 已生成。每 tick 全员退出处理后再 tick 判胜。

## 世界与玩家

Arenas(MinecraftServer server, Path root)，String init()，String bind(Set<String> ids) 保留既有映射，不够时不分配，boolean available(String id)，String enter(ServerPlayer player,String game,int slot) 成功返回空串，失败返回中文原因。slot 1..4。void start(String game,int slot,Board board,List<ServerPlayer> players)，Effects effects(String game,int slot)，Foot foot(ServerPlayer player,String game,int slot)，void bench(ServerPlayer player,String game,int slot) 传回准备区，void restore(ServerPlayer player)，void clear(String game,int slot)，void tick()。void disconnect(ServerPlayer player) 恢复离线玩家，下次登录调用 restore。异常抛出用于上层隔离。初始化前可以浏览。

## 增强网络

Wire.register() 在 common 初始化调用，Wire.enhanced(ServerPlayer)，Wire.show(ServerPlayer,View)，Wire.clear(ServerPlayer)，Wire.disconnect(ServerPlayer)，String Wire.stats() 均 static。回调 SmallGame.intent(ServerPlayer,String key,String action)，SmallGame.refresh(ServerPlayer) 用于协商成功或需要重发，SmallGame.closed(ServerPlayer,String key) 表示 Esc。增强客户端入口 ClientMod。客户端不发任意命令。

## rc.4 接入顺序

Board 追加 radius、outerMargin，旧构造器保留。Effects.sound(Pos,String) 为默认方法。建场轮询 Arenas.buildStep(game,slot,board,budget)，成功后传同一个 Board 给 start，再执行 Game.rebase(now) 并设置 Room.start。每 tick 在 Game.tick 后调用 Room.grantItems(now)，用 nextGrant(id)、grantNotice(id,now) 同步显示。清场调用 clearStep(game,slot,budget) 直到成功，预算最少 2。停服使用 clear。

## rc.5 回合接入

Room.begin 将锁定的 Mode 传给 Game，旧四参数 Game 构造器沿用第一个模式。Stage(from,safeCells) 列表只读。Game.choose 以内部成功轮数选模板，按模式决定目标格数量，写入成功后发布。Mode.grants 只判定轮次，实际授予继续由 Room.grantItems 执行。

# 房间生命周期

[03 小游戏运行与管理](INDEX.md) · 实施状态见 [交接](../../HANDOFF.md)

空房 → 首座锁定修订 → Waiting → Starting → Playing → Results → Restore → 空房。人数不足或取消准备返回 Waiting。准备倒计时结束时复核成员和场地。每局独立 matchId、成员、规则阶段、变量、计时队列和写集。空房也要释放锁。

异常直接 Restore，失败进入 Quarantine。先禁止新动作，取消任务和界面，再恢复玩家和场地。定时任务仅存于本局 Game，销毁实例后一并失效。matchId 用于日志和幂等复核。结算仅从 Playing 成功转换一次。新目录不能改写旧局语义。

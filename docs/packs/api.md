# 能力、命令与权限

[模块索引](INDEX.md) · [交互示例](examples.md)

服务端在 Schema 中定义格式 1、core:1 和[按需声明的附加能力](format.md)。Packs 只接受白名单声明，由 Game 解释。角色、原版回退和检查流程见 [平台](../server/management.md)。新增能力需要扩展解析、参数和执行预算校验、执行器及回归测试，不允许 ZIP 直接调用世界或网络对象。

- Packs(root).reload() 读取 root/packs 下的独立 ZIP。all() 返回最近一次发布的只读目录。房间持有本房 Pack，规则实例使用独立数据副本。
- /sg game 别名 打开详情，/sg join 游戏ID:房号 选择房间。动态别名占用独立参数空间。路由表统一生成 /sg help 和服务器 Markdown，每次发布刷新在线补全。
- 管理员使用 /sg edit 游戏ID set 路径 JSON值 修改共享的内存草稿。路径从 manifest、arena、rules、views 开始，以点分隔，数组下标从 0 开始。只替换已有字段或完整列表，不支持改 ID。多名管理员应协调编辑同一个草稿。
- validate 校验完整修订与当前目录。save 校验后备份原 ZIP 为 .zip.bak，原子替换并发布。reload 从磁盘重新载入整个目录，不会自动丢弃草稿。外部修改后若摘要不匹配，应先 discard 丢弃旧草稿再重新编辑。
- 未保存的草稿重启后失效。每次保存只保留上一份 .bak，长期回退另行归档。

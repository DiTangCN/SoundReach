# SoundReach

面向 **Minecraft Java 26.1.2 / Fabric** 的服务端音符盒、唱片机声音事件发送范围控制。纯数据包无法改变服务端给谁发声音包，也无法给客户端补充衰减参数，所以本项目交付的是 **服务端必须安装的 Fabric 模组 + 可选的配套客户端模组**（同一个 JAR）。

> 状态：开发版 0.1.0-dev。API 与指令可能在稳定版前调整。

## 它做什么

- 服务端在音符盒发声、唱片机开始/停止事件发生时，查询声源方块所在位置命中的区域。
- 只筛选**该事件的原版声音包/方块事件包**发给哪些玩家；不改原版包的字段，也不改变原版客户端自然听距。未配置或事件不命中区域时走原版逻辑。
- 配套客户端向服务端握手，只对收到的授权事件应用区域的 `audibleRadius` 线性衰减与 `volume` 倍率。滑杆即时刷新也保留该增益。
- 区域、维度和优先级保存在世界数据中，重启与资源重载不会丢失区域定义；临时声学参数不落盘。

原版基线来自 26.1.2 官方 JAR 字节码：音符盒服务端按 `volume 3.0 × 16 = 48` 格广播；唱片机事件包固定按 **64** 格广播，不是 48。服务端筛选采用三维欧氏距离，边界是严格的 `distance < 半径`。音符盒广播以玩家位置计算距离；唱片机事件包以方块整数坐标 `pos.x/y/z` 为广播中心（客户端实际从方块中心播音）。普通音符盒原版自然听距为 48；自定义头颅音效若带独立固定声程，`keep-original` 保留该真实自然声程。

## 两端的实际听感

设区域对某种声音配置了 `sendRadius=R`、`audibleRadius=A`、`volume=V`：

| 客户端 | 是否收到 | 听到的音量与范围 |
| --- | --- | --- |
| 未安装客户端模组（原版可正常进入） | 仅当 `d < L`，其中 `keep-original` 时 `L=max(R, B)`，`follow-range` 时 `L=R` | 包保持原版，所以仍在原版自然听距 `B`（音符盒 48、唱片机 64）内按原版衰减；超出 `B` 即使收到也听不见 |
| 已握手并确认同一协议版本的配套客户端 | 仅当 `d < R` | 增益 = 原版基础增益 × `V` × `max(0, 1 - d/A)`；`d >= A`、`V=0` 或 `A=0` 时不启动该实例；超出 `R` 连包也不发 |

- `R > B` 扩容：例 `R=160, A=160, V=1`。48/64 格内的原版客户端保持各自原版表现；配套客户端在 160 格内全部按 160 线性衰减。扩容时两种模式给原版客户端的收包上限都是 `R`。
- `R < B` 缩容，**每个区域、每种声音分别显式选择**：
  - `keep-original`：原版客户端仍在原自然范围 `B` 内收包并保持原版；配套客户端只到 `R` 收包，并在 `A` 处衰减到零。例如音符盒 `R=24, A=24, V=1, keep-original`：原版客户端 48 格内保持原版，配套客户端从 24 格起无声。
  - `follow-range`：原版客户端也只收到 `d<R` 的包，因此从 `R` 起无声；配套客户端也只在 `d<R` 内播放，并在 `A` 处线性衰减到零。例 `R=24, A=24, V=1, follow-range`：两类客户端都从 24 格起无声。
- 没有“原版客户端静默缩小”的默认值：`enable` 必须写 `keep-original` 或 `follow-range`，否则指令不完整。
- `V` 是服务端下发的额外倍率，叠加在客户端原版基础增益（音量选项、类别音量、主音量等原版分项之后）上，不是把原版基础增益替换成 `V`。范围：R、A 为 0..1024 的整数且 `A<=R`；V 为 0..4 的有限数。原版客户端不受 `V` 影响。
- 唱片机的原版基础增益已经含其资源定义的音量（原版为 4，经原版计算方法钳制在类别增益内）；配套客户端只额外乘 `V` 和自定义线性衰减，不另加一次固定的 4。

说明：服务端筛选用玩家位置，客户端 OpenAL 实际按收听者位置与实例距离衰减，因此二者在玩家移动时可能有一个身位的正常差异；本模组不改变客户端原版的非空间化/相对坐标等处理。只处理音符盒的原版 `playSeededSound` 路径和唱片机的原版 1010/1011 事件路径。`/playsound`、其他方块、其他模组自行发送的声音不在范围内；资源包替换唱片曲目仍然工作，但玩法或数据包中不经过这两条路径的自定义发声不受控。

## 安装与构建

要求：服务端与需要远听/自定义衰减的客户端都使用 Minecraft 26.1.2、Java 25、Fabric Loader >=0.19.3；两者都安装 Fabric API。最终 Linux 服务器使用的 Loader 0.19.3 满足要求；没有要求必须升级到更新 Loader。

```bash
# 在项目目录；首次需要网络下载 Gradle/Minecraft 依赖
./gradlew build
# 可分发 JAR: build/libs/soundreach-0.1.0-dev.jar
```

- 服务端：把可分发 JAR 与 Fabric API 放进服务端/客户端的 `mods`。只装服务端的玩家是原版客户端，同样能进服；只装客户端不会生效。两端都装时客户端在进入游戏后自动发送版本握手。
- 当前是可本地构建的开发版，尚未发布到 Modrinth/CurseForge。Linux 端把同一个 JAR 放入 `mods` 并确保安装匹配的 Fabric API，不需要修改服务端核心 JAR；若由运维人员部署，可先在测试存档验证听感再切换正式存档。
- 构建 JAR 同时含服务端与可选客户端入口，服务端无需安装客户端独有依赖之外的组件。Fabric API 聚合 JAR 已包含本模组声明的联网、生命周期、命令、资源加载模块；若自行裁剪 Fabric API，请保留这些模块。
- 每次修改存档配置前建议备份世界。删除本模组的 JAR 后，原版不知道这些配置，所有声音回到原版全范围广播；存档里的区域文件可保留，以便重新安装。

## 指令

根权限为原版 gamemaster 级别（权限等级 2）。指令既有聊天反馈也可作为服务器控制台指令。ID 为 1..32 个小写字母、数字、`_.-`；`create/remove/list/info` 是保留字。

```mcfunction
/soundreach region create <id>
/soundreach region remove <id>
/soundreach region list
/soundreach region info <id>
/soundreach region <id> bounds <from> <to>
/soundreach region <id> priority <value>
/soundreach region <id> notes enable <sendRadius> <audibleRadius> <volume> <keep-original|follow-range>
/soundreach region <id> notes radius <value>
/soundreach region <id> notes audible <value>
/soundreach region <id> notes volume <value>
/soundreach region <id> notes vanilla-mode <keep-original|follow-range>
/soundreach region <id> notes disable
# jukebox 子命令与 notes 完全同形：
/soundreach region <id> jukebox enable <sendRadius> <audibleRadius> <volume> <keep-original|follow-range>
/soundreach region <id> jukebox radius <value>
/soundreach region <id> jukebox audible <value>
/soundreach region <id> jukebox volume <value>
/soundreach region <id> jukebox vanilla-mode <keep-original|follow-range>
/soundreach region <id> jukebox disable
```

### 示例

```mcfunction
# 以管理员执行指令的位置所在维度创建一个区域，边界为包含端点的方块坐标
/soundreach region create plaza
/soundreach region plaza bounds -128 60 -128 128 100 128
/soundreach region plaza notes enable 160 160 1.0 keep-original
/soundreach region plaza jukebox enable 160 160 1.0 follow-range
/soundreach region info plaza

# 一个只缩小音符盒配套客户端范围的区域；原版客户端保持原版
/soundreach region create quiet
/soundreach region quiet bounds ~ ~ ~ ~16 ~ ~
/soundreach region quiet notes enable 24 24 1.0 keep-original

# 另一个让两类客户端都在 24 格起无声的区域
/soundreach region create quieter
/soundreach region quieter bounds 300 60 300 320 80 320
/soundreach region quieter notes enable 24 24 1.0 follow-range

# 运行时微调走 SendCommandFeedback 反馈；省略末项表示在当前已有策略上单改
/soundreach region quiet notes radius 32
/soundreach region quiet notes audible 20
/soundreach region quiet notes volume 0.75
/soundreach region quiet notes vanilla-mode follow-range
/soundreach region quiet notes disable
/soundreach region quieter jukebox disable
/soundreach region quieter priority 10
/soundreach region quieter remove
```

`bounds` 的两个坐标可以是玩家上下文中带相对坐标的方块坐标，自动归一化最小/最大角；方块坐标闭区间，覆盖声源方块整数坐标。`create` 时记录当前执行维度的 id（例如 `minecraft:overworld`），其他维度需重建相应区域。创建后区域默认未设置边界、两种策略均关闭，直到指定 `bounds` 并 `enable`。

`priority` 为 0..1000000；同一维度、同一声音种类被多个有边界的区域同时覆盖时，取优先级最高者，平手取 ID 字典序最小者。`notes` 与 `jukebox` 分开匹配，可以只配置其一。`disable` 只清除该声音的自定义策略，使其回退原版（可能命中更低优先级的已启用区域）。`radius` 调小时会把该声音的 `audibleRadius` 一并压到不超过新的发送半径；若想保留原来的可听距离，需要再调大 `audible`，但它始终不得超过 `sendRadius`。例如 `sendRadius=160, audibleRadius=160` 时执行 `radius 20` 得 `20/20`；`radius 160` 后 `audible` 仍为 20，再显式 `audible 160` 才恢复。非法修改（例如 `audible > send`、超出范围、未知区域）整体拒绝且不产生部分更新。运行时修改在下一个声音事件生效；已开始循环播放的唱片只会在下一次开始/停止/重载路由时按新规则处理，不会在编辑指令时强行截断其他玩家的音乐。

服务端不会给未完成握手的客户端下发私有策略包；协议版本不一致或畸形参数会被忽略并回退客户端原有播放行为。策略只在每事件独立的包中附带，不依赖客户端全局修改某个坐标半径。临时参数有过期时间和容量上限，断开、资源重载、客户端停止时清空等待表；服务端停止/启动时清空周期状态及握手表。玩家离开后重进需重新握手。

## 数据与开发

- 区域数据：世界主存档的 `soundreach:regions` SavedData，编码为带 `schemaVersion=1` 的 JSON。坏存档不会被悄悄覆盖：日志报错并整体禁用自定义路由回退原版，直到管理员明确修改配置或修复文件；修改前请保留备份。
- 核心纯逻辑位于 `src/main/java/org/soundreach/core`（策略校验、区域匹配、JSON 编解码）；平台集成分在 `persist`、`server`、`command`、`net`、`mixin`。配套客户端在 `src/client/java`。客户端与服务端共享同一个协议版本号 1。
- 单元测试：`./gradlew test`。开发用服务端：`./gradlew runServer`（首次需接受测试目录的 EULA，不要将 run 目录提交到仓库）。
- 本地验收（0.1.0-dev）：`clean test build` 成功，核心逻辑 8 项测试通过；开发服务端实际加载两个服务端 Mixin，指令创建/修改/保存并在重启后读回配置成功；红石激活区域内外音符盒、物品写入区域内外唱片机均正常执行且日志无异常。开发客户端也已完成一次启动烟测：首次运行发现并修正了 `SoundEngineMixin` 的两个目标描述符拼写错误，重跑后客户端成功完成 Mixin 变换、初始化 OpenAL 并进入 `Sound engine started`，没有再出现本模组的变换异常（日志中的离线开发账号 Realms/认证错误与模组无关）。尚未完成的验证：未让客户端实际入服并触发受控声音，因此未做真实听感、网络抓包或两名玩家边界测试，也未量化配套客户端 OpenAL 输出，尚未在最终 Linux 主机实测；上线前请按实际客户端/服务器环境验收。
- 协议兼容只承诺本版本声明的 26.1.2；游戏更新后需重新核对目标方法签名、事件路径与衰减实现，不能假定二进制兼容。
- 开源前应确认依赖许可与目标 Minecraft 版本；本仓库没有带入 Mojang 的游戏 JAR、服务器 JAR 或任何账号/服务器凭据。`run/`、`build/`、`.gradle/` 已在忽略列表中。
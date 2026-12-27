# SoundReach 技术设计

本文说明 0.3.0-dev 为什么这样做、改在哪里、如何验证。安装、指令和玩法请看 [README](../README.md)。目标是 Minecraft Java 26.1.2、Fabric Loader 0.19.3+、Java 25。不是跨版本 API 承诺；游戏更新后必须用新版本字节码重新核对。

## 1. 为什么不能只做数据包

服务端决定把声音包发给谁，客户端决定收到后怎样衰减。数据包能改战利品表、配方、音符盒乐器等游戏内容，却不能替换 `ServerLevel.playSeededSound` 或 `ServerLevel.levelEvent` 的广播算法，也不能向未安装模组的客户端解释一套新的发送半径。因此本项目是服务端必须安装、客户端可选安装的 Fabric 模组；同一个 JAR 在两端均可加载。

原版基线直接取自官方 26.1.2 客户端 JAR 的服务端类字节码（用 Java 25 `javap -c -p` 核对）：

| 声音 | 原版服务端路径 | 发送范围与条件 |
| --- | --- | --- |
| 音符盒 | `NoteBlock.triggerEvent` → `Level.playSeededSound` → `ServerLevel.playSeededSound`：取 `SoundEvent.getRange(volume)`，构造 `ClientboundSoundPacket` | 普通音符盒 `volume=3`，`getRange(3)=3×16=48`；遍历玩家，三维直线距离严格 `d < range` 才发。声音位置为方块中心；广播以该位置计算。 |
| 唱片机起播/停止 | `JukeboxSongPlayer.play/stop` → `LevelAccessor.levelEvent(..., 1010/1011, pos, data)` → `ServerLevel.levelEvent` → `PlayerList.broadcast` | 事件包固定半径 **64**，与音符盒的 48 不同，也不读取上面的 SoundEvent 范围；三维直线距离严格 `d < 64`。广播以 `pos` 的整数坐标为原点。 |

`ServerLevel.levelEvent` 的 1010/1011 包还会被很多其他方块事件使用，所以服务端只在 `JukeboxSongPlayer` 的两个调用点重定向，不能拦截全部 `LevelEventPacket`。音符盒自定义头颅可以产生自己的固定声程；服务端用解析后的 `SoundEvent.getRange(volume)` 计算原版收件人上限，而不是一律写死 48。

## 2. 策略与区域

- 一个区域属于创建时的维度，边界 `Bounds` 是含端点的方块整数坐标盒。按声源方块坐标查区域，与玩家所在位置无关。
- 同一维度、同一声音种类命中多个区域时取 `priority` 最大者，平手取 ID 字典序最小者。音符盒和唱片机是独立的 `SoundKind`。`disable` 删除该种类在该区域的策略，于是可以回落到较低优先级区域，而不是全局关闭。
- 每种声音的策略是 `Policy(sendRadius=R, audibleRadius=A, volume=V, vanillaMode=M)`。`R ∈ [0,1024]`，`A ∈ [0,R]`，`V` 是有限数且 `0..4`。`enable` 必须显式写模式。记录不可变，`radius N` 通过 `withRadius(N)` 同时写 R=A=N，因此缩圈后扩回会恢复整个空间包络；`audible N` 仅写 A（≤R），其余单字段修改保留旧值。非法更新整体拒绝。
- `RegionSavedData` 把配置放在主世界数据存储的 `soundreach:regions`，独立于事件所在维度。JSON `schemaVersion=1`；只保存区域定义，不保存临时策略包或活跃播放表。解析错误会记录并整体禁用自定义路由，不覆盖坏文件。
- `core` 包的纯 Java 逻辑不依赖 Minecraft 类，可直接 JUnit：`Policy`、`Bounds`、`RegionConfig`、`RegionJson`、`JukeboxReconcile` 等。

### 2.1 发送资格

设普通原版自然声程为 B（普通音符盒 48，唱片机 64，自定义音符盒用实际解析值），玩家到事件广播原点的距离为 d：

| 收件人 | 条件 |
| --- | --- |
| 配套客户端 | 仅 `d < R`，两种模式相同。 |
| 未握手/原版客户端，`keep-original` | `d < max(R,B)`。扩大时按 R 发，缩小时不扣原版原有收件人。 |
| 未握手/原版客户端，`follow-range` | `d < R`。 |

原版客户端收到的是用原版构造器重新创建的同一个原版包，字段不变；原版衰减与混音不被改动。配套客户端握手见第 5 节，只有成功握手的连接才会收到私有载荷。

## 3. 服务端实现

| 位置 | 作用 |
| --- | --- |
| `mixin/NoteBlockMixin` | 重定向 `NoteBlock.triggerEvent` 中的 `Level.playSeededSound(Entity,double,double,double,Holder,SoundSource,float,float,long)`；仅服务端转交 `SoundDispatch.playNote`，客户端侧保留原调用。 |
| `mixin/JukeboxSongPlayerMixin` | 重定向 `JukeboxSongPlayer.play` 的 `LevelAccessor.levelEvent(Entity,int,BlockPos,int)` 和 `stop` 的 `levelEvent(int,BlockPos,int)`。 |
| `server/SoundDispatch` | 纯服务端线程：区域解析、构造原版包、筛选收件人、握手对象判断、活跃唱片记录和实时对账。 |
| `persist/RegionService`、`RegionSavedData` | 存档读写。`RegionService.update` 在验证和标记保存成功后才调用 `SoundDispatch.onRegionsChanged`，因此失败指令不会改动任何活跃声音。 |
| `command/RegionCommands` | Brigadier 指令，权限等级 2（gamemaster），所有修改经 `RegionService.update`。 |
| `net/HelloPayload`、`CompanionRegistry` | v2 握手与按连接实例记录的伴侣集合；断开移除，启动/停止清空。 |

音符盒每次发声都查询策略：命中则服务端按资格发送原版 `ClientboundSoundPacket`，不再调用原版广播；未命中直接走原版。对已握手的收件人先发一个以随机 seed 为键的 START 载荷，再发声音包。客户端随后创建的服务端声音实例取走该策略并标记，`SoundEngine.play` 返回 STARTED 后在真实声道上显式设增益和 A；原版客户端不接收 START。音符盒没有实时更新槽，所以指令修改对下一次发声生效，不追溯已发出的声音。

## 4. 唱片机为何要改动实例，而不只是改发包

原版客户端 `LevelEventHandler` 收到 1010 后，用 `SimpleSoundInstance.forJukeboxSong(sound, center)` 新建循环声音并 `SoundManager.play`；收到 1011 才停止并移除。`SoundEngine.play(instance)` 在开播时执行：

- 衰减半径 `f6 = max(instance.getVolume(),1) × sound.getAttenuationDistance()`；
- 初始增益 `f8 = calculateVolume(instance.volume, source)`，其中包括原版音量/类别/主增益处理；
- 把 `setVolume(f8)`、`linearAttenuation(f6)`（或非空间化时的 `disableAttenuation`）排入该通道的初始化任务。

所以只把原来那份 1010 再发一次没有用：客户端不会替换正在播放的实例，而且重复起播会从头开始。旧版只在 START 附带参数，通道半径和增益随即被固定；播放中再改指令没有任何代码去改活跃实例。这就是唱片机“调了没用”的实现层原因，不是音量公式或某个固定数值的问题。

v2 把“开始一个新声音”和“修改正在播放的实例”分开。`SoundDispatch` 用 `PLAYING_JUKEBOXES: dimension → BlockPos → Playback` 记录由本模组路由过的本次播放，保存原版 `songId` 与原策略；`Playback.recipients: UUID → Receipt`。`Receipt` 绑定实际 `ServerGamePacketListenerImpl`、`applied`（当前附加到此声道的策略，原版为 null）和 `active`（原版客户端当前是否仍持有有效本地声道；被静音保活的配套客户端仍为 true）。它只存在内存；正常停止时清除，服务器生命周期清空，离开或重连的旧连接由后续对账剔除。

### 4.1 起播、停止和调整

1. 起播按上表筛选。对配套收件人发送私有 START（键为 `pos.asLong()`），再给所有选中的收件人发送原版 1010。原版收件人的 `applied` 永远为 null。重复 1010 替换旧实例时，只给被旧记录选中、现在不在新集合且仍是同一连接的玩家补发原版 1011，避免旧循环残留。
2. 每次成功编辑指令后，服务端重新解析所有活跃唱片所在方块的目标策略。与播放开始时/上次对账的策略相等就跳过；不同才让 `JukeboxReconcile.decide` 为每个收件人决定动作。区域边界、优先级、删除、`disable` 都自然改变解析结果，不需要另写指令分支。
3. 有记录的正常 `stop` 给仍在线且为同一连接的旧收件人发原版 1011，然后移除记录；不要求玩家此时仍在范围内。无记录才回退原版 `levelEvent` 广播，保持兼容。停止后不保留幽灵策略。

| 对账动作 | 条件（概念） | 服务端行为 |
| --- | --- | --- |
| KEEP | 当前状态已经符合新目标，无需发包 | 不发包；例如配套客户端的 `applied` 已等于新目标，或原版客户端仍有声道且新目标仍允许它。 |
| ATTACH | 配套客户端，`target != null`，且 `applied != target`；**不看距离是否已超过新 R** | 发私有 UPDATE，`applied=target`，保留同一声道。客户端把该声道更新为 `setVolume(G₀×V)`、`linearAttenuation(A)`（V=0 或 A=0 用明确静音规则）。缩圈后因 A≤R 而在远处为零，但声道及播放进度继续存在。 |
| RESTORE | 配套客户端，`target == null`、`d<64`，且曾附加策略 `applied != null` | 发私有 RESTORE，`applied=null`，保留同一声道，恢复未经倍率的基础增益与原版衰减半径。从未附加策略的配套播放为 KEEP。 |
| HALT | **仅原版收件人**，有自定义目标但不允许它（`!allowsOriginalPacket(d,64)`），且 `active=true` | 发原版 1011 停掉其本地声道，`active=false`，**保留 Receipt** 供以后重入；重复对账见它已停则 KEEP，不反复发停止。 |
| RESTART | **仅原版收件人**，`active=false`，且新目标现在允许它；目标可为自定义策略或切回无策略 `target==null` | 给同一连接发原版 1010，数据为记录的同一个 `songId`，`active=true`。客户端原生从曲目开头重建播放；配套客户端不走此分支。 |
| STOP | 距离非法；或配套客户端 `target==null` 且 `d≥64`；或防御性发现仅原版连接仍带非 null `applied` | 给仍在线的同连接发原版 1011，并从记录移除。离线/重连/换维度的旧收件由对账直接清理。普通缩圈不再对配套客户端返回 STOP。 |

正常读取开唱片/取出仍走第 3 项的播放结束路径：向本次播放所有仍在线的收件人发原版 1011 并清记录。未安装模组的客户端只经历原生“发/不发 1010、1011”和自身衰减，从不会被附加倍率或自定义半径。

因此对已收到起播并仍持有声道的**配套客户端**：缩 R 或 A 到其距离以内只是缩小线性衰减范围，听感为零但播放流未停；再次扩大时对同一收件记录与客户端播放槽发 UPDATE，从当前进度恢复。`follow-range` 缩小时收到 HALT 的是**原版收件人**；再次扩大并重新允许时发 RESTART，原版客户端从头重播同一曲目，不保留原版进度。`disable` 时配套客户端在 64 格内 RESTORE、64 格及更远 STOP；原版客户端的启用/禁用不会动其自然衰减，只在资格变化时 HALT 或重新 RESTART。

### 4.2 明确边界

- **从未收到 1010 的玩家不能从曲目中段加入。** 客户端没有该实例，也不会收到扩圈后的 UPDATE；新进入范围且原本无实例的玩家要等下一次起播。能恢复的是起播时已进入配套收件表、后来被策略减到零但声道仍存活的玩家；从无策略的原版播放中途启用较大区域时，原本已在64格内、持有原版声道的配套玩家可升级，64格以外原先没收件的仍不能中途加入。
- **原版 RESTART 是重播，不是 seek。** 只有曾收到起播、且在 HALT 后仍被记录的原版玩家才能重新收到同曲目 1010；它从曲目开头新建声道，而服务端原歌曲计时没有暂停，因此原版听到的进度可能与之后插入的新听众一致但与 HALT 前不连续。`keep-original` 在缩小后若 `d<max(R,64)` 仍允许原版声道，就不 HALT，也无须重播；超出其允许上限才 HALT。扩大不会拓宽原版客户端的原生听感。
- 发送资格在起播和每次指令对账时按当前玩家距离计算。玩家之后移动不会持续重发 1010/1011，配套客户端也不会因移动而被服务端移除声道；其线性衰减由 OpenAL 对活跃声源按实时距离连续计算，出界自然为零、回界可再次听见。移动后再执行配置修改，会对原版收件人按当时距离决定 HALT/RESTART，对配套收件人仍只更新策略。
- 对音符盒没有活跃实例 UPDATE；音量/范围修改下次发声生效。每次新建声道显式应用策略，不追溯一次性尾音。对未命中区域的声音，服务端完全走原版。
- 只接管上述两条原版路径。`/playsound`、命令生成音源、其他方块/实体、其他模组自制音效不受控。资源包可以照常替换曲目和声音定义。
- 服务端广播原点与 OpenAL 的声源/收听者坐标不是同一测量：唱片发送用方块整数角，客户端实际从中心播放；音符盒发送用播放位置，客户端衰减用实际 listener 与声源位置。临界一两格边界可能出现“收到了但刚好衰减为零”或“发件略早于硬件距离”的差异。听感以客户端实际混音为准，收件包范围以服务端计算为准。

## 5. 协议 v2

私有载荷用 Fabric Networking API 注册；协议版本常量 `HelloPayload.PROTOCOL_VERSION=2`。同一个 JAR 的客户端加入世界后发送 C2S `soundreach:hello(protocolVersion)`。服务端仅当版本等于 2 才把该连接的 `ServerGamePacketListenerImpl` 加入伴侣集合；不匹配或未握手只按原版收件人处理，不下发私有包。断开、服务器启停清空对应状态。只安装客户端而不安装服务端不会获得指令或路由能力。

S2C `soundreach:policy`（`PolicyPayload`）顺序：`protocolVersion:varint, action:varint, kind:varint, sendRadius:varint, audibleRadius:varint, volume:float, mode:varint, key:long`。

- `action`：0 START、1 UPDATE、2 RESTORE；`kind`：0 notes、1 jukebox；`mode`：0 keep-original、1 follow-range。
- START：音符盒以原版随机 `seed` 为键，在下一声音实例构造后取走；唱片以方块 `pos.asLong()` 为键，保留最多 10 秒等待原版 1010 创建实例。RESTORE 的数值字段为占位合法策略，客户端忽略它们并把倍率设为 null。
- UPDATE/RESTORE 只针对该键当前记录的真实唱片实例；校验协议、动作、种类、模式与全部策略范围。非法载荷被忽略。音符盒只接受合法 START；音符盒的普通播放实例没有实时修改通道。
- 连接断开、客户端停止、资源重载清理客户端临时表；服务端活跃记录不跨服务器重启。该协议是内部可选优化，不承诺旧开发版互通：0.1.0-dev（v1）只有 START，不能实时更新；0.2.0-dev 虽同为 v2，却缺少音符显式应用与缩圈保活/恢复修复。升级到 0.3.0-dev 时请同时替换服务端与配套客户端 JAR。

## 6. 配套客户端：怎样保持原版并实现可调的自然衰减

客户端类只在安装了模组的客户端加载，服务端不需要 OpenAL 类。`ClientJukeboxAudio` 以同一 `pos.asLong()` 槽位跟踪实际播放的唱片（连未配置策略的原版播放也跟踪），所有状态受同一锁保护，实例上的当前策略是 volatile。网络线程收到唱片的 START 时登记待开播槽；收到 UPDATE/RESTORE 时更新该槽和实例策略，并只在已有真实通道时把重算任务排到原版 `ChannelHandle.execute` 队列。绝不在网络线程直接操作 OpenAL。

- `SimpleSoundInstanceMixin.forJukeboxSong` 在 RETURN 标出实例、按中心坐标向下取整得到方块键并调用 `opened`，随后才交给原版播放。`SoundEngineMixin.play` 的 HEAD 读取当前策略供这一次原生初始化使用；RETURN 为 STARTED 时，用原版 `instanceToChannel` 取得真实句柄，唱片调用 `started`，目标音符调用 `startedNote`。此刻原版的首轮 setVolume/linearAttenuation 任务已在队列中，本模组排在其后应用最新策略，避免被初始化覆盖。只有返回 STARTED 且确实拿到句柄才应用；原版拒绝分配或未产生策略实例时不写声道。之后每条更新仍按队列顺序执行，`apply` 执行时才读取最新 volatile 值，所以连续多次调参由最后一条生效。
- `SimpleSoundInstanceMixin` 对普通声音构造读取当前线程的 `NOTE_HINT`，由 `ClientLevelMixin` 在调用 `playSound(..., long seed)` 前根据唱片服务端下发的 START 待处理表准备，再传给该实例的 `PolicyAccess`。音符是一次性的，不登记 `SLOTS`，也没有 UPDATE 路径；它在真实声道上应用一次。`SoundEngine.stop(SoundInstance)` 的 HEAD 通知关闭该实例槽；只删除仍引用同一实例的槽，防止旧停止误删同位置的新起播。`SoundEngineMixin` 同时用 `@Shadow calculateVolume(float, SoundSource)` 暴露未经本模组倍率影响的 `soundreach$vanillaGain`，供两类实例重算原生基础增益。
- 增益路径：`SoundEngine.play` 的 `calculateVolume(float, SoundSource)` 调用被重定向。无策略时返回原版值；有策略时返回原生增益 `G₀ × V`，零增益仅按 §6.2 的哨兵规则保活。没有全局改某坐标的衰减，没有修改其他声音，也不影响类别静音逻辑。原版 `calculateVolume(SoundInstance)` 的类别刷新路径也乘当前 V，并在 A=0 时保持静音。
- 衰减路径：0.3.0 **移除了**旧版对 `Math.max(instance.volume,1)` 的初始化参数重定向，音符和唱片都不再依赖原版初始化时算出的衰减半径。`started` 与 `startedNote` 都在真实声道分配成功后排队调用同一个 `apply`，在原版初始化任务之后直接 `channel.setVolume(vanillaGain × V)` 和 `channel.linearAttenuation(A)`。`setVolume` 改 AL_GAIN；`linearAttenuation` 设 OpenAL 线性距离模型、上限 A、rolloff 1、reference 0；A=0 或 V=0 时设增益 0、上限 1 仅保证句柄合法。与用户已确认有效的唱片路径统一后，音符每次发声也由同一活跃 `Channel` 显式设置；此前只重定向音符初始化参数的实现未产生所报告的线性衰减，本研究没有进一步断言底层驱动原因。
- RESTORE 用 `G₀` 和原版公式 `max(instance.volume,1) × sound.getAttenuationDistance()` 精确还原，不以唱片固定 64 冒充所有资源包的真实半径。该分支只由唱片的 UPDATE/RESTORE 槽触发；音符从不收到 RESTORE。

### 6.1 自然衰减公式

设备观测量是基础增益 × 倍率 × 线性距离因子。忽略输出硬件限幅，配套客户端对有效空间化实例的增益为：

```
G(d) = G₀ × V × clamp(1 − d / A, 0, 1),   d = 声源到 listener 的距离
```

`G₀` 是当时原版按声音实例音量、RECORDS 类别、主音量等算出的基础增益，本模组在它之上乘 V，而不是用 V 替换它。唱片默认实例音量 4 由原版 `calculateVolume` 的规则处理并钳制，本模组不额外再加一次固定 4。V 是响度倍率；A 是专门的线性可听半径，控制衰减坡长，两者独立。R 是收件筛网大小，不直接出现在增益公式里；需要 `A≤R`。如果 A<R，超过 A 到 R 的配套客户端可能收到包，但增益已经为零。

例：R=160、A=160、V=1，原版基础增益记为 G₀：d=0 → G₀；d=40 → 0.75G₀；d=80 → 0.50G₀；d=120 → 0.25G₀；d=159 → 0.00625G₀；d≥160 → 0。V=0.5 时各点再乘 0.5，每格下降量从 `G₀/A` 变为 `0.5G₀/A`，零点的位置仍是 A=160。也就是说 V 同时缩放远近距离的响度，A 单独决定坡长；想要更短或更长的自然坡，改 A。V=0 或 A=0 都是静音，不是停止播放。

### 6.2 零音量仍保留流

若起播策略 V=0 或 A=0，原版 `SoundEngine.play` 可能因初始增益恰为零而拒绝分配通道。那样后续调大音量无法恢复同一次播放。因此仅当原生计算本来非零、但被本策略乘成零时，重定向临时返回 `Float.MIN_NORMAL` 让原版创建真实通道；RETURN 后立即排队应用真实静音（V=0 或 A=0 时 `setVolume(0)`、`linearAttenuation(1)`），通道继续走播放进度。后续对已开播唱片 UPDATE 把 V、A 调回正值时可直接解静音、恢复新半径，无需重播；一次性音符没有后续 UPDATE。若静音来自玩家自己的原版滑块/类别，原生 `G₀` 本来就是零，本模组不伪造通道绕过用户设置。唱片 RESTORE/类别刷新也保留同样的静音语义。

## 7. 测试、验收与边界

- `./gradlew test` 是纯 Java 单元测试，不启动 Minecraft。当前 12 项：策略范围与无隐式模式、原版/配套发送资格、线性增益公式、闭区间边界、配置不可变更新、优先级与回落、种类独立、JSON 稳定往返/拒绝坏数据，以及半径缩扩恢复 R=A、配套客户端缩圈保活后扩圈更新、原版客户端 HALT/RESTART/禁用回退、静音恢复、严格边界与非法距离。它们证明决策函数与公式符合设计，不等价于声卡实测。
- **0.3.0-dev 本地检查结果：** Java 25 下执行 `clean test build` 成功（`BUILD SUCCESSFUL`），核心测试 12 项通过、0失败、0跳过。开发客户端 `runClient` 启动烟测实际加载 `soundreach 0.3.0-dev`，日志有 `SoundReach initialized`、`OpenAL initialized` 和 `Sound engine started`；`MixinApplyError`、`MixinTransformerError`、`InvalidInjectionException`、`InjectionError` 均未出现。烟测由超时终止（开发客户端保持打开，退出码 124），只到初始化/主界面，没有加入世界或让本模组路由并播放任何声音。它证明本版产物能构建、新客户端代码随包加载且未触发 Mixin 变换异常，不证明实时通道更新、实际衰减听感或声卡输出；0.1/0.2 的旧实机反馈是修复动机，不作为 0.3.0-dev 修复已通过实听的证据。
- **仍需你在测试服验收：** 本次未连接实际服务器或账号，没有可核验的实时听感、多玩家抓包或 OpenAL 输出测量。上线前按 README 的验收清单，用一台服务端、一份未装模组的原版客户端和一份 0.3.0-dev 配套客户端实际试听；重点记录配套音符的线性衰减、配套唱片在缩圈后扩圈的同进度恢复，以及原版客户端的停止/从头重播限制。
- Linux 正式主机由用户方运维部署；仓库只交付源码和 JAR，不包含服务器配置、Minecraft/Mojang 二进制、账号或凭据。

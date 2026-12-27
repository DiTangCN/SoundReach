# SoundReach

**为 Minecraft Java Edition 26.1.2 · Fabric 设计的区域化声音范围控制模组。**

[![License: MIT](https://img.shields.io/badge/license-MIT-yellow.svg)](LICENSE) [![Minecraft 26.1.2](https://img.shields.io/badge/Minecraft-26.1.2-62b47a.svg)](https://www.minecraft.net/) [![Fabric](https://img.shields.io/badge/loader-Fabric-dbbda0.svg)](https://fabricmc.net/)

SoundReach 让服务器按区域分别调整**音符盒**与**唱片机**的声音传播范围：可以把声音送到更远的地方，也可以把范围收窄到指定距离。只需在服务端安装；希望玩家在更远处听到清晰、可调的自然衰减时，再让这些玩家安装同一个模组作为可选配套客户端。

> SoundReach 不是数据包。原版在服务端决定声音包发给谁，在客户端决定收到后怎样衰减；数据包无法替换这两段逻辑。本项目是一个服务端与可选客户端共用的 Fabric 模组，**未安装模组的原版客户端仍可正常进服**。

## 功能特性

- **按区域独立配置**：同一世界可建立多个区域，每个区域分别设置音符盒与唱片机；不同区域可以放大、缩小或保持原版。
- **突破原版发包范围**：原版普通音符盒的发包范围约为 48 格，唱片机为固定 64 格；SoundReach 可将发送半径设为 0–1024 格。
- **可选的自然距离衰减**：配套客户端在原版基础音量上应用可调音量倍率和线性距离衰减，可听半径与发包半径独立设置。
- **播放中实时调整**：对正在播放的唱片修改音量、可听半径或发包范围，配套客户端立即生效；缩圈静音后扩圈可从同一次播放的当前进度恢复，无需重播。
- **兼容原版客户端**：原版客户端无需安装或配置任何东西，听到的仍是原版声音与原版自然声程；服务器可显式选择缩圈时是否限制这些客户端。
- **持久化配置**：所有区域保存在世界数据中，重启服务器后仍然有效；无效指令不会留下半套配置。
- **可随时停用**：关闭某种声音的规则、移除区域或卸载模组后，对应声音回退到更低优先级策略或原版。

## 环境要求

| 项目 | 要求 |
| --- | --- |
| 游戏版本 | Minecraft Java Edition **26.1.2** |
| 模组加载器 | Fabric Loader **0.19.3 或更新版本** |
| Java | **Java 25** |
| 必需依赖 | 适用于 Minecraft 26.1.2 的 **Fabric API** |
| 服务端 | 必须安装 SoundReach |
| 客户端 | 可选安装；与服务器使用同一个 SoundReach JAR |

本项目面向该版本开发，不承诺兼容其他 Minecraft 版本或加载器。当前发布版本为 [0.3.0](https://github.com/DiTangCN/SoundReach/releases/latest)。

## 安装

### 服务端

1. 备份世界存档。
2. 安装对应 Minecraft 26.1.2 的 Fabric 服务端环境。
3. 从 [Releases](https://github.com/DiTangCN/SoundReach/releases/latest) 下载 `soundreach-0.3.0.jar`，与适用于 26.1.2 的 Fabric API 一起放入服务端 `mods` 目录。
4. 重启服务器。此时已可通过 `/soundreach` 配置区域，原版客户端和配套客户端均可进入。

### 配套客户端（可选）

1. 为 Minecraft 26.1.2 安装 Fabric 与 Fabric API。
2. 把**同一个 `soundreach-0.3.0.jar`** 放入客户端 `mods` 目录，不需要额外插件或本地配置。
3. 启动客户端并进入已安装 SoundReach 的服务器。连接建立后会自动协商能力，参数完全由服务端按区域控制。

只安装客户端而服务端未安装时，游戏保持原版；未安装客户端模组的玩家也能正常体验服务器。无需替换原版核心 JAR。

## 快速开始

在服务器控制台或拥有 **gamemaster（权限等级 2）** 的玩家处执行。区域 ID 可由小写字母、数字和 `_.-` 组成，长度为 1–32，不能使用保留字。

```mcfunction
# 创建区域 plaza；它属于执行指令时所在的维度，控制台通常位于主世界
/soundreach region create plaza

# 用两个方块坐标设置含端点的长方体边界
/soundreach region plaza bounds -128 60 -128 128 100 128

# 音符盒：发包 160、配套可听半径 160、音量倍率 1，原版客户端仍保持原版听感
/soundreach region plaza notes enable 160 160 1.0 keep-original

# 唱片机：发送与配套可听半径均为 160，原版客户端也只在新发包范围内收到起播事件
/soundreach region plaza jukebox enable 160 160 1.0 follow-range

# 查看配置
/soundreach region info plaza
/soundreach region list
```

新区域默认没有边界、两种声音均未启用。`bounds` 按声源方块的位置命中区域，与玩家所在位置无关；`create`、`bounds` 以外的规则可用 `notes` 或 `jukebox` 子命令分别配置。

## 参数说明

每种声音在单个区域内使用一套策略：

| 参数 | 含义 | 取值与说明 |
| --- | --- | --- |
| `sendRadius`（R） | 服务端发送声音事件的范围，也是配套客户端接收事件的上限 | 整数 `0..1024` |
| `audibleRadius`（A） | 配套客户端的线性可听半径：在此距离处衰减到零 | 整数 `0..R`，在 `enable` 中紧随发送半径填写 |
| `volume`（V） | 配套客户端在原版基础增益上乘以的音量倍率 | `0..4` |
| `vanillaMode` | 未安装模组的原版客户端如何收包 | `keep-original` 或 `follow-range`，必须显式选择 |

**A、V 只影响配套客户端；R 也参与决定原版客户端在 `follow-range` 或扩圈时的收包资格。** 原版客户端始终使用原版基础音量与自然声程；`vanillaMode` 决定它在范围缩小时是否仍保留原版听感。

### 选择 `keep-original` 还是 `follow-range`

| 客户端 | `keep-original` | `follow-range` |
| --- | --- | --- |
| 原版客户端 | `d < max(R, 原版自然声程)` 时收包；缩小范围时仍保留原版自然声程内的听感 | 仅在 `d < R` 时收包；原版客户端也严格跟随缩小后的半径 |
| 配套客户端 | 仅在 `d < R` 时收包 | 仅在 `d < R` 时收包 |

其中 `d` 是玩家到事件广播原点的三维直线距离，边界为**严格小于**。普通音符盒的原版自然声程为 48 格，唱片机为 64 格。

### 放大、缩小与听感的区别

- **放大到 160 格**：例如 `enable 160 160 1.0 keep-original`。配套客户端可在 160 格内听到随距离减弱的线性衰减；原版客户端可能收到更远的包，但仍受自身自然声程限制，超过约 48/64 格不会因此听得更远。
- **只缩小配套客户端的范围**：`enable 24 24 1.0 keep-original`。配套客户端只收 24 格内的事件并在 24 格处衰减到零；原版客户端仍在原版自然声程内正常体验。
- **两类客户端都缩到 24 格**：`enable 24 24 1.0 follow-range`。新起播或新触发的音符不再发送给 24 格及以外的玩家，包括原版客户端。
- **想让远处也听清，必须使用配套客户端**：只改变服务端发包不能延伸原版客户端的自然听感。

## 运行中调整

### 修改范围、衰减和音量

```mcfunction
# 发送半径缩到 24，同时把配套可听半径也设为 24（R=A=24）
/soundreach region plaza jukebox radius 24

# 只改线性可听半径，不改变发送范围（A 不能大于 R）
/soundreach region plaza jukebox audible 80
/soundreach region plaza notes audible 12

# 只改音量倍率；设为 0 时配套客户端静音但保留正在播放的唱片
/soundreach region plaza jukebox volume 0.5
/soundreach region plaza jukebox volume 0
/soundreach region plaza jukebox volume 1

# 扩回 160：同时恢复 R=A=160；正在播放的配套唱片从当前进度恢复可听
/soundreach region plaza jukebox radius 160

# 仅修改原版客户端的收包模式
/soundreach region plaza jukebox vanilla-mode follow-range

# 停用此区域对唱片机的自定义策略，回退到较低优先级区域或原版
/soundreach region plaza jukebox disable
```

- `enable <R> <A> <V> <mode>` 重新建立整套策略；`radius`、`audible`、`volume`、`vanilla-mode` 只修改对应字段，其余保持不变。
- `radius N` 会同时写入 `sendRadius=N` 和 `audibleRadius=N`。这使 `160 → 24 → 160` 能完整恢复发包与听感范围。若想扩大发包但保留较短的衰减坡，可在 `radius 160` 后再执行 `audible 80`。
- `volume` 和 `audible` 缩到 0 对配套客户端是静音，不是停止播放；恢复正值后同一张唱片继续。
- 音符盒是一次性发声：对 R、A、V 的修改从**下一次触发**生效。已经发出的尾音不会追溯改变；新触发的音符在配套客户端按最新策略应用线性距离衰减。

### 唱片缩圈与扩圈

以下行为适用于**起播时已经在发送范围内收到事件**并持有播放流的玩家：

- **配套客户端**：缩圈使 `d ≥ R`，或把 `volume` / `audible` 调为零时，声道保持播放，只是增益归零。再次扩大范围或恢复音量时会更新同一声道，从当前播放进度继续。播放到 159 格再扩到 160 格也会按当时的真实距离计算，不会突然满音量。
- **原版客户端**：`follow-range` 下超出新 R，会在调参时收到原版停止事件。之后扩大范围、且玩家仍在同一服务器连接内并重新符合条件时，服务器会补发同曲目的原版起播事件，客户端**从头重播**，不能从停止处续播。`keep-original` 下仍在 `max(R, 64)` 内的原版客户端不会被缩圈中断；若也超出该范围，则同样先停止、重新允许时从头重播。
- **从未收到起播的玩家不能中途加入**：例如以 `R=24` 起播时位于 50 格的配套玩家没有该唱片的播放流，之后只把 R 改成 160 不会让他从曲目中段听到，需等待下一次起播。
- **策略在起播和每次成功修改配置时按当时位置判断**，不会因为玩家随后移动而持续补发起播或停止事件。配套客户端的线性距离衰减始终随实际距离变化，走出 A 自然无声，走回可听范围可再次听见；原版客户端被停止后不会仅因自己走回范围就自动重播。
- **禁用或切换策略**：对配套客户端，`disable` 后在原版 64 格内恢复未倍率的增益与原版衰减，64 格及更远则停止。播放结束、取出唱片、玩家断线或服务器重启后不保留播放状态。

### 自然衰减公式

配套客户端保留原版根据声音类别、主音量等计算的基础增益 `G₀`，再应用区域策略：

```text
G(d) = G₀ × V × clamp(1 − d / A, 0, 1)
```

- `V` 是整体响度倍率，`A` 是衰减坡长，`R` 只决定收件范围；三者互不重复叠加。
- 例如 `R=A=160、V=1`：声源处为基础响度，40 格为 75%，80 格为 50%，120 格为 25%，160 格起为零。
- 若 R 已扩大但 A 仍留在 80，那么 100 格的配套玩家仍会听不到；这是衰减半径的含义，不是扩圈失效。

## 指令参考与区域规则

根指令为 `/soundreach`，需要权限等级 2；服务器控制台可执行。`<kind>` 可为 `notes` 或 `jukebox`。

```text
/soundreach region create <id>
/soundreach region remove <id>
/soundreach region list
/soundreach region info <id>
/soundreach region <id> bounds <x1> <y1> <z1> <x2> <y2> <z2>
/soundreach region <id> priority <value>
/soundreach region <id> <kind> enable <sendRadius> <audibleRadius> <volume> <keep-original|follow-range>
/soundreach region <id> <kind> radius <value>
/soundreach region <id> <kind> audible <value>
/soundreach region <id> <kind> volume <value>
/soundreach region <id> <kind> vanilla-mode <keep-original|follow-range>
/soundreach region <id> <kind> disable
```

- 区域边界是同一维度内包含两个端点的整数方块盒子，坐标可使用相对坐标；`bounds` 会自动归一化大小角。
- 同一维度、同一种声音同时命中多个区域时，使用 `priority` 最大的区域；优先级相同时取区域 ID 字典序最小者。音符盒与唱片机的策略互不影响。
- `disable` 只删除该区域内的这一种声音规则，可能露出较低优先级区域接管；没有匹配规则时走原版。
- 参数越界或指令无效会整体拒绝，不改变现有配置。

## 兼容性、数据与排错

- **存档数据**：区域保存在存档主世界的 `soundreach:regions` 数据中，格式版本为 `schemaVersion=1`，不包含玩家数据。备份世界即可备份配置；若数据损坏，模组会记录错误并整体回退原版，不会静默覆盖。
- **接管范围**：仅影响原版音符盒和唱片机的上述两条声音事件路径。`/playsound`、`/execute` 命令音源、其他方块、其他模组的声音保持原样；资源包替换唱片或声音定义仍正常。
- **兼容回退**：配套客户端需与服务端握手成功后才应用策略；版本不匹配、载荷非法或没有匹配区域时均走原版。未安装模组的客户端不会收到私有策略数据。
- **检查指令是否生效**：用 `region info <id>` 确认区域边界、优先级和对应种类已启用；确认声源方块位于该维度区域内；修改只有在下一次触发音符或后续配置对账时生效。
- **确认两端都已安装**：远处听不到配套衰减时，检查玩家客户端是否装有 `soundreach-0.3.0.jar` 与 Fabric API、服务端是否为同一版本。原版客户端本来就不会应用音量倍率与自定义线性半径。
- **调试日志**：需要查看服务端对活跃唱片的调参决策时，可为服务端 JVM 添加 `-Dsoundreach.debug=true`，默认不输出这些诊断。

## 从源码构建

需要 JDK 25。仓库自带 Gradle Wrapper，首次构建需要联网获取 Gradle 与 Minecraft/Fabric 依赖：

```bash
# Linux / macOS；Windows 使用 gradlew.bat
./gradlew clean test build
```

构建产物位于 `build/libs/soundreach-0.3.0.jar`，同时生成 `soundreach-0.3.0-sources.jar`。开发运行可使用 `./gradlew runServer` 或 `./gradlew runClient`。

服务端逻辑位于 `src/main/java`，可选客户端位于 `src/client/java`，纯策略与单元测试位于 `core` 和 `src/test/java`。项目使用官方 Mojang 类名映射。实现细节、协议与边界见 [技术设计](docs/TECHNICAL.md)，版本历史见 [更新日志](CHANGELOG.md)。

欢迎通过 GitHub Issues 反馈问题、提出建议或参与改进。提交问题时请附上 Minecraft、Fabric Loader、SoundReach 版本，并说明复现用的区域配置与涉及的是原版客户端还是配套客户端。

## 许可证

本项目采用 [MIT License](LICENSE) 开源，Copyright (c) 2026 SoundReach contributors。

SoundReach 是非官方项目，与 Mojang Studios 或 Microsoft 无关。Minecraft 是 Mojang Studios 的商标。Fabric API、Fabric Loader 与 Minecraft 各自适用其原有许可证；本仓库不包含 Mojang 的游戏二进制、账号或服务器凭据。

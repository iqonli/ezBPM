# ezBPM

Android 节拍测速与循环鼓机，包名 `com.iqonli.ezbpm`。现有 UI 已冻结，后端通过独立引擎接入。

## 点击测速

- Normal：使用最近最多 16 个有效拍间隔的中位数计算 BPM。
- Swing：将相邻两个 subdivision 间隔合并为一拍，再对最近最多 16 个完整拍长取中位数。
- 最小有效点击间隔 100 ms；间隔超过 3 秒重新开始采样；相对当前基准偏差超过 20% 时清空旧窗口。
- 切换 Normal/Swing 或 Reset 后重新采样。

## 音色与卡片

- 默认 8 种可播放内置音色：Kick、Snare、Closed hat、Open hat、Clap、Rim、Tom、Shaker。
- 顶部 1–8 入口可导入/替换音频。使用系统 MediaExtractor/MediaCodec 解码，统一为 48 kHz 单声道浮点 PCM；播放时转换为 48 kHz 双声道 PCM16。
- 单个导入音色最多使用前 15 秒。解码在后台执行，解码后的 PCM 缓存于应用私有目录；应用重启后优先加载缓存。
- 首次安装的默认循环为 PLAY 1/AWAIT、WAIT 120 BPM 1/1。
- PLAY 卡片选择音色时会异步试听一次；点击播放/暂停控制即可中止试听。AWAIT 启动后立即执行下一张卡；BLOCK 等待当前音色播放完成。
- 顶部音色按钮点击导入，长按恢复对应内置音色。播放时按钮背景按该槽位实际 PCM 分量的 10 ms RMS 响度变暗，文字始终使用背景反色。
- 卡片拖动柄按 AudioTrack 实际播放位置显示单轮进度：未播放为原色、播放中自上而下填充绿色、播放完毕全绿。
- WAIT 支持 BPM/ms、小数数值和小数分子/分母。BPM 时长为 `60000 / BPM × n / m`；ms 时长为 `value × n / m`。

## 循环与播放

- 播放前将完整卡片序列渲染为内存 PCM 循环缓冲区。
- AWAIT 不推进时间游标；BLOCK 按音色帧数推进；WAIT 按计算时长推进。
- 所有音色在循环时间轴上混合。循环末尾越界的 AWAIT 音频按帧折回开头，超出一个循环的长音色也会按循环长度多次折叠混合。
- 混音峰值限制在 ±0.98；循环长度限制为 20 ms–120 s。
- AudioTrack 使用阻塞式持续写入循环缓冲区。暂停保留当前播放位置；继续播放恢复。热渲染在当前循环边界切换新缓冲区；锁定模式播放时禁止编辑，暂停后允许编辑。

## 工程保存

本地保存卡片顺序、卡片类型、音色索引、AWAIT/BLOCK、WAIT 参数、PLAY/WAIT 独立的新建记忆、音色名称与 URI、Normal/Swing 和热渲染/锁定状态。导入音色的解码 PCM 保存在应用私有缓存中，不依赖原文件一直可访问。

## 构建与测试

- JDK 17、Gradle 8.13、Android Gradle Plugin 8.13.0
- compile SDK 36、target SDK 34、最低 API 27
- UI 使用 Android framework Views；列表使用 AndroidX RecyclerView 1.4.0。
- `gradle testDebugUnitTest` 运行 TAP、循环调度、PCM 缓存单元测试。
- 每次 main 推送由 GitHub Actions 先运行单元测试，再构建签名 Release APK。后端代码变化还会触发 Android 模拟器 UI/AudioTrack 冒烟验收，并上传截图与结果记录。
- 临时构建每次使用随机签名；不同构建之间安装时可能需要卸载旧版。

手动验收项目见 [BACKEND_ACCEPTANCE.md](BACKEND_ACCEPTANCE.md)。连接 Android 设备或模拟器后，可运行 `python3 tools/ui-smoke.py` 做 UI 与播放状态冒烟检查。该脚本不能代替耳机/扬声器的实际听音验收。



### Optional iqonli-1 signing

The build workflow accepts `IQONLI_1_KEYSTORE_BASE64`, `IQONLI_1_STORE_PASSWORD`,
`IQONLI_1_KEY_PASSWORD`, and `IQONLI_1_KEY_ALIAS` repository secrets. The first is
base64 of the original keystore; alias must identify iqonli-1's existing key.
Without the keystore secret, builds retain temporary signing. With it present,
incomplete credentials fail the build rather than silently changing identity.
No signing key is stored in source. Adding the secrets is deferred to the next round.

### Current regression checks

PLAY permits an empty Samples set (`play,await,~` for vibration only).
Simultaneous vibration starts are merged into one CONFIRM pulse. Batch replacement
only targets selected cards and validates prospective WAIT values before changing
any card. Settings cache clearing preserves files and shared preferences containing
Samples and Loop data. Device acceptance remains manual: overlapping previews,
audible latency, haptic timing, native drag gestures, and high refresh rate visuals.


### Editing history and Sample volume

Loop edits retain up to 100 undo steps in the current process. Activity recreation
retains history without storing it in the Android saved-state Bundle. Continuous
WAIT input commits on focus loss; drag, batch operations and Loop editor Apply
each commit one snapshot. IDs and PLAY/WAIT memories are restored with the cards;
new IDs remain monotonic. Editing after Undo discards the redo branch.

Sample volume is independent of Loop history, defaults to 100, and controls both
preview output and rendered stereo PCM. Original bundled and imported files are
unchanged. Volume zero preserves BLOCK timing and vibration.

Device checks for this build: numeric keyboard after switching the batch editor
from PLAY to WAIT; outside-tap focus clearing; locked-play Add visibility; undo
and redo of numeric edits, drag, deletion, copying and batch replacement; Sample
volume sliders, numeric dialogs and previews; launcher icon masking. No emulator
is started by the build workflow.

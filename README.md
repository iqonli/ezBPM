# ezBPM

Android Tap Tempo 与卡片式 Loop 鼓机。包名 `com.iqonli.ezbpm`，版本 `1.0.4`，versionCode `5`。

[下载 APK](https://github.com/iqonli/ezBPM/releases/latest) · [简单完整的实机测试步骤](TESTING.md)

## Tap Tempo

Normal 使用最近最多 16 个有效间隔的算术平均值计算 BPM；Swing 将相邻长短间隔配为一拍，计算最近最多 16 个拍长的平均值。节奏突变检测使用中位数基准：单次偏差超过 20% 先保持原读数，两次方向一致且相近的异常才重新采样；孤立异常按正常邻居平均插值，长短互补的一对按平均拍长修复；没有停止超时限制，最后读数在下一次 TAP 前保留，切换 Normal/Swing 也保留。×0.5、×2 只对首页当前显示值连续生效，不改变测速引擎的原始 BPM；下一次 TAP 会用新测速结果恢复 1x。Reset 清除读数，TAP 使用 CONFIRM 触感。

## Loop

本次更新说明见 [UPDATE_NOTES.md](UPDATE_NOTES.md)，手机提交步骤见 [TERMUX.md](TERMUX.md)。

- 支持 PLAY、WAIT、SET 三种卡片。PLAY 可同时选多个 Samples；AWAIT 立即继续，BLOCK 等待最长的 Sample。SET 为全局数值变量，不占播放时间。可切换为 SLIDE，仍使用 set 语法，通过 min/max/step 增加滑动条。
- WAIT 的数值及分子、分母支持变量和基本数学表达式；支持 BPM/ms 和小数分数，时长为 `60000 / BPM × n / m` 或 `value × n / m`。
- 先将整个 Loop 预渲染为 48 kHz 立体声 PCM，末尾异步音频的尾音折回开头混合。Loop 长度为 20 ms–120 s。
- SLIDE 的输入表达式保持原文，拖动才写成数字；一次拖动对应一步撤销。MIN/MAX/STEP 可引用其他变量，禁止依赖当前 SET，自制格式为 `set,name,value[,min,max,step]`。
- 热渲染允许播放中编辑，在循环边界切换；锁定播放禁止卡片编辑并隐藏加号。Stop 清除进度，再次 Play 从头开始。
- 拖动柄进度绑定实际音频播放位置，连续 AWAIT 与后续 BLOCK/WAIT 共用阻塞进度。
- 拖动柄排序，拖至顶部删除/复制区执行操作。长按卡片或手柄进入多选，可删除、复制、批量替换、全选。
- 支持最近 100 步撤销/重做。连续输入到结束焦点算一步，拖动及整批操作各算一步。旋转屏幕保留历史，进程结束不保留历史。撤销后新编辑截断重做分支。

## Samples 与音量

默认使用原始的八个内置 Samples；顶部按钮点击导入，长按恢复默认。保持原始文件字节，不重新有损编码；解码保留立体声，最多使用前 15 秒，私有 PCM 缓存用于重启恢复。

PLAY 内按钮切换选择并独立试听，快速点击可叠加，Play/Stop 可终止试听。长按切换卡片振动；同时触发的多个 PLAY 合并为一次 CONFIRM。空 Samples 可纯振动。

设置中的八路音量为 0–100，同时作用于试听和当前 Loop。滑动时不等待下一轮：输出块实时调整对应 Sample 分量，并使用短增益渐变减少突变。原音频文件不变。后台渲染随后刷新基准，卡片时序不变。

## Loop 编辑器

JSON 根数组：

```json
[
  {"type":"play","mode":"await","samples":[1,3],"vibration":true},
  {"type":"wait","value":120,"unit":"bpm","numerator":1,"denominator":1}
]
```

文本表示：

```text
play,await,1+3~
wait,120,bpm,1,1
```

关键词不区分大小写，逗号周围允许空白；`+` 分隔 Samples，末尾 `~` 表示振动。`play,await,~` 表示纯振动。兼容旧单 Sample 格式。确认前整批校验，非法内容不修改原 Loop；转换两次得到规范 JSON，记忆上次确认格式。Loop 文本不包含音频文件和音量配置。

## 构建与签名

JDK 17、Gradle 8.13、compileSdk 36、targetSdk 34、minSdk 27。原生 Java Views 与 AndroidX RecyclerView；使用原生 Material 风格控件。

GitHub Actions 运行 `testDebugUnitTest`、Release 编译、APK 签名与版本验证后发布。正式构建必须提供四个 Actions secrets：

- `IQONLI_1_KEYSTORE_BASE64`：原始 JKS 的 Base64。
- `IQONLI_1_STORE_PASSWORD`：密钥库密码。
- `IQONLI_1_KEY_PASSWORD`：私钥密码。
- `IQONLI_1_KEY_ALIAS`：JKS 内实际别名。

不在源码保存密钥，不再自动回退临时签名。模拟器工作流仅允许手动触发，本轮没有运行模拟器。

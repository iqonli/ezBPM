# ezBPM 1.0.4 检查记录

日期：2026-12-11。版本：1.0.4 / versionCode 5。

遵照要求，本地没有执行 javac、Gradle、APK 编译或模拟器；也没有发布或推送 GitHub。

## 实际执行并通过

```text
PASS Java syntax: 45 sources (no type checking or compilation)
PASS XML and resource references: 30 XML files
PASS Python script syntax
PASS workflow YAML and shell syntax
PASS editing, selection, error-dialog and persistence source invariants
PASS native toolbar, icon fallback, SLIDE transactions/persistence and version alignment
PASS original Sample archive checksum and ZIP integrity
Static checks passed. Behavioral tests and compilation run in GitHub Actions.
```

另外已与上一份修改版逐字节核对：原始 Sample 压缩包、BuiltInSamples、DrumLoopRenderer、LoopAudioPlayer、LoopPlaybackEngine、SamplePreviewPlayer、SampleVolumeActivity、AudioSampleDecoder、PcmSampleStore、PcmConverter、PcmSample 和 SampleVolumes 均未改。

通过 Java 语法树逐方法比对，原有 button、textButton、buildPlay、playControls、updatePlaySampleButton 和 updatePlaySampleButtons 内容未改，现有普通按钮样式和 Sample 颜色/操作维持原样。

## 已补充、待 GitHub Actions 执行

- JUnit：孤立异常插值、长短补偿、两点确认换速、不一致候选、20% 等号边界、Swing 整拍修复。
- JUnit：SLIDE 十进制步长、负区间、非整除上限、10000 档位限制、越界值保留、可选参数格式往返、参数自依赖拒绝、联动参数非法时仍能操作控制它的滑块。
- JUnit：SLIDE 类型、表达式和范围的撤销快照。
- 模拟器：原生 ActionBar、图标后备、手输表达式保留、实际触摸拖动写成数字、整次拖动单步撤销、Bundle/项目恢复，以及之前的多选和错误弹窗回归检查。

静态语法检查不代替 Java 类型检查或设备行为测试。JUnit、APK 构建和模拟器结果以对应 GitHub Actions 运行结果为准。签名工作流仅推进发布版本信息，沿用已有四项 IQONLI_1 secrets。

# ezBPM

Android 节拍工具的 UI 演示，包名 `com.iqonli.ezbpm`。

界面沿用 ezCD 的浅灰底、白色平面、蓝色强调、4 dp 卡片与原生 Material 按钮。只有「点击测速」「鼓机」两个 tab。

- 点击测速：整页空白处可敲击，大号灰阶读数，底部悬浮 Normal / Swing、重置、半速与倍速操作。敲击只显示次数和触觉反馈，不生成虚构 BPM。
- 鼓机：顶部一排 1–8 音色文件入口，系统文件选择器选取后显示文件名；原型未读取音频内容。
- 播放区：热渲染 / 锁定单按钮切换、Play loop / 暂停状态演示。锁定播放时禁止编辑，暂停可继续编辑。
- PLAY 卡片：音色下拉选择，AWAIT / BLOCK 单按钮切换。
- WAIT 卡片：`数值 单位 ⇆ × n / m` 单行编辑，小数分子与分母，右下角实时显示计算时长。切换单位保留原数值。
- 卡片标题行拖动排序，左右滑动删除；RecyclerView + ItemTouchHelper 处理移动、自动滚动与动画。标题点击也可打开无障碍排序/删除菜单。
- 右下角加号只向末尾追加卡片。点输入框外立即清除焦点并收起键盘。旋转屏幕保留卡片与演示状态。

演示初始序列使用 110.12 BPM 的 1/3、2/3 等待，便于观察 swing 编排。

尚未接入：测速算法、音频解码/播放、内存 loop 渲染、尾音回卷、热更新调度、工程持久化。页面显示 UI DEMO，播放控件只演示界面状态。

## 构建

JDK 17，Gradle 8.13，compile SDK 36，target SDK 34，最低 Android 8.1 / API 27。

界面使用 Android framework Views；列表手势使用 AndroidX RecyclerView 1.4.0，无 Compose 或 Material Components 依赖。每次 main 推送由 Actions 构建 APK，并发布临时预览版。临时构建沿用原工作流的随机签名，不同构建之间可能需要卸载后安装。

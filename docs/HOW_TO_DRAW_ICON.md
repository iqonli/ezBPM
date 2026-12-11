下面这份可以直接交给其他开发人员复用，描述的是 **ezCD／ezBPM 这一套蓝底白字启动图标**，不是应用顶栏文字。

## 1. 固定样式

| 项目 | 规范 |
|---|---|
| 背景 | Material Blue 500，`#2196F3`，完全不透明 |
| 文字 | `#FFFFFF`，完全不透明 |
| 字体 | **Noto Sans Regular，字重 400** |
| 大小写 | 前缀固定小写 `ez`，后缀按应用名称，例如 `ezCD`、`ezBPM` |
| 排列 | 全部文字在同一行 |
| 对齐 | 按文字实际轮廓水平、垂直居中 |
| 字距 | 使用字体原始字形推进宽度，不额外增加字距 |
| 装饰 | 不加描边、渐变、阴影、边框、图形或光效 |

**图标文字使用 Regular，不要套用应用顶栏的 Medium 字重。**

## 2. 画布与文字大小

采用 Android Adaptive Icon：

- 逻辑画布：**108 × 108**。
- 背景铺满整个画布。
- 文字中心：**`(54, 54)`**。
- 文字实际轮廓的最大宽度：**64**。
- 文字实际轮廓的最大高度：**21**。
- 保持文字比例，整体等比缩放。

这里的 64 和 21 是轮廓边界，不是字号，也不是包含字体留白的文本框。

名称长一点时，缩小整行文字。例如 `ezBPM` 比 `ezCD` 多一个字符，就适当缩小；不能压扁字形、挤字距或换行。

同时检查文字落在画布中央**直径 66 的安全圆**内，避免圆形等启动器蒙版切掉文字。

## 3. 居中方法

不要直接按字体基线、行高或文本框居中。字体自带的上下留白可能不对称，应按所有字形的实际轮廓计算。

先按照字体的字符推进宽度，把整行字形排好，得到整体边界：

```text
xmin、ymin、xmax、ymax
```

计算：

```text
W = xmax - xmin
H = ymax - ymin

s = min(64 / W, 21 / H)
```

若需要严格保证外接矩形也位于安全圆内，再限制：

```text
s = min(s, 66 / sqrt(W² + H²))
```

对于字体原始坐标系——通常 Y 轴向上——变换为 Android 的 Y 轴向下坐标：

```text
x' = s × x + tx
y' = -s × y + ty

tx = 54 - s × (xmin + xmax) / 2
ty = 54 + s × (ymin + ymax) / 2
```

这样得到的是文字轮廓真正居中的图标，不需要靠空格或手调基线补偿。

## 4. Android 资源实现

文字应转换成矢量路径，不在启动时依赖设备字体绘制，也不把文字截图当作最终资源。

建议结构：

```text
res/drawable/ezxx_icon_foreground.xml
res/mipmap-anydpi-v26/ic_launcher.xml
res/mipmap-anydpi-v26/ic_launcher_round.xml
res/values/icon_colors.xml
```

前景 VectorDrawable：

```xml
<vector
    xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">

    <!-- Noto Sans Regular 字形转换后的白色路径 -->
    <path
        android:fillColor="#FFFFFF"
        android:pathData="字形路径"/>
</vector>
```

Adaptive Icon：

```xml
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ezxx_icon_background"/>
    <foreground android:drawable="@drawable/ezxx_icon_foreground"/>
</adaptive-icon>
```

背景颜色：

```xml
<color name="ezxx_icon_background">#2196F3</color>
```

**不自行画圆角方形或圆形外框**，外形交给 Android 启动器的 Adaptive Icon 蒙版处理。普通入口和圆形入口可以引用同一套背景、前景。

生成路径可以使用 Python `fontTools`：读取 Noto Sans Regular，按 `hmtx` 推进宽度排列字形，用 `BoundsPen` 计算轮廓边界，再用 `TransformPen` 和 `SVGPathPen` 输出路径。

## 5. 交付前检查

- 缩小到实际桌面图标尺寸后，`ez` 和后缀仍清楚可读。
- 圆形、圆角方形蒙版下均完整。
- 背景蓝色完全一致，没有透明边或白边。
- 文字没有因居中而被横向拉伸。
- 使用同一个字体文件，避免不同版本 Noto Sans 造成字形差异。
- 随项目保留使用字体对应的 OFL 许可文本。

可直接复制给设计人员的简版要求：

> 制作 ezXX 系列 Android 启动图标。纯色背景 #2196F3，白色文字 #FFFFFF，字体 Noto Sans Regular 400，前缀 ez 小写，后缀按应用名称书写。文字单行、不加装饰，按实际字形轮廓居中于 108×108 画布的 (54,54)。轮廓最大宽64、高21，等比缩放，并检查中央直径66安全圆。长名称整体缩小，不压缩字形、不换行。输出白色矢量前景和独立蓝色背景，圆角与圆形裁切交给系统。

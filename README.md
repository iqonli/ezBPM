# ezBPM

> 击打以测量BPM，以及用卡片来编排Loop

我们的主页：https://github.com/iqonli/iqonli

本项目使用了ChatGPT 6.1 Sol。

本项目使用[MIT许可证](LICENSE)。第三方图标、字体的许可证见[licenses](licenses/)。


## 安装与使用

从[Releases](https://github.com/iqonli/ezBPM/releases)下载APK并安装，最低支持Android 8.1 (API 27)。

## Tap Tempo

1. 跟随节奏击打区域，击打3次即可得到BPM读数。
2. 默认使用`Normal`模式。如果要按长、短交替的Swing节奏型点击，可以在底部切换到`Swing`，两个相邻间隔算一拍，击打5次得到读数。
3. `×0.5`和`×2`可以用来调整当前显示值，便于读数。BPM读数将在下一次击打恢复为实际测量值。
4. 点击`Reset`来重置测速结果。

## Loop

Loop有以下区域：Samples，控制按钮，Loop卡片。

第一次启动时，使用默认Loop：

```text
set,var1,120
play,await,1~
wait,var1,bpm,1,1
```

歌词大意：定义变量`var1`为`120`，播放Sample 1并振动，以120BPM等待一拍，然后重复。

顶栏依次是撤销、重做、编辑Loop和设置。一次输入提交、一次拖动或一次批量操作各算一步撤销；关闭APP后不保留撤销历史。`编辑Loop`可以查看和修改整个Loop。`转换`会在JSON和自制格式之间相互转换，两次点击即可格式化。

### Loop: Samples

顶部有1 2 3 4 5 6 7 8共8个编号按钮（以后可能会支持更多），对应8个Sample。Sample意为采样，内置的8个默认Sample如下：

| 编号 | 名称 |
| --- | --- |
| 1 | Kick |
| 2 | Clap |
| 3 | Snare |
| 4 | Closed hat |
| 5 | Open hat |
| 6 | Hi-hat |
| 7 | Ride |
| 8 | Crash |

单击任意按钮可以导入自定义音频（截取前15s），长按恢复默认Sample。

在Loop播放时，这些按钮还会以颜色变化对应Sample的响度。

### Loop: 控制按钮

点击`Play loop`播放，`Stop`停止。

渲染模式：`热渲染`允许播放中编辑，不保证播放的精准度；`锁定`模式在播放时禁止编辑，但可以保证播放的精准度。

数值和变量名输入框在失去焦点后提交修改。

### Loop: Loop卡片

点击右下角的按钮添加卡片：

| 卡片 | 功能 |
| --- | --- |
| PLAY | 播放选中的多个Sample以及振动 |
| WAIT | 等待指定时间 |
| SET | 定义一个变量 |

拖动卡片左侧的手柄可以排序，还可以拖到上方的删除或复制区域执行对应操作。复制后，卡片回到原来的位置，Loop底部会加入一张相同的卡片。

长按卡片或手柄进入多选，之后点击整张卡片即可切换选择。

#### PLAY卡片

PLAY卡片可以用来播放Sample。

播放模式：`AWAIT`意为异步，播放声音后立即（同时）进入下一张卡片，不阻塞；`BLOCK`意为阻塞，等待本卡片中最长的Sample播放结束再进入下一张卡片。

点击任意编号按钮以试听和选择，选择多个会同时播放。点击`Play loop`和`Stop`都可以停止试听。长按任意编号以开启/关闭本卡片的振动，开启时按钮会变成紫色。不选择任何Sample、只开启振动，也是合法的。只有Loop在前台时才能正常振动。

#### WAIT卡片

精准阻塞（等待）指定的时间。

需要填写：数值、单位（BPM或ms）、分子、分母。

分子和分母可以为合法数值，这样你就能快速表达：

- 120BPM的1/4
- 精确等待333ms（分子分母填写1/1）
- 先等待90BPM的2/3，再等待90BPM的1/3

#### SET卡片

定义一个变量。

当你使用了大量的WAIT卡片，为了方便统一控制，建议在所有WAIT卡片中使用变量，这样只需修改SET卡片中的值，即可控制所有WAIT卡片的BPM。

变量定义全局有效，SET卡片可以放在任意位置。变量名区分大小写，以字母、中文或下划线开头，之后允许字母、中文、数字和下划线。同名定义、未定义变量、自指或互指都会报错。

修改变量名时，如果其他数值字段引用了原名称，会询问是否需要同步重命名。

点击带双向箭头的等号按钮，可以切换卡片为SLIDE模式。这个模式会多出滑动条，和控制滑动条的值：`MIN`最小值，`MAX`最大值，`STEP`步长。

- MIN必须小于MAX，STEP必须大于零且不超过整个区间，所有结果必须是有限数。
- 从MIN开始按STEP取值，不超过MAX。
- 最多允许10000个间隔。

### Loop: 多选替换

长按卡片或手柄进入多选，选中需要处理的卡片，再点击批量替换按钮。在`将选中的`选择PLAY或WAIT并填写匹配条件，在`替换为`填写需要修改的字段，最后点击“替换”。替换只作用于已选的且满足全部条件的卡片。

| 字段 | 匹配条件 | 替换内容 |
| --- | --- | --- |
| PLAY的AWAIT/BLOCK | NONE表示忽略，其他值要求一致 | NONE表示保持原样，其他值替换模式 |
| PLAY的Sample选择 | 白底忽略，灰底要求该编号未选中，蓝底要求该编号已选中 | 白底保持原样，灰底取消该编号，蓝底选中该编号 |
| PLAY的振动 | 开启“匹配振动”后才检查指定的开关状态 | 开启“替换振动”后才写入指定的开关状态 |
| WAIT的value、分子、分母 | 空白表示忽略，非空时比较字段值 | 空白表示保持原样，非空时替换字段值 |
| WAIT的单位 | NONE表示忽略，其他值要求一致 | NONE表示保持原样，其他值替换单位 |

> 我力竭了。这段实在没力气写就让AI写了。如果你能帮我写那我谢谢你啊。

Sample逐编号匹配和替换，不要求整个编号集合相同。例如，匹配区将1设为蓝底、3设为灰底，其余白底，就会匹配选中1且未选中3的PLAY，不限制其他编号。替换区将1设为灰底、2设为蓝底，其余白底，就会取消1、选中2，并保留其他编号。将替换区八个编号全部设为灰底，可以清空Sample选择。

纯数字按数值比较，包含变量或运算符的字段按去掉首尾空白后的原文比较，不按计算结果匹配。

### Loop: 格式参考

JSON和自制格式都可以表达相同内容。以下格式参考大多是给AI看的，我觉得你（亲爱的用户）掌握自制格式就够了，至于怎么掌握呢，直接把格式参考发给AI让AI教你就行了。

#### JSON格式

Loop使用JSON数组表示，数组中的每个对象对应一张卡片。数组顺序就是卡片顺序；PLAY和WAIT按此顺序执行，SET作为全局定义解析，不参与播放计时。下面的示例定义120BPM的速度，在Sample 1和Sample 3之间各等待半拍，每轮共一拍。

```json
[
  {"type":"set","name":"base","value":100},
  {"type":"set","name":"tempo","value":"base+20","min":60,"max":240,"step":1},
  {"type":"play","mode":"await","samples":[1],"vibration":true},
  {"type":"wait","value":"tempo","unit":"bpm","numerator":1,"denominator":2},
  {"type":"play","mode":"await","samples":[3],"vibration":false},
  {"type":"wait","value":"tempo","unit":"bpm","numerator":1,"denominator":2}
]
```

对象的字段名不得重复，不接受规定之外的字段。字段名和字符串使用双引号；布尔值使用不带引号的`true`或`false`。以下示例均采用标准JSON写法，字段名、类型、模式和单位统一使用小写。

##### PLAY对象

```json
{"type":"play","mode":"await","samples":[1,3],"vibration":true}
```

| 字段 | 类型 | 必填 | 规定 |
| --- | --- | --- | --- |
| `type` | 字符串 | 是 | `"play"` |
| `mode` | 字符串 | 是 | `"await"`或`"block"` |
| `samples` | 整数数组 | 是 | 编号从1开始，不得重复；允许空数组 |
| `vibration` | 布尔值 | 否 | 是否振动，默认`false` |

`samples`中的Sample同时触发。`await`触发后立即继续，`block`等待其中最长的Sample结束后继续。Sample编号不接受变量或表达式，确认导入时编号必须存在于当前Sample列表中。只振动的卡片写为：

```json
{"type":"play","mode":"await","samples":[],"vibration":true}
```

旧版的单个`sample`字段仍可导入，例如`{"type":"play","mode":"await","sample":1}`。`sample`与`samples`不得同时出现；转换输出统一使用`samples`数组。

##### WAIT对象

```json
{"type":"wait","value":"tempo","unit":"bpm","numerator":1,"denominator":2}
```

| 字段 | 类型 | 必填 | 规定 |
| --- | --- | --- | --- |
| `type` | 字符串 | 是 | `"wait"` |
| `value` | 数字或表达式字符串 | 是 | 求值结果大于0 |
| `unit` | 字符串 | 是 | `"bpm"`或`"ms"` |
| `numerator` | 数字或表达式字符串 | 是 | 求值结果大于或等于0 |
| `denominator` | 数字或表达式字符串 | 是 | 求值结果大于0 |

等待时间以毫秒计算。单位为`bpm`时，时长为`60000/value*numerator/denominator`；单位为`ms`时，时长为`value*numerator/denominator`。因此，`120BPM`的`1/2`和`250ms`的`1/1`均表示250ms。

##### SET对象

```json
{"type":"set","name":"tempo","value":"base+20"}
```

| 字段 | 类型 | 必填 | 规定 |
| --- | --- | --- | --- |
| `type` | 字符串 | 是 | `"set"` |
| `name` | 字符串 | 是 | 变量名，遵循后文的命名与引用规则 |
| `value` | 数字或表达式字符串 | 是 | 变量的数值定义 |
| `min` | 数字或表达式字符串 | 否 | 滑动条下限 |
| `max` | 数字或表达式字符串 | 否 | 滑动条上限 |
| `step` | 数字或表达式字符串 | 否 | 滑动条步长 |

`min`、`max`、`step`必须同时出现或同时省略。省略时显示普通SET；提供时显示SLIDE，卡片类型仍是`set`，不使用`"type":"slide"`。

```json
{"type":"set","name":"tempo","value":"base+20","min":60,"max":240,"step":1}
```

#### 自制格式

自制格式以行为单位，一行表示一张卡片，字段之间使用英文逗号。空行忽略，字段首尾允许空白；表达式直接书写，不加引号。下列三个命令分别对应JSON的PLAY、WAIT和SET对象，字段含义及数值约束相同。

```text
play,mode,samples
wait,value,unit,numerator,denominator
set,name,value
set,name,value,min,max,step
```

`play`必须有3个字段，`wait`必须有5个字段，`set`必须有3个或6个字段。不能省略必填字段，也不能只提供部分滑动条参数。逗号属于格式分隔符，不是表达式运算符。

PLAY的`samples`字段使用`+`连接多个编号，以末尾的`~`表示振动。例如，`play,await,1+3~`同时触发Sample 1、Sample 3和振动；`play,block,1+3`同时播放这两个Sample并等待较长者结束；`play,await,~`只振动。这里的`+`是Sample分隔符，不进行算术求值。

以下文本与前面的完整JSON示例等价，可以直接粘贴到编辑Loop中使用：

```text
set,base,100
set,tempo,base+20,60,240,1
play,await,1~
wait,tempo,bpm,1,2
play,await,3
wait,tempo,bpm,1,2
```

#### 数值与表达式

WAIT的`value`、`numerator`、`denominator`，以及SET的`value`、`min`、`max`、`step`均为数值字段。JSON中可直接填写数字，也可填写表示数字、变量或数学表达式的非空字符串；自制格式直接填写对应文本。所有求值结果必须为有限数，不接受除以零或溢出的结果。

表达式支持十进制整数、小数、科学计数法、变量、括号和`+`、`-`、`*`、`/`。一元正负号优先于乘除，乘除优先于加减，同级二元运算从左向右计算。除法不执行整数截断，`1/2`为0.5；乘法必须显式使用`*`，不能写成`2(tempo+10)`。不支持函数、幂、取模或表达式内赋值。

| 表达式 | 含义 |
| --- | --- |
| `tempo+10` | 变量tempo的值加10 |
| `(base+20)*2` | 先加20，再乘2 |
| `60000/tempo` | 将tempo对应的BPM换算为一拍的毫秒数 |
| `-offset` | 取变量offset的相反数 |
| `0.5` | 小数常量 |
| `1e3` | 科学计数法，等于1000 |

变量只能用于数值字段。Sample编号、模式、单位、变量名和布尔值不执行表达式求值。表达式中的空格不影响算术解析；本文的标准示例不在运算符周围添加空格。

#### 变量定义与引用

变量名区分大小写，没有保留字，以字母、中文或下划线开头，之后允许字母、中文、数字和下划线；不得包含空格或运算符。`tempo`、`Tempo`、`速度`和`速度_2`是四个不同的合法名称。

每个变量在同一个Loop中只能定义一次。SET全局有效，允许引用后面才出现的定义，但引用链必须最终得到一个有限数值。下面的定义有效，a的值为121：

```text
set,a,b+1
set,b,120
```

自指`set,a,a+1`、互指`set,a,b`与`set,b,a`，以及更长的循环引用均无效。SET不读取上一轮或上一次输入的同名旧值，因此不能用自指表达式实现累加。

#### 滑动条参数

滑动条参数必须满足`min<max`及`0<step<=max-min`。档位为`min+k*step`，其中k为从0开始的整数，档位不得超过max，实际间隔数不得超过10000。如果区间不能被step整除，不额外补入max。例如`min=0`、`max=10`、`step=3`对应0、3、6、9四个档位。

三个参数可以引用其他变量，但不得直接或间接依赖当前SET自身。手动输入的value不必位于某个档位，也不会被强制限制在范围内；超出范围时保留原值并提示，滑块显示在最近端点。输入的表达式及其变量引用保持原文，只有用户操作滑动条时，value才写为对应档位的纯数字。

#### 解析、转换与应用

字段名、卡片类型、模式和单位的关键字不区分大小写；变量名保留大小写。建议统一使用本文示例中的小写关键字，以便阅读和交换。

转换只改变表示形式及规范化输出，不改变卡片排列，不把表达式替换为计算结果。确认应用前检查字段、变量和数值约束，失败时保留原Loop。播放还会检查Sample是否就绪及整轮时长，整轮必须在20ms至120秒之间。

Loop文本只保存卡片及其参数，不包含音频文件和音量配置。分享时应另行约定Sample编号与音频的对应关系。

## 细节提示

### 测BPM时手抖了

测速保留最近16个有效点，按平均值计算。如果新间隔相对历史中位数偏离超过20%，先暂存，暂时显示TAP。如果接下来回到原节奏，就按相邻间隔的平均值修复异常间隔。

### 如果没有WAIT，Loop时长可能为0

AWAIT模式的PLAY不会阻塞。如果所有PLAY都是AWAIT，同时没有WAIT，Loop就没有时长，导致无法播放

### 播放时修改不会立即生效

热渲染修改将在下一轮Loop生效。

### Loop格式不记录音色

Loop格式里只保存Sample编号，不含音频文件。如果你使用的是自定义Sample，分享Loop时要说明每个编号对应什么声音。

### 附赠一个Amen Break的Loop
```text
set,tempo,140,100,200,1
play,await,1+7~
wait,tempo,bpm,2,4
play,await,1+7~
wait,tempo,bpm,2,4
play,await,3+7~
wait,tempo,bpm,2,4
play,await,7
wait,tempo,bpm,1,4
play,await,3
wait,tempo,bpm,1,4
play,await,7
wait,tempo,bpm,1,4
play,await,3
wait,tempo,bpm,1,4
play,await,1+7~
wait,tempo,bpm,1,4
play,await,1~
wait,tempo,bpm,1,4
play,await,3+7~
wait,tempo,bpm,2,4
play,await,7
wait,tempo,bpm,1,4
play,await,3
wait,tempo,bpm,1,4
```

## 自行编译

当前工程使用JDK 17、Gradle 8.13、Android SDK 36和Build Tools 36.0.0。最低支持API 27，targetSdk为34。

安装好对应环境后，在仓库根目录执行：

```sh
gradle --no-daemon testDebugUnitTest assembleDebug
```

GitHub Actions的`Source checks and debug APK`会检查源码、执行单元测试并生成Debug APK；`Build ezBPM APK`使用仓库配置的签名生成正式APK。模拟器回归测试通过`Backend emulator acceptance`手动触发。

自行构建Release时需要配置自己的签名。更详细的测试步骤见[TESTING.md](docs/TESTING.md)，验收说明见[BACKEND_ACCEPTANCE.md](docs/BACKEND_ACCEPTANCE.md)。

## 反馈

发现问题可以提[Issue](https://github.com/iqonli/ezBPM/issues)，请附上应用版本、Android版本、复现步骤。

QQ群：743278470，你可以报告错误、交流Loop和寻求帮助

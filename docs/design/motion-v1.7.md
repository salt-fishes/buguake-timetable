# 动效升级 · v1.7 开发方案

> 版本：v1（2026-09-27）
> 前提：v1.6.1 已交付贴纸风视觉与 `AppMotion` 动效中枢；本方案**不改视觉语言**，只补交互物理
> 调研对象：`AndroidLiquidGlass-kmp/`（Kotlin Multiplatform · Compose 的 Liquid Glass 效果库 + Catalog Demo）
> 状态约束：minSdk 26 / compileSdk 36 / compose-bom 2024.06.00；**不引入任何新依赖**

---

## 一、结论先说

`AndroidLiquidGlass-kmp` 里真正值得学的**不是玻璃**，而是它在玻璃下面那层**交互物理**：

1. **一个可交互元素 = 一个连续值 + 一组派生量**（`DampedDragAnimation`）：位置、速度、按压进度、
   形变全从一个 value 派生，而不是几个 `animateFloatAsState` 各跑各的弹簧靠 `delay` 对齐。
2. **形变由真实速度驱动**（`scaleX /= 1 - clamp(velocity*0.75, ±0.2)`），且速度本身再过一条弹簧平滑。
3. **按压保持到落位**（`release()` 里先 `snapshotFlow` 等位置收尾，再解除按压）。
4. **过冲只作用于位移/形变，不作用于透明度**（`ControlCenterContent` 用两条派生曲线：
   允许越界的 `enterProgress` 驱动位移，钳位副本驱动 alpha）。
5. **触点跟手 + 硬投影方向/长度**（`InteractiveHighlight` + `LiquidButton` 的 `tanh` 饱和跟手）。
6. **光照方向接传感器**（`UISensor` 加速度计 EMA → `HighlightStyle(angle = gravityAngle)`）。

而它所有的**模糊 / 折射 / 色差 / 内阴影 / 半透明叠层**恰好是 v1.6 刚从我们代码里退役的东西
（见 `ui/theme/Glass.kt` 注释），一律不学——贴纸风是「实色面 + 墨线 + **硬**投影」，
柔光与模糊会把「纸」变回「玻璃」。

**关键可移植性**：以上六条全是**纯 Compose**（spring + `graphicsLayer` + `drawBehind`）实现，
不依赖 backdrop 库、不依赖 API 33 的 `RuntimeShader`。**minSdk 26 不受影响，零新依赖。**

我们的进度并不落后：`ThemeReveal`（抓图 + 圆形遮罩揭示 + 副作用只跑一次）在思路上比
LiquidGlass 的同类做法更完整。本方案是**给现有动效中枢加一层物理**，不是重写。

---

## 二、七项改造

### 项 1 · 速度驱动的形变（最高价值）

**学什么** — `app/.../components/LiquidBottomTabs.kt:267-273`：

```kotlin
layerBlock = {
    scaleX = dampedDragAnimation.scaleX
    scaleY = dampedDragAnimation.scaleY
    val velocity = dampedDragAnimation.velocity / 10f
    scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
    scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
}
```

两个要点：
- **形变量 = f(实际速度)**，且饱和（±0.2）。甩得越快拉得越长，慢速拖动几乎无形变——物理直觉正确。
- **X/Y 增益不等（0.75 / 0.25）**：机械动画会等比形变，手绘是「沿运动方向拉长、垂直方向压扁」
  的不对称形变。这个不对称本身就是「手绘感」的来源，与贴纸的调性完全同源。

还有个容易漏掉的关键细节 —— **速度本身要再平滑一次**（`DampedDragAnimation.kt:129-136`）：
`updateVelocity()` 把已动画的 value 位置喂给 `VelocityTracker` 算出瞬时速度，再把
**这个速度值交给另一条弹簧**（`velocityAnimation.animateTo(targetVelocity, velocityAnimationSpec)`）
收敛。直接用瞬时速度会让形变跟着帧抖动而抖。**必须照抄这层平滑。**

**现状** — `ui/AppShell.kt:750-794`：`pillStretchX/Y` 用 `tween(70)` 写死 `1.24 / 0.76`，
只在「预备」分支跑一次，且靠 `delay(45)` 与位置弹簧对齐；拖动落位（`fromDrag`）直接跳过拉伸。

**改成** — 新增 `ui/theme/StickerMotion.kt`：

```kotlin
/**
 * 速度形变：贴纸沿运动方向被拉长、垂直方向被压扁。
 * X/Y 增益刻意不等——机械动画等比形变，手绘是不对称的。
 * [velocity] 必须是**已平滑**的速度（见 StickerDrag.velocity），直接用瞬时速度会抖。
 */
fun GraphicsLayerScope.stretchByVelocity(
    velocity: Float,
    gainAlong: Float = 0.75f,
    gainAcross: Float = 0.25f,
    limit: Float = 0.20f,
) {
    scaleX /= 1f - (velocity * gainAlong).coerceIn(-limit, limit)
    scaleY *= 1f - (velocity * gainAcross).coerceIn(-limit, limit)
}
```

**落点** — 底栏胶囊（`AppShell.kt:814-817`）、课程块（`TimetableScreen.kt:1249-1253`）、
周滑杆滑块（`WeekSnapSlider.kt:223-231`，现在是 `drawBehind` 画的圆，改成外层 `graphicsLayer` 缩放）。

**顺带补一个细节** — LiquidGlass 拖动时整条底栏会向运动方向轻推
（`LiquidBottomTabs.kt:88-95`，`4dp * fraction.sign * EaseOut(|fraction|)`）。
我们的悬浮岛可以照做：拖动中整岛横移 ≤4dp，与胶囊拉伸合成「整块被带动」的体感。

**验收** — 快速甩胶囊可见拉伸、慢速拖动几乎无形变；松手形变收尾与位置弹簧**同源**，
不再需要 `delay(45)` 硬对齐（删掉它）。

---

### 项 2 · 按压保持到落位

**学什么** — `DampedDragAnimation.kt:93-106`：

```kotlin
fun release() {
    animationScope.launch {
        awaitFrame()
        if (value != targetValue) {
            val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
            snapshotFlow { valueAnimation.value }
                .filter { abs(it - valueAnimation.targetValue) < threshold }
                .first()      // ← 位置弹簧接近收尾前，不解除按压
        }
        launch { pressProgressAnimation.animateTo(0f, ...) }
        launch { scaleXAnimation.animateTo(initialScale, ...) }
    }
}
```

元素**带着按压力飞向落点，落定瞬间才回弹**——这一下就是「有质量」的来源。

**现状** — `ui/timetable/TimetableScreen.kt:1222-1227`：`pressScale` 目标值
`if (pressed || isDragging) 0.97f else 1f`，`onDragEnd` 立刻把 `isDragging` 置 false，
于是**松手瞬间块就复原、落位动画随后才开始飞**——两者脱节。

**改成** — 引入「落位中」这一态：拖拽落位期间维持按压力，等位置弹簧到位再释放。

```kotlin
/** 等位置弹簧接近目标（阈值按量程比例取，与 LiquidGlass 同源）。 */
private suspend fun awaitSettle(value: () -> Float, target: Float, range: Float) {
    val threshold = range * 0.025f
    snapshotFlow(value).filter { abs(it - target) < threshold }.first()
}
```

`pressScale` 目标值改为 `if (pressed || isDragging || settling) 0.97f else 1f`，
`settling` 由落位协程在 `animate` 返回后清掉（并加超时兜底，避免不收敛时永久按住）。

**验收** — 拖动课程块到落点松手：块保持按压态飞过去，落定瞬间回弹；
不再出现「先复原、再自己飞」的割裂。

---

### 项 3 · 方向性按压 + 非对称收尾

**学什么** — 两处：
- `DampedDragAnimation.kt:37-40`：X / Y 用**不同阻尼**的弹簧（0.6 / 0.7）收尾。
- `LiquidButton.kt:71-87`：用 `atan2(offset.y, offset.x)` 取触点方向，
  **沿触点方向的分量**决定 X/Y 各自的形变量——按下哪一角，就是那一角被压下去。

单靠「X/Y 不同阻尼」在 3% 形变量级上视觉差异太小（0.97→1 只有 0.03 量程），
所以这两条要**合起来用**：**方向性形变提供可感的主体，非对称阻尼提供回弹的「手作感」**。

**现状** — 课程块按压是单条 `animateFloatAsState(0.97f, bouncy())`，等比缩放，
像「整块被压扁」，不像「一角被按住」。

**改成** — `AppMotion` 新增一对（命名与「按下去」这件事绑定，不要新造第三条通用弹跳规格）：

```kotlin
/** 按压形变 X：过冲稍大，负责「歪一下」。 */
fun <T> squishX(): FiniteAnimationSpec<T> =
    if (enabled) spring(dampingRatio = 0.60f, stiffness = Spring.StiffnessMedium) else snap()

/** 按压形变 Y：收尾略快，与 X 错拍 = 手作感（同 `bouncy()`，但 X/Y 分家）。 */
fun <T> squishY(): FiniteAnimationSpec<T> =
    if (enabled) spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium) else snap()
```

按压处理：以触点相对块中心的归一化偏移取 `atan2` 方向，
近手侧压缩 `1 - 0.015 * |cos|` / `1 - 0.015 * |sin|`，远手侧等量拉伸；松手用 `squishX/squishY` 分头收尾。
**总形变 ≤ 3%**（见 §四不采纳清单）。

**落点** — `TimetableScreen.kt:1222-1253` 的 `pressModifier` / `scaleModifier` 合并成一个
方向性 `graphicsLayer`；`WeekSnapSlider` 滑块按压同理（滑块较小，量级减半）。

**验收** — 按住课程块左下角：左下角先陷、右上角略翘，松手有一次极轻微的歪斜回正；
按中心则接近等比。幅度克制到「看得出、说不清」。

---

### 项 4 · 越界阻尼（rubber-band）

**学什么** — `app/.../utils/ProgressConverter.kt`：

```kotlin
val Default = ProgressConverter { progress -> (1f - exp(-abs(progress))) * progress.sign }
```

拉出边界后位移按指数饱和：越拉越沉，但**永远拉得动**。

配套的编排纪律在 `ControlCenterContent.kt:83-94`：**两条派生曲线**——
`enterProgressAnimation`（允许 <0 或 >1）驱动 `translationY` / 间距 / 缩放；
`safeEnterProgressAnimation`（钳在 0..1）驱动 `alpha` 和 blur。
**过冲只作用于位移与形变，绝不作用于透明度。**

**现状** — 三处都是硬钳（撞墙）：
- 底栏胶囊 `AppShell.kt:857`：`.coerceIn(0f, (TAB_LABELS.size - 1).toFloat())`
- 周滑杆 `WeekSnapSlider.kt:99-100`：`weekAt()` 内 `.coerceIn(first, last)`
- 课程块拖拽：落点由绝对坐标算，网格外直接不入槽

**改成** — 新增阻尼函数，**只作用于「展示位置」，真源仍钳在合法范围内**；
松手时真源落到最近合法槽位，视觉上就是橡皮筋回弹。

```kotlin
/** 越界阻尼：超出 [limit] 后位移按指数饱和——越拉越沉，松手弹回。 */
fun rubberBand(over: Float, limit: Float): Float =
    limit * (1f - exp(-abs(over) / limit)) * sign(over)
```

周滑杆额外收益：现在「甩得快会滑过目标刻度再吸回」（`WeekSnapSlider.kt:115-130`），
但**拖到第一周/最后一周之外毫无反馈**；加阻尼后两端有「拉住」的体感。

**透明度纪律** — 课程块拖拽落位时，位置可过冲（软弹），但 `blockAlpha` 与描边不跟着过冲：
`blockAlpha` 继续走 `AppMotion.effects()`（时值缓出，天然单调）。
`AppMotion` 已有 `monotonic()` 承担「不许过冲」的职责，本项是它的**同属性双派生**场景延展。

**验收** — 周滑杆往两端外拖：越拉越沉、松手弹回，不再「贴着边不动」；
课程块拖出网格：有可见的外拉位移，落位时弹回。

---

### 项 5 · 触点跟手的硬投影（「捏起贴纸」）

**学什么** — 两个技巧合成：
- `InteractiveHighlight.kt`：触点位置用 spring 跟随（`positionAnimation.snapTo` + 松手 `animateTo` 回起点），
  `pressProgress` 驱动强度——**高光跟着手指走，但有弹簧滞后**。
- `LiquidButton.kt:71-87`：`translationX = maxOffset * tanh(0.05 * offset.x / maxOffset)`
  ——小范围跟手灵敏，拉远了位移**饱和**，元素不会跑飞。

**现状** — `TimetableScreen.kt:1350-1358`：硬投影固定在 `Offset(2.dp, 2.dp)` 偏移，
完全不随按压/拖动变化；卡片只是「平面被缩放」，没有厚度。

**改成** — 按住并小幅移动时：
1. 本体做 `tanh` 饱和跟手位移（`k ≈ 0.05`），松手弹回原位；
2. **硬投影向手指反方向偏移并加长**（2dp → 最长 5dp），偏移量与长度 ∝ `pressProgress`；
3. 松手时投影先弹回（略滞后于本体）——滞后就是「厚度」的视觉证据。

**贴纸化关键** — **不画白光高光**（那是玻璃语言）。把「光」翻译成**硬投影的方向与长度**：
投影被拉长 + 偏移 就是「贴纸被捏离纸面」的全部证据，且完全落在「实色面 + 墨线 + 硬投影」的语汇内。

**落点** — `TimetableScreen.kt:1343-1360` 的 `drawBehind` 块（`drawRoundRect(shadowColor, Offset(2,2), ...)`）
改为读状态的 lambda；触点偏移用 `ui/theme/StickerMotion.kt` 里的
`rememberTouchOffset(scope)`（spring 跟随 + 归一化到 ±1）。

**适用范围** — 先只做课程块（触点信息最自然）。`StickerCard` 等静态卡片可后续按需接入。

**验收** — 按住课程块小幅晃动：贴纸本体轻微跟手、硬投影反方向摆动并变长；
松手投影先落定、本体随后回正。

---

### 项 6 · 投影方向跟随手持倾角（可选，默认关）

**学什么** — `app/src/androidMain/.../UISensor.kt`：加速度计读数做 **EMA（α = 0.5）** 平滑，
取 `atan2(y, x)` 得重力角度；`ControlCenterContent.kt:97-106` 把它接给
`HighlightStyle.Default(angle = uiSensor.gravityAngle)`——**光照方向交给传感器**。

**贴纸化** — 硬投影方向 = 基准 45° + 倾角，限幅 **±6°**，偏移长度不变（2dp）。
手机倾斜时，课表页所有贴纸的投影**一致地**微动——纸面是一张真实平面，光在房间里。

**纪律（必须全部满足）**
- **默认关闭**：`ScheduleSettings` 新增 `motionTilt: Boolean = false`，
  设置页「外观」组加「纸面受力」开关，文案说明「手机倾斜时投影会随之微动（耗电略增）」。
- **仅课表页前台注册**：`DisposableEffect` 进入注册 / 离开 `unregisterListener`，不做常驻。
- `AppMotion.enabled == false` 时**不注册**（尊重系统「动画时长缩放」）。
- 限幅 + EMA 双保险，避免手抖导致投影跳变。
- 加速度计**无需权限**，但属后台传感器，须遵守上面的注册范围。

**验收** — 开启后倾斜手机：投影方向一致微动、幅度克制；退出课表页后
`dumpsys sensorservice` 可见监听已注销；关闭开关后完全无监听。

---

### 项 7 · 单真源收敛（其他项的地基）

**学什么** — 整个 `DampedDragAnimation` 的**结构**：一个 `value` 是唯一真源，
`progress / velocity / pressProgress / scaleX / scaleY` 全是 getter。没有第二个可写状态。

**现状** — `ui/AppShell.kt:736-753` 的底栏有**八个**状态变量
（`pillPos / dragging / settledByDrag / dragToken / settleNonce / grabDx / pillStretchX / pillStretchY`），
互相追赶；文件里 732-735 行的注释记录的正是这种结构出过的 bug
（「拖动中一旦发生重组，手指写的就是被丢弃的旧状态对象，画面停在起点」）。
`WeekSnapSlider.kt:86-93` 与课程块拖拽各有一套手写状态机。

**改成** — 抽出 `ui/theme/StickerDrag.kt`，移植 `DampedDragAnimation` 骨架并裁到贴纸所需：

```kotlin
/**
 * 贴纸拖拽的单一物理真源：位置、速度、按压进度、形变全部由它派生。
 * 学自 AndroidLiquidGlass-kmp 的 DampedDragAnimation——一个 value + 一组 getter，
 * 从结构上消灭「状态改了但画面没动」这类 bug。
 */
class StickerDrag(
    private val scope: CoroutineScope,
    initial: Float,
    private val range: ClosedRange<Float>,
    private val visibilityThreshold: Float,
    initialScale: Float,
    pressedScale: Float,
    private val onDragEnd: StickerDrag.() -> Unit,
) {
    val value: Float           // 位置（槽位 / 周 / 比例）——唯一真源
    val velocity: Float        // **已平滑**的归一化速度 → 项 1 形变来源
    val pressProgress: Float   // 0..1 → 项 5 投影长度 / 按压形变
    val scaleX: Float          // 非对称收尾（项 3）

    fun press()                       // 按下：速度追踪器复位 + 三条弹簧起手
    fun release()                     // 松手：先 awaitSettle 再解除按压（项 2）
    fun updateValue(v: Float)         // 跟手（拖动逐帧）
    fun animateToValue(v: Float)      // 点击 / 落位：press → animate → release 编排
}
```

**速度平滑**（照抄 `DampedDragAnimation.kt:129-136`）：`velocityAnimation` 是一条独立弹簧，
目标值是 `VelocityTracker` 对**已动画的 value** 算出的瞬时速度并按量程归一化。

**落点** — 底栏胶囊、周滑杆、课程块拖拽三处接入，各自的手写状态机删除。
底栏的 `settleNonce` 与脚本化 `tween(70)` 一并删掉（项 1 的速度形变取代它）。

**验收** — 底栏状态变量从 8 个降到 2-3 个；三处拖动行为在真机上一致（同样的跟手曲线、
同样的落位手感、同样跨槽轻震）。

---

## 三、`AppMotion` 增补

现有规格（`ui/theme/AppMotion.kt`）**全部保留不动**：`spatial` / `spatialFast` / `effects` /
`effectsFast` / `bouncy` / `monotonic` / `reveal`。本次只加两条：

| 新增 | 规格 | 用途 |
|---|---|---|
| `squishX()` | spring(0.60, Medium) | 按压形变 X（过冲稍大） |
| `squishY()` | spring(0.72, Medium) | 按压形变 Y（收尾略快，与 X 错拍） |

非规格类新增（放在 `ui/theme/StickerMotion.kt`，不进 `AppMotion`——它们是修饰符/曲线，不是 `FiniteAnimationSpec`）：

| 新增 | 形态 | 用途 |
|---|---|---|
| `stretchByVelocity()` | `GraphicsLayerScope` 扩展 | 项 1 速度形变 |
| `rubberBand(over, limit)` | 纯函数 | 项 4 越界阻尼 |
| `rememberTouchOffset()` | `@Composable` | 项 5 触点 spring 跟随 |
| `Modifier.tiltedStickerShadow()` | `Modifier` | 项 6 受倾角影响的硬投影 |

**不做的事**：不给 `bouncy()` 加 `bouncyX/Y`。`bouncy()` 继续服务图标 pop（不需要方向差异），
按压形变走独立命名的 `squishX/Y`——避免两条语义相近的规格在调用点上被混用。

---

## 四、不采纳清单（防风格漂移）

这一节和上面的改造同等重要。LiquidGlass 的**视觉**部分是我们刚退役的语言，必须明确拒绝：

| LiquidGlass 的东西 | 为什么不学 |
|---|---|
| `blur` / `vibrancy` / `lens` 折射 / 色差 / 内阴影 / 柔光高光 | 贴纸风 = 实色面 + 墨线 + **硬**投影。柔光与模糊会把「纸」变回「玻璃」，正是 v1.6 退役的东西（`ui/theme/Glass.kt` 注释） |
| SDF 折射时钟 / 放大镜 / 渐进模糊 / 自适应亮度玻璃 | 纯玻璃玩法，在贴纸语汇里没有对应物 |
| 半透明多层面板叠层 | 贴纸面不透明；叠层互相透出会破坏「贴纸压在纸上」的层次 |
| `Backdrop` / `LayerBackdrop` / `RuntimeShader` / `ShaderBrush` | 引入新库，且完整效果要 API 33+。本方案全部改造是纯 Compose，minSdk 26 不受影响 |
| ≥1.05x 的按压尺寸缩放 | 贴纸是有厚度的**纸**，不是果冻。形变一律 ≤3%，按压缩放继续 0.97 |
| 速度形变幅度按 LiquidGlass 原值（±0.2）直接套用 | 原实现形变发生在被折射的玻璃层上，视觉上被模糊吃掉一部分；贴纸上必须更克制。**起手 ±0.12，真机调**，上限 ±0.20 |

---

## 五、reduced-motion 纪律（延续现有条款）

`AppMotion.enabled == false`（系统关闭动画）时：

- 新增规格 `squishX/Y` → `snap()`。
- **速度形变完全不生效**——不是「形变小一点」，而是不形变。否则动画停住后会**残留一个歪姿**。
- **越界阻尼退化为硬钳**（`coerceIn`），不做饱和——没有回弹动画时，被拉出的位移会显得是错误状态。
- **触点跟手偏移不生效**，投影固定 2dp 偏移。
- **传感器不注册**（项 6）。
- 触感**不静默**（跨槽轻震往往是关掉动画后唯一的落位反馈）——现有纪律，保持不变。

---

## 六、实施阶段

| 阶段 | 内容 | 依赖 | 风险 |
|---|---|---|---|
| P1 地基 | `StickerDrag`（项 7）+ `stretchByVelocity`（项 1）+ `AppMotion` 增补 | 无 | 中：动底栏时容易碰坏已修好的拖动跟手（AppShell 732-735 注释是前车之鉴），必须先补真机回归 |
| P2 课表页 | 按压保持到落位（项 2）+ 方向性按压（项 3） | P1（要拿速度和 pressProgress） | 低 |
| P3 边界与触点 | 越界阻尼（项 4）+ 触点硬投影（项 5） | P1 | 中：`drawBehind` 改读状态 lambda 会引入每帧重绘，需确认低端机帧率 |
| P4 收尾 | 倾角投影（项 6）+ 设置项 + `UI_UX_DESIGN.md` §五同步 + README/官网更新记录 | P1-P3 | 低（默认关） |
| P5 验收 | 下面「七」逐条真机走查 + 低端机/高刷机各一台 | 全部 | — |

---

## 七、验收清单（真机可感）

1. 快速甩底栏胶囊：沿运动方向可见拉伸、松手不过冲过头；慢速拖动几乎无形变。
   拖动中整岛横移 ≤4dp。
2. 拖动课程块到落点松手：块**保持按压态**飞向落点，落定瞬间回弹——不再「先复原、再自己飞」。
3. 周滑杆向两端外拖 / 课程块拖出网格：越拉越沉、松手弹回，不再硬撞。
4. 按住课程块小幅晃动：硬投影反方向摆动并加长，像捏起一张贴纸。
5. 按住课程块左下角：左下角先陷、右上角略翘；按中心接近等比。幅度「看得出、说不清」。
6. 开启「纸面受力」后倾斜手机：课表页所有贴纸投影一致微动、幅度克制；
   退出课表页后监听已注销。
7. 系统关闭动画后：以上全部瞬时完成，**无残留形变 / 偏移 / 歪姿**；触感仍在。
8. 工程验收：底栏可写状态变量从 8 个降到 2-3 个；`delay(45)` 与 `settleNonce` 已删除；
   三处拖动的跟手曲线来自同一实现。

---

## 八、后续（v1.8 备选，不在本次范围）

- **贴纸开关控件**：`LiquidToggle.kt:145-156` 的旋钮在按压时**沿轨道被「抹开」**
  （`scaleX = lerp(2/3, 0.75, progress)`、`scaleY = lerp(0, 0.75, progress)`——
  压扁并沿轨道拉长，是全部组件里最有质感的一处）。目前设置页用的是 M3 `Switch`
  （`MineScreen.kt:842`），要落地需自绘「贴纸开关」组件，工作量独立，单列一版。
- 动态取色 / 主题色与倾斜投影的联动（纸面受光方向影响贴纸取色）——目前无需求，记录待议。

---

## 九、对 LiquidGlass 的致谢与许可边界

调研对象为该仓库源码（`backdrop/` 库 + `app/` Catalog Demo）。本方案**只借鉴交互物理与编排思路**
（弹簧参数关系、速度平滑、按压保持、越界饱和曲线、架构形态），
代码将按本项目风格**重写**为贴纸语汇实现，**不搬运其玻璃渲染代码**，也不引入其依赖。
仓库自带 **Apache License 2.0**（`AndroidLiquidGlass-kmp/LICENSE`）：该许可允许借鉴与再分发，
但要求保留版权声明与许可副本。若后续出现与源码逐句等价的片段，须在
`THIRD_PARTY_NOTICES.md` 中补齐归属声明——**当前方案（只借鉴物理与编排思路、代码全部重写）
不触发该条件**。实现阶段若某段代码与 LiquidGlass 高度相似，按此条补声明，不要含糊过去。

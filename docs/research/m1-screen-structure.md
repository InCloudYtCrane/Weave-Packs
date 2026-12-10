# M1 调研：资源包界面结构（MC 1.21.1 / Mojang mappings）

> 结论先行：文档里的 `ResourcePackSelectionScreen` 是 **Yarn 映射名**。本项目 `build.gradle` 用的是
> `loom.officialMojangMappings()`，实际类名是 `net.minecraft.client.gui.screens.packs.PackSelectionScreen`。
> 照着文档写 Mixin 会直接编译失败。

## 1. 相关类（同包 `net.minecraft.client.gui.screens.packs`）

| 类 | 作用 |
| --- | --- |
| `PackSelectionScreen` | 界面本体，extends `Screen` |
| `PackSelectionModel` | 左右栏的真实数据与顺序 |
| `TransferableSelectionList` | 列表控件，extends `ObjectSelectionList<PackEntry>` |
| `PackSelectionModel.Entry` | 单个资源包的**接口**，右栏/左栏各一套实现 |
| `PackSelectionModel.EntryBase` | Entry 的公共基类，持有 `Pack` |
| `TransferableSelectionList.PackEntry` | 列表行，持有 `Entry` |

## 2. 关键成员

### PackSelectionScreen

```java
private final PackSelectionModel model;
private TransferableSelectionList availablePackList;   // 左栏
private TransferableSelectionList selectedPackList;    // 右栏
private final Path packDir;
private final HeaderAndFooterLayout layout;
private Button doneButton;

PackSelectionScreen(PackRepository, Consumer<PackRepository>, Path packDir, Component title)
void init(); void populateLists(); void updateList(TransferableSelectionList, Stream<Entry>);
void updateFocus(TransferableSelectionList); void tick(); void reload();
void onFilesDrop(List<Path>);
```

### PackSelectionModel —— 顺序的唯一真相

```java
final List<Pack> selected;     // package-private
final List<Pack> unselected;   // package-private
Stream<Entry> getSelected(); Stream<Entry> getUnselected();
void commit();   // updateRepoSelectedList() + output.accept(repository)
```

两个列表是 **包级可见**，Mixin 用 `@Accessor` 即可读写。

**坑：** `updateRepoSelectedList()` 里对 `selected` 调用了 `Lists.reverse(...)` 再写回仓库。
也就是说「模型里的列表方向」与「仓库的优先级方向」是**相反**的。Profile 的 `order_index`
必须明确对齐其中一侧，否则导入导出后顺序会整体翻转。

### PackSelectionModel.Entry（可直接调用的 API）

`getId()` `getTitle()` `getDescription()` `getCompatibility()` `getPackSource()`
`isSelected()` `select()` `unselect()` `moveUp()` `moveDown()`
`canMoveUp()` `canMoveDown()` `isFixedPosition()` `isRequired()`

这组方法足够实现批量移动，**不必直接操作 `List<Pack>`**——手改列表还要自己处理
`fixedPosition`、`required` 之类的边界，官方方法已经处理好了。

### AbstractSelectionList（列表基类）

`children()`（final）、`getRowTop(int)`（protected）、`getSelected()` / `setSelected(E)`、`clearEntries()`。

## 3. 资源包的身份与路径

```java
Pack.location()  → PackLocationInfo(id, title, source, knownPackInfo)
Pack.getId()     → String
Pack.getCompatibility() → PackCompatibility(TOO_OLD | TOO_NEW | COMPATIBLE)
Pack.getPackSource()    → PackSource(DEFAULT | BUILT_IN | FEATURE | WORLD | SERVER)
```

`FolderRepositorySource` 构造文件包的 id 是 `"file/" + 文件名`（已从常量池确认：`file/\u0001`）。
所以：

```
id = "file/Faithful_32x.zip"   →  磁盘路径 = packDir.resolve(id.substring("file/".length()))
id = "vanilla"                 →  内置
```

**这就是 §3.1 里 `source_type` 的判定依据**：`file/` 前缀 → `file`；`PackSource.BUILT_IN` → `builtin`；
其余（Fabric 注册的模组包）→ `mod_builtin`。三者到 M3 接哈希时才真正分流。

## 4. 交互链路（已从字节码确认）

```
鼠标点行 → PackEntry.mouseClicked → handlePackSelection() → Entry.select()
        → PackSelectionScreen.updateFocus(list) → 重建列表
```

**重建列表会丢弃 `PackEntry` 实例**。因此多选状态必须存 `Set<String> packId`，
绝不能存行的对象引用——否则点一下，选中态就没了。

## 5. 注入方案

| 方案 | 做法 | 评价 |
| --- | --- | --- |
| **A（推荐）** | 只注入 `PackSelectionScreen` 的 `init` / `render` / `tick`，用 `@Accessor` 取 `model` 与两个 list；不替换任何原版控件 | 改动最小，原版行为不受影响，升级时只改注入点 |
| B | `@Redirect` 构造，把 list 换成子类 | Mixin 无法给第三方类凭空造子类实例，脆弱且易崩 |
| C | 整个 Screen 重写 | 迁移成本最高，违背 §6 分层约束 |

采用 A。需要的 Mixin 清单：

```
PackSelectionScreenMixin        @Accessor("model"/"availablePackList"/"selectedPackList"/"packDir")
                                @Inject(init, TAIL)      添加工具栏按钮
                                @Inject(render, TAIL)    画多选高亮 / 搜索框
TransferableSelectionListMixin  @Inject(renderSelection, TAIL)   多选高亮
                                @Inject(mouseClicked, HEAD)      拖拽起点
                                @Inject(mouseDragged, HEAD)      拖拽
PackEntryMixin                  @Inject(mouseClicked, HEAD)      Ctrl/Shift 多选拦截，可 cancel
```

## 6. 各功能的落点

| 功能 | 落点 | 做法 | 风险 |
| --- | --- | --- | --- |
| 批量上移/下移 | `Entry.moveUp()/moveDown()` | 对选中项按遍历顺序逐个调用，再 `updateFocus` | 多选块跨非连续区间时顺序会打乱，需先规范化成连续段 |
| 置顶/置底 | 同上 | 等价于 N 次 moveUp/moveDown | 大列表 O(n²)，N < 100 可接受 |
| `Alt + ↑/↓` | `PackSelectionScreen.keyPressed` | 读修饰键后走批量移动 | 需 `@Inject` 而非 `@Override` |
| Ctrl/Shift 多选 | `PackEntry.mouseClicked` HEAD | `cancel()` 掉原版单选，自己维护 `Set<String>` | 要同时处理 `Shift` 区间选择 |
| 拖拽排序 | `TransferableSelectionList.mouseDragged` | 原版**完全没有**拖拽，需从零实现命中判定与插入位置 | **工作量最大**，建议放 M1 最后 |
| 搜索过滤 | `updateList` 的 Stream 参数 | `@Redirect` 过滤 | 过滤后行数变少，但 `moveUp` 仍基于完整列表，会出现「移动了看不见的包」。**建议先做「高亮 + 滚动到匹配」，真过滤延后** |
| 冲突提示 | `init` TAIL 触发一次扫描 | 重复路径集合 + `PackCompatibility != COMPATIBLE` | 扫太慢会卡界面，应后台线程 + 缓存 |

## 7. 待实测确认（3 条）

1. `updateFocus()` 是否**必然**重建列表——决定多选状态要不要在每次点击后重新校验。
2. `moveUp()/moveDown()` 之后不手动 `updateFocus()` 能否看到变化。
3. Fabric 注册的模组内置包 `id` 的确切形态（`ModResourcePackCreator` 侧），决定 `mod_builtin` 的 `pack_key` 怎么拼。

## 8. 建议的 M1 拆分

| 子阶段 | 内容 | 验收 |
| --- | --- | --- |
| M1a | Mixin 骨架 + `@Accessor` + 工具栏按钮 + 批量上移/下移/置顶/置底 | 按钮能改顺序且游戏内可见 |
| M1b | Ctrl/Shift 多选 + 高亮 + `Alt+↑/↓` | 选中状态在被重建列表后仍保持 |
| M1c | 拖拽排序 | 拖拽与点击不冲突 |
| M1d | 搜索（先高亮）+ 冲突提示 | 性能不劣化到可感知 |
## 9. M1a 实装记录

已实现：

| 文件 | 作用 |
| --- | --- |
| `PackSelectionScreenMixin` | 唯一注入点：`init` TAIL 挂按钮、`repositionElements` TAIL 重排、`updateFocus` HEAD 记录焦点列 |
| `ScreenWidgetsAccessor` | 绕过 protected 泛型 `addRenderableWidget`，直接写 `renderables`/`children`/`narratables` |
| `PackEntryAccessor` | 取出 `PackEntry.pack`（列表行不暴露 Entry） |
| `PackToolbar` | 四个按钮，不接触 Mixin，点击只回传 Action |
| `PackOrderActions` | 用 `Entry.canMoveUp/moveUp` 实现置顶/置底（单步移动后来交给拖拽，对应按钮已删除） |

设计取舍：

- **不手改 `model.selected`**。官方 `move(int)` 已处理 `fixedPosition`、`required` 等边界，自己删改列表会漏。
- **刷新走 `updateFocus(list)`**。原版点击后就是这条路径，复用它比自己调 `populateLists` 安全。
- **按钮加入三个列表后幂等重建**。窗口尺寸变化会重新 `init`，先 remove 再 add，避免按钮重复累积。

待游戏内确认：

1. 工具栏纵向位置（`WEAVEPACKS_TOOLBAR_MARGIN = 22`）是否压到列标题，需要看一眼再调。
2. `updateFocus()` 是否真的重建列表——若不重建，移动后不会立即刷新，需要改用 `populateLists`（private，得加 `@Invoker`）。
3. 左栏/右栏切换焦点时，工具栏是否作用到了预期的列。
## 10. M1a 验收结论（游戏内实测）

全部通过：

| 项 | 结果 |
| --- | --- |
| 工具栏位置 | 竖排于右栏右侧空白区，不压标题 / 拖放提示 |
| 手柄渲染 | 行右端 2×3 点阵（后来从左缘改到右端，见上表），不压图标、不压滚动条 |
| 手柄选中 | 蓝色描边 `#7FB3FF` + 点阵转黄 `#FFD166` |
| 手柄隔离 | 点手柄不触发原版启用/禁用切换 |
| 按钮灰度 | 按选区首尾计算 `canMoveUp`/`canMoveDown` |
| 实际移动 | 顺序改变，且刷新即时 |

实现要点补充：

- 行矩形没有公共 getter，必须在 `render` 里把 `top/left/width/height` 存进 `@Unique` 字段供 `mouseClicked` 使用。
### `updateFocus()` 不是刷新 API（踩过的坑）

真实实现：

```java
public void updateFocus(TransferableSelectionList list) {
    TransferableSelectionList other = (list == selectedPackList) ? availablePackList : selectedPackList;
    this.changeFocus(ComponentPath.path(other.getFirstElement(), other, this));
}
```

它的语义是**把键盘焦点移到另一栏**，并且对另一栏调 `getFirstElement()`。当另一栏为空时直接抛 `IndexOutOfBoundsException`——本项目曾因此在多选后点工具栏时崩溃过一次。

真正负责刷新的是 `EntryBase.move()` 末尾的 `onListChanged.run()`。我们在此基础上仍显式调一次 `populateLists()`（`@Invoker`）作为保险，冗余重建的代价只是重排一遍行。

**教训**：从字节码里看到某方法附近有 `setSelected`/`populateLists` 就推断它是刷新入口，是错的。得把整个方法读完再下结论。
### 顺序相关的两个标志（容易混淆）

| 标志 | 含义 | 1.21.1 客户端资源包里的实际取值 |
| --- | --- | --- |
| `required` | 不能取消勾选（不能移出右栏） | 默认包 = true，Fabric 模组包 = true，内置包 = false |
| `fixedPosition` | 位置锁定，不能上下移动 | **没有任何一个包为 true** |

`EntryBase#canMoveUp/canMoveDown` 只检查**邻居**是否 `fixedPosition`、以及是否到达列表端点，不检查自身。既然 1.21.1 无人设 `fixedPosition`，移动的唯一限制就是列表两端。

`required` 只影响勾选，不影响顺序——「默认」包出现在最底部是 `defaultPosition = BOTTOM` 的结果，不是不可移动。

M2/M3 的 `order_index` 因此可以正常记录所有包；仅当遇到 `fixedPosition`（其它版本或 mod 注册）时才需要锚点处理。
## 11. 行交互接管（M1a 后续）

原版把 32×32 图标切成四块热区，并把移动箭头画成覆盖在图标上的精灵：

```
dx = 鼠标x - 行左缘（悬停在图标上时）
能选中            → 启用
dx < 16           → 禁用
dx > 16, dy < 16  → 上移
dx > 16, dy > 16  → 下移
```

这套交互误触率高、且与本模组的工具栏重复，因此整体接管：

| 位置 | 现行为 |
| --- | --- |
| 行的右端 14px（再让开 8px，见下） | 手柄：选中 / Ctrl 加选 / Shift 连选；**只有右栏的行才有** |
| 左端 32px 图标 | 无修饰键 = 启用↔禁用；带修饰键 = 只改选区 |
| 行内其它位置 | 选中（焦点仍交给原版） |

**手柄让开滚动条。** `TransferableSelectionList` 把滚动条画在 `getRight() - 6` 处，横跨行最右边的
6 个像素；行本身是满宽的，所以贴右缘的手柄会被压住，那一小段还会被滚动条抢走点击。
现在手柄的绘制与热区一起右缩 `GRIP_INSET = 8`（6px 滚动条 + 2px 空隙）。
固定让开而不是「有滚动条才让」——否则包一多手柄就整体左移，位置会跳。

**左栏不给手柄。** 未启用的资源包排在哪里，对资源加载优先级没有任何影响，
让它们可拖只会让人以为拖动能改变什么。判定就一句 `entry.isSelected()`（右栏 = 已启用）。
拖拽的唯一入口是手柄，所以左栏也顺带失去了拖拽。

配套的三处注入：

- `@Redirect` 拦 `GuiGraphics.blitSprite`，按精灵身份吞掉 `MOVE_UP/DOWN` 及其高亮版（保留 `SELECT/UNSELECT`，它们与新行为一致）
- `@Inject` 到 `PackEntry.mouseClicked` HEAD + `cancel()`，用上面的规则完全替代原版热区
- `@Inject` 到 `TransferableSelectionList.renderSelection` HEAD + `cancel()`，去掉原版白框（与自绘蓝底重复且更刺眼）

**风险**：`blitSprite` 的签名与精灵字段属于内部实现，跨 MC 版本最易失效。若将来要跟多个版本，重写整个 `Screen` 反而更稳。

## 12. 选区与按钮状态（M1b 前修）

两个实测出来的问题：**选区能跨两栏**、**启用/禁用后按钮不刷新**。

### 12.1 选区只能属于一栏

原来的 `PackSelectionState` 只记 `packId` 集合，不记「这些包在哪一栏」，左栏 Ctrl 加选几个、再去右栏 Ctrl 加选几个，就得到一份跨栏选区。此时「置顶」「置底」都没有确定语义——包会跨栏乱跳。

规则收紧为：**选区永远属于一个列表**。状态层提供两个入口，区别只在换栏时要不要清空：

| 方法 | 换栏时 | 用途 |
| --- | --- | --- |
| `focusOn(list)` | 清空选区与 Shift 锚点 | 用户点击行、原版切焦点 |
| `setFocusedList(list)` | 保留选区 | 批量启用/禁用后，选区跟着包搬到新栏 |

### 12.2 按钮状态必须在三条路径上都重算

`active` 只是渲染时读的字段，没人改它就一直停在旧值。现在三处触发：

| 时机 | 触发方式 |
| --- | --- |
| 选区变化（点击 / Ctrl / Shift） | `PackSelectionState` 的 `onChange` |
| 批量操作完成（移动 / 启用 / 禁用） | `apply()` 末尾显式调 `refreshButtons()` |
| 单包点图标启用/禁用 | `state.requestRefresh()`（该路径 `cancel` 了原版 `updateFocus`，没人会替我们刷新） |

第三条是最容易漏的：`cancel` 掉原版处理后，原先承担「顺手刷新」的调用也一起没了。

### 12.3 `updateFocus` 的参数是被点击行自己那一栏

`PackEntry.mouseClicked` → `handlePackSelection()` 里调 `screen.updateFocus(this.parent)`，传的就是该行所属列表，**不是**另一栏。所以 12.1 的「换栏清空」不会在点图标后误清选区。

## 13. 拖拽排序（M1c）

### 13.1 事件为什么接在列表上

行的 `mouseDragged` 是 `GuiEventListener` 的默认空实现——**没有方法体可注入**（Mixin 只能注入目标类自己声明的方法）。真正被调用的是列表这一层：

```
MouseHandler → Screen.mouseDragged
  → ContainerEventHandler.mouseDragged   // 要求 isDragging() 且 button==0
    → getFocused().mouseDragged(...)     // 焦点 = 列表（点击时被 setFocused）
      → AbstractSelectionList.mouseDragged
        → AbstractContainerWidget.mouseDragged → getFocused().mouseDragged(...)  // 焦点 = 行，空实现
        → 否则处理滚动条拖动（scrolling 标志）
```

点击之所以能让列表拿到拖拽事件，是因为 `ContainerEventHandler.mouseClicked` 命中子元素后会 `setFocused(child)` 并 `setDragging(true)`。

因此注入点是 **`AbstractSelectionList`**（背包、合成书等所有列表共用）。两处都先按 `isPendingOn(this)` 做身份过滤，否则会吃掉其它界面的拖拽。

### 13.2 拖拽期间不移动列表

每调一次 `Entry.move()` 都会走 `onListChanged.run()` → `populateLists()` → **所有行对象重建**。拖拽过程中一旦重建，行对象作废，后续 `mouseDragged` 拿到的是旧对象，拖拽立刻断掉。

所以拖拽期间只更新状态、画提示线，**松手时一次性落位**：

1. 按下手柄 → 记 `packId` + 该行的 `top/height/index`，进入「待拖拽」
2. 位移超过 4px → 进入拖拽；由鼠标 y 换算插入位置 `slot`
3. 松手 → `target = slot > from ? slot - 1 : slot`，用 `moveUp()/moveDown()` 连调 `|target - from|` 次

连调 N 次会触发 N 次全量重建。包数量在几十这个量级，可以接受；要优化得给 `EntryBase.move(int)` 加 `@Invoker` 一次传完整 delta（它本身就是 `remove` + `add(index + delta)`，天然支持跨步）。

### 13.3 落点提示：撑开一个空位

画法改过两次，前两次都错：

| 版本 | 问题 |
| --- | --- |
| 两行之间的细线 | 提示太弱，几乎看不见 |
| 在目标行上画白块 + `cancel()` | **把目标位置那个包整个盖掉了**——它直接消失，像是被删了；白块的右边框正好压在列表自己的边框上，看起来像没画 |

现在的做法是**撑开一个真实的空位**，而不是盖住：

```
target = slot > from ? slot - 1 : slot

被拖的行：     平移 (target - from) × 行高，落到空位上
from < i ≤ target：整体上移一格
target ≤ i < from：整体下移一格
```

被拖的那一行**整个不画**，空位里只留白色占位块（填充 + 描边）。原本要掉位置的包被推开，内容完整可见。

试过的第三种画法是「把被拖的行平移到空位上、压在白块上面」，结果是行内容和白块叠在一起：图标盖住白块左半、文字压在白块边上，整体像两块东西错位拼接。

### 13.3.0 占位块必须画在屏幕层，不能画在行里

画在 `PackEntry.render` 的 HEAD 里有个死结：资源包行的图标是 **32×32，比行高还高**，会溢出到下一行；描述文字也有同样的溢出。于是上一行溢出的像素会盖住下一行里画出来的占位块——实测白框的上边框只在右段可见，左段被上一行的图标和文字吃掉了。

改成在 `AbstractSelectionList.renderWidget` 的 **TAIL** 画，位置由 `getRowTop(target)` + `itemHeight` 算出来：

- 画在最后 → 没有任何东西能盖它
- 用列表自己的行几何 → 和行槽位永远对齐，不用手算偏移
- 行整体在可视区外就跳过 → 不碰 scissor，避免关掉别人的裁剪

代价是要给 `AbstractSelectionList` 加一个 accessor（`getRowTop` 和 `itemHeight` 都是 `protected`）。

**踩坑（崩溃过一次）**：第一版注入的是 `PackSelectionScreen.render`——那个类**根本没有重写 `render`**，继承的是 `Screen.render`。Mixin 找不到目标方法时不是静默跳过，而是 `InvalidInjectionException` 让**整个类的转换失败**，于是点「选项」进界面时直接崩。教训：`@Inject` 的目标方法名必须先用 `javap` 确认声明在哪个类里；继承来的方法不能从子类的 mixin 注入。

### 13.3.1 平移必须用 pose，不能改 `top` 参数

`render(graphics, index, top, ...)` 的 `top` 只是参数，原版整行绘制都写死在坐标上，改它不会移动任何画出来的东西。正确做法：

```java
graphics.pose().pushPose();
graphics.pose().translate(0.0F, shift, 0.0F);
// ... 原版渲染 ...
graphics.pose().popPose();
```

已验证 `GuiGraphics.fill` 读的是 `this.pose.last().pose()`，`blitSprite` 同理——所以自绘元素和原版内容会一起平移，不会出现「文字动了、图标没动」。

推入的 pose 在 `render` 的 TAIL 里配对弹出，用一个 `@Unique boolean` 记录，避免重复弹出。

### 13.3.2 被拖的行只负责「不画」

拖动时若 `index == from`，直接在 HEAD 里 `cancel()`，这一行在画面上消失——空位在列表里是真实存在的（其余行已经让开），不需要它再画任何东西。

### 13.3.3 拖拽位置换算用的是按下时的几何

行在拖拽中会平移，但 `slot` 只由 `mouseY` 和按下时记录的行顶边算出，不依赖行当前的位置。所以不会出现「空位移动 → 鼠标下的行变了 → 空位又移动」的抖动。

### 13.4 按钮改为自绘图标

原版 `Button` 只有文字渲染器，放图标得塞空字符串再在外面盖一层，而且它的九宫格纹理配 20×20 的小方块显得笨重。改为继承 `AbstractWidget` 自绘：

- 图形用字符串数组描述（`'#'` 为实心像素），逐格 `graphics.fill`。改形状不用碰资源文件，也不用管纹理图集和 GUI 缩放
- 两组按钮之间留 6px 空隙：上面管顺序，下面管启用状态
- 文字没有消失，挪到 `Tooltip` 与旁白里——按钮的可访问性不能因为去文字而退化

## 14. M2 配置档

### 14.1 顺序不落盘

JSON 里的 `order_index` 只是给人看的：它就是数组下标。读的时候按它排序一次（手改过的文件可能乱序），写的时候按下标生成。**不把它存进 `PackRef`**，否则「列表顺序」和「order_index」会有两份真相，迟早不一致。

### 14.2 还原顺序不能靠 `moveUp()`

每调一次 `Entry.move()` 都会 `onListChanged.run()` → `populateLists()`。按目标顺序还原 20 个包需要上千次重建，界面直接卡死。

改法是拿到 `PackSelectionModel.selected/unselected` 两个底层列表（`@Accessor`），按目标 key 顺序**一次排好**，再 `updateRepoSelectedList()` + `populateLists()`。启用状态仍然走 `select()/unselect()`——它们带有 `required` / `fixedPosition` 判断和高对比度开关的副作用，不能绕过。

实测确认：`populateLists()` 直接按 `selected` 的顺序建右栏，**没有** `Lists.reverse`。反转只发生在 `updateRepoSelectedList()`（那是给游戏用的优先级列表）。

### 14.3 重名检测不能用 `Path.equals`

Windows 上 `Path.equals` 大小写不敏感，`Alpha.json` 与 `alpha.json` 会被判成同一个文件，于是「重名」检测失效、直接覆盖。必须比较**文件名字符串**：完全相同 = 覆盖保存，仅大小写不同 = 重名，拒绝。

### 14.4 界面为什么用独立 Screen 而不是下拉框

下拉框要自己处理弹出层、滚动、点外部关闭、键盘导航，而这里的操作（应用 / 保存 / 删除）本来就需要"选中 + 确认"。全屏列表反而更清楚，代码也少得多。

## 15. 只在运行时才炸的两类 Mixin 错误

构建全绿不代表 Mixin 能应用。下面两类都是「`gradlew build` 成功，进游戏才崩」，且崩的是**整个类**而不是某个功能：

| 错误 | 触发原因 | 症状 |
| --- | --- | --- |
| `InvalidInjectionException` | `@Inject(method = "render")` 指向了一个**继承来**的方法（`PackSelectionScreen` 没有重写 `render`） | 打开那个界面时崩溃 |
| `AbstractMethodError` | 访问器接口的方法名与 mixin 里的私有辅助方法**重名** | 打开那个界面时崩溃 |

第二条的机理：Mixin 把接口的抽象方法合并进目标类，而私有方法不能实现接口方法，于是类里同时存在抽象声明和私有实现，调用时直接 `AbstractMethodError`。

### 15.1 加新注入时的检查清单

1. `@Inject` 的方法必须**声明在目标类自己身上**：`javap -p <类> | Select-String "<方法名>"`。继承来的不行。
2. 访问器方法用与私有方法不同的前缀（本项目：访问器用 `weavepacks$screen*`，私有辅助用 `weavepacks$*`）。
3. 字段访问器和 `@Invoker` 的名字同样要确认字段/方法存在。

### 14.5 单步移动按钮已删除

有了拖拽，「上移 / 下移」两个按钮就是纯粹的冗余：拖拽能直接表达落点，按钮只能表达「挪一格」，而且多选时语义还不确定。工具栏收成四个：**置顶 / 置底 / 启用 / 禁用**。（后来「配置档」也从页脚挪进来，成为第五个、单独一组，见 §16.3。）
## 16. 页脚的「应用 / 取消」（M2 补）

用户的原话：「原版这个界面搞错了连反悔的余地都没有，而且每完成一次加载完会回到上一级菜单」。

### 16.1 原版为什么没有「反悔」

从字节码读出来的完整链路：

| 位置 | 行为 |
| --- | --- |
| `pack` 行的点击 → `EntryBase.toggleSelection()` | 改 `model.selected/unselected`，**当场** `updateRepoSelectedList()`（写进仓库的 selected 列表），再 `onListChanged`（重建列表） |
| `EntryBase.move(int)`（上移 / 下移 / 拖拽排序） | 只改列表 + `onListChanged`，**不**写仓库 |
| `PackSelectionScreen.onClose()` | `model.commit()` + `closeWatcher()` |
| `PackSelectionModel.commit()` | `updateRepoSelectedList()` + `output.accept(repository)` |
| `OptionsScreen.applyPacks(repo)`（就是那个 `output`） | `options.updateResourcePacks(repo)` + `setScreen(this)` ← **切界面在这里** |
| `Options.updateResourcePacks(repo)` | 重算 `options.resourcePacks` / `incompatibleResourcePacks`，`save()`，列表有变化时 `minecraft.reloadResourcePacks()` |

所以：

1. **Esc 也会应用**。`Screen#keyPressed` 走 `onClose()`，而 `PackSelectionScreen#onClose` 被重写成 commit，没有任何「放弃」分支。
2. 「回到上一级」不是 `onClose` 干的，而是 `output` 回调里的 `setScreen`。想「应用但留在原地」，就不能调 `commit()`，得自己复刻它的两半、只漏掉 `setScreen`。
3. 顺序改动在 commit 之前**没有**落到仓库，而启用 / 禁用**已经**落了。所以「取消」如果只还原界面列表，就是假还原——必须连仓库一起写回。

### 16.2 「取消」还原到什么

还原目标 = **上一次点「应用」时的状态**；一次都没点过，就是刚打开界面时的状态。

- 快照在 `init` 的 TAIL、任何人动 model 之前拍，存两份 id 顺序（右栏 / 左栏）。
- 应用成功后重拍一次，于是「应用 → 乱改 → 取消」回到应用后那一刻，而不是回到刚打开。
- 还原三步：先 `unselect()` 掉多出来的（`canUnselect()` 天然挡住 required 的默认包 / 模组包），再 `select()` 回缺的，最后按快照重排两个列表。`select/unselect` 是按 `Pack#getDefaultPosition()` 插的，位置不保证对，所以第 3 步不能省。
- 重排用 `PackReorder`（稳定排序，未知包排到最后），一次排序代替上千次 `moveUp()`。

### 16.3 页脚那一行怎么排

页脚是 `HeaderAndFooterLayout` 里的一个 `FrameLayout`，它的子元素按 `align(0.5f, 0.5f)` 居中。原版往这个框里塞了一个 `LinearLayout.horizontal().spacing(8)`，里面是「打开资源包文件夹」和「完成」。

目标顺序是 **打开文件夹 / 取消 / 应用 / 完成**——新加的两个要插进原版那两个**中间**。这恰好是 `LinearLayout.addChild` 做不到的：它只是 `wrapped.addChild(child, 0, nextChildIndex++)`，只能往后追加；而 `GridLayout` 靠 `CellInhabitant.column` 知道每格在第几列，那个字段是 `final`，想插队就得重建它的内部对象。为两个按钮这么干不值得。

于是反过来做：**不放进那一行，自己算坐标**。四个按钮本来等高（20）、同宽，而 y 在原版那行排完之后已经有了，读一下 `打开文件夹.getY()` 就行，不用去猜 `HeaderAndFooterLayout` 的页脚高度：

```
总宽 = 4 × 按钮宽 + 3 × 8
x0  = (screenWidth - 总宽) / 2
第 i 个按钮的 x = x0 + i × (按钮宽 + 8)
```

**为什么这要放在 `repositionElements` 的 TAIL**：原版 `arrangeElements()` 会把行内那两枚按钮重新摆一遍，HEAD 里设的坐标会被它盖掉；TAIL 是这一轮排版里最后说话的位置。

**怎么找到原版那两枚按钮**：`HeaderAndFooterLayout.visitChildren` 遍历三个 `FrameLayout` 的直接子元素（不递归），页眉那行也是 `LinearLayout`，靠「这一行里有没有 `Button`」区分——页眉里是两个 `StringWidget`。找到后行内顺序就是「打开文件夹」「完成」。

**宽度**：`(width - 16 - 8×(n-1)) / n`，上限 110。原版的 150 是给「一行只放两个」留的：四个 150 加间距要 624，在最常见的 640×360（1920×1080 开 3 倍 GUI）下左右只剩 8 像素。

**为什么只有四个**：「配置档」原来钉在左下角 `(4, height-27)`，和居中的行必然打架；塞进同一行又会把每个按钮压到 90 以下——中文「打开文件夹」还撑得住，英文 `Open Pack Folder` 就开始被截。所以配置档改成**图标按钮挪进上面那条工具栏**：工具栏本来就是「点一下做件事」的图标区，性质一致，而且不占页脚。图标画的是**两张错位叠放的卡片**（「好几套配置」），11×9 的像素网格里，人像剪影和单张卡片都会糊成一坨，只有「两圈边框」这种只要边缘信息的形状立得住。

**还有一个坑**：`Screen#init(Minecraft, int, int)` 有个 `initialized` 标志，**第二次调用不会重跑 `init()`，只 `repositionElements()`**。所以「配置档界面返回资源包界面」不会重复挂控件；而宽度和坐标每次 `repositionElements` 都要重算。

### 16.4 「取消」为什么要调 `onClose()`

还原完直接 `onClose()`，不自己 `setScreen`：原版的「完成」按钮就是调它，它负责 commit + 关目录监听 + 通过回调切回上一级。此时 model 已经是还原后的样子，那次 commit 写回去正好等于撤销；一次都没改过时它是空操作（`options.resourcePacks` 没变，不会触发重载）。

### 16.5 重载资源不会弄坏列表图标

「应用」会触发资源重载，但列表里的图标是 `DynamicTexture`：`TextureManager#reload` 对每个已注册纹理调 `reset()` → `load(resourceManager)`，而 `DynamicTexture.load()` 是**空实现**，纹理原样保留。所以不需要清 `packIcons` 缓存——少一个可能出错的点。

### 16.6 数据包界面会受影响吗

`PackSelectionScreen` 只有两个构造点：`OptionsScreen`（资源包）和 `CreateWorldScreen`（新世界的数据包）。后者传的仓库不是 `minecraft.getResourcePackRepository()`，所以「应用」只做 `updateRepoSelectedList()`——写 options、重载资源都无从谈起，父界面自己会去读仓库。判断依据是**仓库对象是否同一个**，不是界面标题。

## 17. 配置档界面（M2 美化）

第一版是「一列原版 Button + 一个输入框」，能用但很糙。现在的结构：

```
          资源包配置档
   共 3 套 · 点一行切换，点 ▼ 看包序
  ────────────────────────────────
  ┌ 原版列表底图（半透明，带滚动条）──┐
  │ 生存向        启用 24 · 关闭 6  ▼ × │
  │ 原版体验      启用 12 · 关闭 18 ▼ × │
  └──────────────────────────────┘
            提示 / 报错 / 成功（按状态换色）
                  [   返回   ]
```

**这个界面只负责「挑一个用」**。「保存当前配置」是一枚书签图标按钮，放在**资源包界面**的工具栏上
（和置顶/置底/启用/禁用/配置档并列），点开是一个输入名字的对话框。理由：保存是对**当前这套排列**
做的事，在资源包界面顺手就能做；跑到配置档列表里再存，等于先离开现场。

### 17.1 为什么用 `ObjectSelectionList` 而不是自己摆按钮

自己摆要重新实现滚动、裁剪、键盘导航、滚动条，还得在窄窗口下手算行位置；而
`ObjectSelectionList`（原版资源包列表的基类）已经全给了，还自带原版那张列表底图
（`MENU_LIST_BACKGROUND`）和上下分隔线。行内容再用 `Entry#render` 自绘，想画什么画什么。

关键参数：

| 项 | 值 | 原因 |
| --- | --- | --- |
| 面板宽 | `min(400, width-40)` 居中 | 行宽再大只是把文字拉散 |
| 行宽 | `面板宽 - 28` | 右边留 12 px 给滚动条 |
| 行高 | 26 | 名字一列、统计一列还排得开 |
| `centerListVertically` | `false` | 默认会垂直居中，只有两行时会飘到中间 |

### 17.2 一行的构成

| 位置 | 内容 | 热区宽 |
| --- | --- | --- |
| 左 | 配置档名（超长用 `plainSubstrByWidth` 截断，免得压到统计数字上） | — |
| 中右 | `启用 N · 关闭 M` | — |
| 右 | 倒三角 `▼`（展开时变 `▲`，整行也提亮） | 18 px |
| 最右 | `×` | 18 px |
| 整行 | 悬停高亮 `0x26FFFFFF`，展开时 `0x1EFFFFFF`，行底一条 `0x1AFFFFFF` 分隔线 | — |

### 17.3 删除为什么要二次确认

配置档存的是整个左栏 + 右栏，删掉重建很费事。所以 `×` 第一下只把这一行切成「待确认」：
整行泛红、统计文字变成「再点一次删除」，第二下才真删。此时点行的**其它位置**是取消，
不是应用——否则「想反悔」的那一下反而会把配置切换掉。同时只有一行能处在待确认状态
（`ProfileList#armed`），不然屏幕上会出现好几块红。

### 17.4 应用之后走不走

- **正常情况下立刻回资源包界面**：那里才看得见结果，停在原地像没生效。
- **只有「配置档里有、本机找不到」的包数 > 0 时留在原地**，并用警告色写明跳过了几个。
  这种情况必须让人知道少了什么，悄悄退回去等于骗人。

### 17.5 保存对话框为什么是独立 Screen

`SaveProfileScreen` 是一个完整的 `Screen`：背景压暗 + 居中 300×132 面板 + 输入框 + 保存/取消。
按下工具栏上的书签图标时 `setScreen` 过去，取消/保存后 `setScreen(packScreen)` 回来。

为什么不学配置档列表页那样「在界面里自绘一层」：

- 资源包界面（`PackSelectionScreen`）**没有在自己身上声明** `mouseClicked` / `charTyped` /
  `mouseScrolled`，它们继承自 `AbstractContainerEventHandler`。Mixin 往继承来的方法里注入
  是不干净的（等于改所有子类），所以拦不住点击。
- 把模态框做成控件注册进 `children` 又会和列表抢点击顺序：`ContainerEventHandler` 按
  `children()` 顺序分发，列表在前就永远吃不到。

做成 Screen 之后，事件分发、键盘焦点、Esc 全归原版管，只需要重写 `renderBackground` 把
背景画成一块面板。代价是看不到底下那张列表——所以背景压得比较暗。

配置档列表页自己那个界面能自绘，是因为它本来就是 `Screen` 的子类，方法随便重写。

### 17.6 倒三角展开资源包顺序

点 `▼` 会在**那一行正下方**弹出一块面板，列出这个配置档的加载顺序（已启用按顺序编号，
再列未启用的），能滚轮翻页，行被滚出视野时自动收起。

- **不做成行内展开**：`AbstractSelectionList` 一个列表只有一个 `itemHeight`，行高是常量。
  要让某一行变高，得改 `getRowTop` / `getRowBottom` / `getMaxPosition` / `getEntryAtPosition`
  这一整套排版算式，等于重写列表。弹出面板借用「绝对坐标」绕开了这一点。
- **位置**：行下方 2 px；放不下就翻到行上方；再放不下就贴屏幕底边。
- **点击**：面板打开时，点面板内部算操作它，点外面只是收起面板并**吞掉这次点击**——
  否则收起的那一下会顺手把配置档应用掉。
- **滚轮**：只有指针在面板上才滚面板内容；在列表上则滚列表，面板跟着行走。

### 17.7 其它细节

- 保存 / 删除后只 **重刷列表条目**（`setProfiles`），不 `rebuildWidgets()`：后者会丢滚动位置和展开状态。
- 工具栏现在六个按钮：置顶 / 置底 │ 启用 / 禁用 │ 配置档 / 保存。最后两个不分组（中间不留额外空隙），
  因为它们是一对：一个进列表挑，一个把当前状态存进去。

## 18. 语言文件整块失效的那次事故

症状：配置档界面上的标题、副标题、空状态全部显示成 `weavepacks.profile.title` 这种原始 key，
而同屏的「返回」是中文——说明原版语言没问题，是我们 mod 的 `assets/` 根本没被加载。

原因：一度为了「少一个前置」把 Fabric API 依赖删了。mod 的资源包是由 Fabric API 的
`fabric-resource-loader-v0` 挂进资源管理器的，删掉之后：

```
[Render thread/INFO] (Minecraft) Reloading ResourceManager: vanilla, high_contrast, programmer_art
```

已启用资源包里没有任何 mod 的包（正常应该有一个叫 `fabric` 的聚合包）。日志里没有报错，
语言文件本身也完全合法——这类问题只能靠「日志里缺了什么」而不是「报了什么错」来定位。

结论：**带 `assets/` 的 Fabric 模组不能去掉 fabric-api 依赖**。`environment: "client"` 仍然可以保留
（它只影响加载器在服务端跳过这个模组），两者不冲突。
- `setProfiles` 故意**不重置滚动条**：删掉一条之后停在原地比被弹回顶部舒服；只有保存后才显式 `scrollToEnd()`。
- 名字撞车时不弹窗，直接在模态框输入框下面写「已存在同名配置档，保存会覆盖它」。
- 保存后 `scrollToEnd()`：新配置档按名字排序可能落在底部，滚过去才能看见它真的加上了。
- **必须重写 `repositionElements()`**：`Screen#init(Minecraft,int,int)` 的 `initialized` 标志让第二次调用只走 `repositionElements`，不跑 `init()`。不重写的话，拉大窗口后整个界面留在旧坐标上。实现里只改坐标和尺寸（`weavepacks$layout()`，与 `init()` 共用），不 `rebuildWidgets()`——后者会清掉正在输入的名字。
## 19. 位置固定的包不参与排序

默认包、Fabric Mods 聚合包、服务端下发的包在列表里是钉死的：它们要么不能取消，要么位置固定。
原版用两个标记表达这件事，语义上略有区别，但对排序来说是一回事：

| 标记 | 来源 | 典型 |
| --- | --- | --- |
| `isFixedPosition()` | `PackSelectionConfig.fixedPosition` | 默认包（永远最后加载） |
| `isRequired()` | `PackSelectionConfig.required` | 默认包、模组聚合包、服务器包 |

统一按 `isFixedPosition() || isRequired()` 判定为「钉死」，四处一起收口：

1. **行上不画手柄**，手柄热区也不响应——抓不到就不可能拖
2. **拖拽落点夹取**：落点越过钉死的行时，夹到它前面（向下）或后面（向上）。
   原版的 `move()` 只按步数挪，不检查中间有没有墙，所以必须自己夹
3. **置顶 / 置底**：过滤掉钉死的包再执行；选区全是钉死的包时按钮置灰
4. **还原配置档**：`PackReorder.pinToBottom` 在所有排序之后把这些包按原相对顺序挪到末尾

第 4 条是重点。配置档可能来自另一台机器，里面记的序号对钉死的包纯属偶然；
照搬过来会把默认包排到某个资源包前面——而游戏不按这个顺序加载（默认包永远最后）。
顺序一旦分成「界面显示的」和「实际生效的」两份，用户看到的每一个包的位置都是假的。

代价是：钉死的包在配置档里的位置信息被忽略，只保留启用状态。
这也正好是「备份不导出内置包文件本体」那条策略的同一思路——这些包属于环境，不属于配置。

## 20. 配置档页：列表 / 导出 / 导入合成一屏

导出原本是独立的一屏（`ExportScreen`），已删除。理由：导出必须先选一套配置档，而选配置档的地方
就是这张列表；分两屏等于让用户把同一份列表看两遍，还得记住刚才点的是哪一套。

**每一行右端三个热点**，从右往左：

| 位置（行右端起） | 图标 | 动作 |
| --- | --- | --- |
| -24 … -6 | × | 删除（两段式，第一次变「再点一次删除」） |
| -46 … -28 | ↓ | 导出这一套 |
| -68 … -50 | ▼ | 展开该套的资源包顺序 |

删除永远在最外侧（离内容最远、误点概率最低），导出贴着它，▼ 靠内——它和名字左边的
「启用 N · 关闭 M」属于同一组信息。点行体仍然是「应用」。

**页脚三个按钮**：导入备份 / 打开配置档文件夹 / 返回。

### 20.1 面板而不是新 Screen

列表页有内容，所以导出与导入都做成同屏面板：整屏压暗 + 居中面板 + 描边。
面板内的行（候选文件、备份里的配置档）是自绘的，用行矩形做命中判定；
面板里的动作按钮用原版 `Button`，靠 `visible` 切换。

点击分派顺序：面板开着时，点在面板外一律收起且吞掉这一下（不让它顺手触发底下的行）；
点在面板内先判行，没落行再交给 `super.mouseClicked` 派发给按钮。
这个顺序不能反——反过来按钮会先吃掉点击，行永远选不中。

### 20.2 导入按扩展名分两条路

| 扩展名 | 语义 | 交互 |
| --- | --- | --- |
| `.json` | 一份配置档（配置档目录里那个格式） | 直接收下，重名自动改名成「名字 (2)」 |
| `.db` | 一份备份，可能有多套 | 先进「挑配置档」面板，默认全选，勾选后导入 |

候选文件同时扫 `config/weavepacks/imports/` 与 `exports/`：刚导出的备份想直接再导进来验证一遍，
是很自然的一步，不该逼用户先手动挪文件。导入目录不存在时自动创建。

读 `.db` 时**只读 `profiles` 与 `profile_items` 两张表**（`SqliteFileReader#tables(Set)`）：
带文件本体的备份可能几百 MB，整份读进来既慢又占内存，而表是独立的 b-tree，跳过一张就是不走那棵树。

### 20.3 还原资源包文件

勾上「还原资源包文件」（默认开）时，导入会把备份里的文件本体写回 `resourcepacks/`：

- 备份存的是「包内相对路径 + 内容」，不是原始压缩包，所以**重新打一个 zip**。
  这不影响匹配：`sha256-content-v1` 只看路径、大小、内容，不看压缩参数与条目顺序，
  重打包出来的包哈希必然与备份里记的一致（有单测守着这条）
- 写完**再算一次哈希校验**。不一致就删掉并报出来——放一个"看起来在、实际对不上"的包进去，
  用户下次打开只会看到配置档莫名其妙少一个包
- 撞名不覆盖：同名且内容相同 = 本来就有，跳过；同名但内容不同 = 换 `名字 (2).zip`
- 落盘后由原版自己的目录监听器接管：`PackSelectionScreen` 里有 `Watcher`，
  轮询到改动后 `ticksToReload = 20`，约一秒后 `reload()`（`findNewPacks` + 重建列表），
  新包自动出现在左栏，不需要重启游戏

带文件的备份可能几百 MB，所以这一步走后台线程，面板显示「正在导入并还原文件…」。

## 21. 版本无关的匹配（结构指纹）

### 21.1 为什么内容哈希不够

`sha256-content-v1` 是**字节身份**，它能跨「改名、重压缩、zip ↔ 文件夹」，因为这三件事字节不变；
但版本升级字节必变。于是：

- 用户自己更新了一个资源包，自己的配置档当场少一个包——不需要别人给他发备份
- 别人给一份配置档，他的包版本和你不一样，匹配全灭

`ProfileService.apply()` 原本就是一张 `packKey → Entry` 的哈希表，查不到就记一笔 missing。
问题不在哈希选错，而在于只有这一层。

### 21.2 四档匹配

`core/profile/PackMatcher`，置信度递减：

| 档 | 判据 | 说明 |
| --- | --- | --- |
| `EXACT` | 内容哈希相同 | 静默 |
| `SAME_FILENAME` | 文件名相同、内容不同 | 升级资源包最常见的形态就是同名覆盖 |
| `SAME_NAME` | `PackNames` 归一后相同 | `Faithful_32x_1.21.1.zip` → `..._1.21.4.zip` |
| `STRUCTURE` | `PackShape` 相似 ≥ 0.85 | 名字也改了的版本更新 |

先跑完全部 EXACT，再跑后面的档：确定的先敲下来，模糊档就不会去抢已经对上的包。

### 21.3 名字归一化为什么必须保守

`PackNames` 只做两件事：切掉**尾部看起来像版本号**的片段、把分隔符与大小写抹平。

- 切的是 `v1.2`、`1.21.1`、`(v2.0)`、`[1.21.1]` 这类带点的或 `v` 开头的序号
- **不切**裸数字：`Pack 2` 和 `Pack 3` 是两个包，不是两个版本
- **不切** `32x` / `64x`：同一个作者的两种分辨率是两套包，名字只差一个数字

归一化一旦贪心，就会把不是一个包的条目并到一起。那种错误比匹配不上严重得多——用户会看到自己的排序
莫名其妙套到了别的包上，还找不到原因。

### 21.4 结构相似只能当线索

`32x` 与 `64x` 的路径集合往往完全相同，相似度也是 1.0。所以第四档加了区分度检查：
第一名必须比第二名高出 0.15 才算清晰胜出，否则整条进 `ambiguities`，由界面报出来让人点。

同理，本地有两个 `pack.zip`（`resourcepacks/` 允许子目录）时，第二档只能报歧义。

### 21.5 硬规则

- **歧义不猜**
- **模糊匹配只搬顺序与启用状态，绝不碰文件本体**：不拿备份里的旧文件覆盖新版本，
  也不因为「名字像」就认定是同一个包去改它
- 一个本地包只能被一个配置档条目认领（`usedCandidates`），否则两条记录会抢同一个包

### 21.6 顺序还原必须用匹配后的 key

`reorder()` 原本用 `keyOf(pack.getId())`（本地内容哈希）去配置档的顺序表里查。模糊命中的包哈希对不上，
会被排到末尾——位置还原就白做了。所以 `resolve()` 产出一张 `配置档 key → 本地 key` 的映射，
同时喂给 select/unselect 与 reorder。

### 21.7 界面

- 应用后只要出现模糊匹配 / 缺失 / 歧义，就**留在配置档页**把情况写在状态栏，不再直接跳回资源包界面。
  跳走等于把这些信息吞掉，用户只会觉得配置档坏了
- 导入完成时先算一遍「本地缺几个包」，不用等到应用才发现
- 导出表单只有一种产物：`.db`。不勾「包含文件本体」时它就是纯顺序备份，几十 KB，
  和当初设想的「顺序 JSON」等价；早年那版一度同时提供 `.json` 导出，等于多一套导入分支、
  多一套报错、多一处界面取舍，收益只是「人能直接读」，已取消
- 导出带文件本体的备份后，面板报「其中 N 个包自带 LICENSE / N 个包里没有许可证文件」。
  判断依据是包里有没有 `LICENSE*` / `COPYING*` 这类文件（`BackupFile.of` 已经在识别），不去解析条款，
  也不附带建议：界面只陈述能确定的事实，判断留给用户

### 21.8 指纹怎么走

| 载体 | 字段 |
| --- | --- |
| 配置档 JSON（内部存储） | `enabled[]` / `disabled[]` 里可选的 `pack_shape` |
| `.db` 备份（对外格式） | `profile_items.pack_shape` 列 |

两处都是**可选**：老文件没有这一项照样能读，只是少一次第四档匹配。
`.db` 的列在读取端用 `optionalIndexOf` 取，缺列返回 -1 而不是抛异常。

### 21.9 指纹是元数据

结构指纹不含任何资源内容，只描述「有哪些路径」，所以一份不勾文件本体的 `.db` 只有几 KB，却能让对方机器上
不同版本的同一个包被认出来——这正是「不用传文件也能跨版本匹配」的关键。模组本身不提供上传、下载、分享码。


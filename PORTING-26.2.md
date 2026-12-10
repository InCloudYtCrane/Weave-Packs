# Weave Packs → Minecraft 26.2 移植记录

> 源版本：**1.21.1**（`../weavepacks`）
> 目标版本：**Minecraft 26.2** / Fabric Loader 0.19.3 / Fabric API 0.161.1+26.2 / Loom 1.19.7 / Java 25
> 这份记录对应 `FABRIC-PORTING-NOTES.md` 的「移植到下一个版本」流程，重点写**这次和 1.20.1 那次完全不同的地方**。

---

## 0. 一句话结论

52 个源文件里改了 **14 个**、新增 **2 个**（`AbstractContainerWidgetMixin`、`PackDragHandler`），`core` 层一行没动，**业务逻辑零改动**，全部是渲染层 / 输入层 / 屏幕层的 API 适配。

但别被「只改了 13 个文件」骗了：**1.21.1 → 26.2 不是一次普通升级，是渲染架构换代**。
中间隔着 1.21.2 ~ 1.21.11、26.1，共 12 个版本；26.x 还把整个 GUI 从「立即模式绘制」改成了「先收集渲染状态，再统一提交」。

| 层 | 目录 | 改动 |
|---|---|---|
| 核心逻辑 | `core/**` | **0 行**（76 个单测全绿） |
| UI 工具 | `client/ui/**` | 只换类型名 + 把拖拽落点逻辑从 mixin 抽成 `PackDragHandler` |
| 注入层 | `client/mixin/**` | **主要工作量**：12 个 mixin 全部要过一遍（删 1 个、加 2 个） |
| 屏幕层 | `client/profile/**` | 渲染/输入方法名全改，逻辑不动 |

---

## 1. 开工前先搞清楚的一个事实：26.2 的游戏 jar **不再混淆**

1.20.1 那次为了在没有 Gradle 的环境里验证语法，得自己用 ASM 把 `client.jar` 从 obf 重映射成 Mojang 名（见主笔记第 5 节）。

**26.2 不需要了**：`client.jar` 里的类名就是 `net.minecraft.client.gui.screens.packs.PackSelectionScreen` 这种可读名字（class 文件版本 69 / Java 25）。
于是「手工编译链」退化成三步：

1. 下 `client.jar` + 版本 json 里那 131 个库 jar（gson、joml、guava 等）凑 classpath
2. `javac --release 25 -cp <那些 jar> -d out <全部源码>`
3. 单测：`junit-platform-console-standalone` 直接跑

顺带一提：**没有 mappings 版本漂移问题**了，Mojang 官方名就是唯一名字。

---

## 2. 工程配置

```properties
minecraft_version=26.2
loader_version=0.19.3
loom_version=1.19.7
fabric_api_version=0.161.1+26.2
```

- `build.gradle`：`release = 25`、`JavaVersion.VERSION_25`
- `fabric.mod.json`：`depends.minecraft = 26.2`、`java >= 25`、`fabricloader >= 0.19.3`
- `weavepacks.client.mixins.json`：`compatibilityLevel = JAVA_25`（sponge-mixin 0.17.x 支持到 JAVA_25，已确认枚举里有这个常量）

---

## 3. 版本 API 差异清单（1.21.1 vs 26.2）

这次实际撞到的全部差异，可以直接当「1.21.x → 26.x」的检查表：

| # | API | 1.21.1 | 26.2 | 处理方式 |
|---|---|---|---|---|
| 1 | GUI 绘制入口 | `GuiGraphics` | **`GuiGraphicsExtractor`**（类名 + 语义都变了） | 全量替换类型 |
| 2 | 屏幕渲染 | `render(GuiGraphics,int,int,float)` | **`extractRenderState(GuiGraphicsExtractor,int,int,float)`** | 重写方法名，`super.render` → `super.extractRenderState` |
| 3 | 背景 | `renderBackground(...)` | **`extractBackground(...)`** | 同上 |
| 4 | 控件渲染 | `renderWidget(...)` | **`extractWidgetRenderState(...)`** | 自定义按钮跟着改 |
| 5 | 文字 | `drawString` / `drawCenteredString` | **`text` / `centeredText`** | 参数表不变，只换名字 |
| 6 | 列表行 | `render(GuiGraphics,int index,int top,int left,int w,int h,int mx,int my,boolean hovered,float pt)` | **`extractContent(GuiGraphicsExtractor,int mouseX,int mouseY,boolean hovered,float a)`** | 行几何从 `getX/getY/getWidth/getHeight` 取；index 用 `children().indexOf(this)` |
| 7 | 输入事件 | `(double x, double y, int button)` / `(int keyCode, int scanCode, int modifiers)` | **`MouseButtonEvent` / `KeyEvent` 记录类** | 方法体开头把 `event.x()/event.y()/event.button()` 取成局部变量，正文几乎不用改 |
| 8 | 拖拽/释放注入点 | `AbstractSelectionList#mouseDragged/mouseReleased` | 收敛到 **`AbstractContainerWidget`** | 注入点搬家（新 mixin） |
| 9 | 资源标识 | `ResourceLocation` | **`Identifier`**（`net.minecraft.resources.Identifier`） | 全量替换 |
| 10 | 切屏 | `Minecraft#setScreen` | **`Minecraft#gui.setScreen`** | 全量替换 |
| 11 | `Util` | `net.minecraft.Util` | **`net.minecraft.util.Util`** | 改 import |
| 12 | 列表选中高亮 | `renderSelection`（可整段 cancel） | **`extractSelection` + 两次 `fill`**，且参数类型是 protected 的 `Entry` | 用 `@WrapOperation` 在 `fill` 调用点压掉（见 4.1） |
| 13 | `TransferableSelectionList#renderSelection` | 存在 | **删除** | 删掉那段注入，同一个 mixin 文件改写去跟踪 `updateList`（见 4.5） |
| 14 | `PackSelectionScreen#updateFocus` | 存在 | **删除** | 焦点跟踪改挂 `AbstractSelectionList#setFocused` |
| 15 | `PackSelectionScreen#populateLists` | 无参 | **`populateLists(EntryBase)`** | `@Invoker` 加参数，调用处传 `null` |
| 16 | `blitSprite` | `(ResourceLocation,int,int,int,int)` | **多一个 `RenderPipeline` 首参** | `@WrapOperation` 的 target 描述符跟着改 |
| 17 | 列表字段 | `itemHeight` | **`defaultEntryHeight`** | accessor 改名 |
| 18 | 列表基类 | 1.20.1 时代不是 Widget | 26.2 **是 Widget**（`getX/getY/getBottom/getWidth` 都能直接用） | 1.20.1 的 `x0/x1/y0/y1` 访问器在本分支已不需要 |
| 19 | `clampScrollAmount()` | 存在 | **删除** | 用 `refreshScrollAmount()` |
| 20 | `children()` 泛型 | 具体 `PackEntry` | **`TransferableSelectionList.Entry`** | 循环变量类型放宽，用 `getPackId()` |
| 21 | 列表行渲染次数 | 26.2 不再「一帧画两遍」 | — | 选中底色 / 手柄仍画在行尾即可，没有重影风险 |
| 22 | 资源包页面搜索框 | **没有** | 顶部多一个 `EditBox`（`gui.packSelection.search`），每敲一个字透过 `updateFilteredEntries` 把两个列表整批重建 | 新增 `TransferableSelectionListMixin`，重建后清拖拽状态（见 4.5） |
| 23 | 列表标题 | `renderHeader` 画在列表上方，列表里**只有包行** | 标题变成 **`HeaderEntry` 真行**，占 `children()` 第 0 行，`getPackId()` 是空串 | 所有「取第一行 / 按行号算落点」的地方都要跳过标题行（见 4.5） |

顺带确认**没变**的：`HeaderAndFooterLayout`、`LinearLayout.visitChildren`、`Button.builder().bounds()`、`EditBox` 构造、`ObjectSelectionList` 五参构造、`NarrationElementOutput`、`Tooltip.create`、`PackSelectionModel` 的 `selected/unselected/repository/updateRepoSelectedList`。

---

## 4. Mixin 改动（本次重点）

### 4.1 `protected Entry` 不能当注入参数 → 改打 `fill` 调用点

想「沿用 1.21.1 的写法」直接 cancel `extractSelection` 是**编译不过**的：

```java
// ❌ AbstractSelectionList.Entry 是 protected 内部类，mixin 不在它的包/子类里，编译报错
@Inject(method = "extractSelection", at = @At("HEAD"), cancellable = true)
private void hide(GuiGraphicsExtractor g, AbstractSelectionList.Entry<?> entry, int color, CallbackInfo ci) { ... }
```

改成从**调用点**下手——`extractSelection` 里的两次 `fill` 就是那个高亮框：

```java
@WrapOperation(method = "extractSelection", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"))
private void skipFill(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color, Operation<Void> original) {
	if ((Object) this instanceof TransferableSelectionList) {
		return;
	}
	original.call(g, x0, y0, x1, y1, color);
}
```

同理，行几何也不要再引用 `AbstractSelectionList.Entry`，直接走公开接口：

```java
net.minecraft.client.gui.layouts.LayoutElement self = (LayoutElement) (Object) this;
```

### 4.2 mixin 类里 `this instanceof 无关类` 也编译不过

`AbstractContainerWidgetMixin` 想判断「这个容器其实就是包列表」，直接写 `this instanceof AbstractSelectionList<?>` 会报 `inconvertible types`（单继承、两者无关系）。要先落到 `Object`：

```java
Object self = this;
if (!(self instanceof AbstractSelectionList<?> list)) return;
```

### 4.3 把「落点 → 移动」从 mixin 里搬出去

1.21.1 版本的 `AbstractSelectionListMixin` 有 170 行，一半是移动逻辑。26.2 版本拆成：

- `AbstractContainerWidgetMixin`：只做 `mouseDragged/mouseReleased` 转发（**注入点在父类**）
- `client/ui/PackDragHandler`：`update(list, mouseY)` / `release(list)` / `moveTo(...)` 的真实逻辑

好处是 mixin 只承担「找注入点」，逻辑可以在没有游戏环境时被阅读/审阅。

### 4.4 成员名重名审计

按主笔记 4.2 的规则做了一次 `weavepacks$*` 全量审计：同一目标类下**没有** `@Unique` 与 `@Accessor/@Invoker` 同名的情况。
脚本粗筛报出来的「重复」都是**调用点**或 `PackEntryAccessor`/`PackEntryMixin` 重复声明同一个 `@Accessor`（1.21.1 也这么写，允许）。

### 4.5 26.2 真的改过资源包页面：加了搜索框，标题变成了列表里的真行

拿反编译出来的 26.2 源码和 1.20.1/1.21.1 的写法（`.tmp/mc1201/src` 里那份）对照，这个页面在 26.2 有四处实打实的结构变化：

1. **顶部多了搜索框**（`EditBox`，提示语 `gui.packSelection.search`）。`init()` 里 `setHeaderHeight(4+9+4+9+4+15+4 = 49)`，标题 / 拖放提示 / 搜索框三行居中堆叠。
2. **搜索框有响应链**：`setResponder(this::updateFilteredEntries)` → `filterEntries` → `list.updateList(过滤后的流, null)`，等于每敲一个字就把两个列表**整批重建**。
3. **列表标题变成真行**：1.21.1 靠 `renderHeader` 在列表上方画「可用 / 已选择」，列表里只有 `PackEntry`；26.2 改成 `updateList` 里 `addEntry(new HeaderEntry(...), 13)`，标题作为 `children()` 的**第 0 行**参与滚动和行号计算，`getPackId()` 返回空串。
4. **`updateList` 收尾多做两件事**：`setSelected(null)` + `refreshScrollAmount()`；命中 `transferredEntry` 时还会 `screen.setFocused(this)`。

这四条正好踩中本模组原来的三个隐含假设，全部改掉了：

| 原假设 | 26.2 下会坏在哪 | 改法 |
|---|---|---|
| `children()` 里全是 `PackEntry` | 默认选中取 `children().get(0)` 会拿到标题行，选中一个空 id，工具栏按钮全部灰掉 | 扫描第一个 `getPackId()` 非空的条目（`PackSelectionScreenMixin`） |
| 行号 0 就是第一行包 | 拖到最上面时落点占位框会盖在标题行上 | `PackDragHandler#displayRow` 把落点吸附到最近的包行；区间选择也跳过空 id |
| 列表只在 `init` / `populateLists` 时重建 | 搜一个字整批重建，拖拽记下的 from/target 索引全部失效 | 新增 `TransferableSelectionListMixin`：`updateList` TAIL 清 `PackDragState`，并按过滤后可见的包刷新工具栏 |

还有一个连带问题：头区被搜索框占满之后，窗口窄到列表右侧塞不下工具栏时，原来「横着摆到列表上方」的降级方案会**直接盖住搜索框**。改成竖着塞进两列中间那 30px 的空隙（正好左可用 / 右已选择，语序也顺）。

> 已知限制：开着搜索过滤时拖拽排序仍然「按模型走动」，因为被过滤掉的包夹在中间，视觉步数和模型步数不一定一致。原版自己的 `moveUp/moveDown` 也是这个语义，没有额外处理。

---

## 5. 验证

### 5.1 编译 + 单测 + 注入点静态校验（本机完成）

这台机器的 Gradle 写不了 `~/.gradle`（沙箱），所以先走手工编译链：

| 检查 | 结果 |
|---|---|
| `javac --release 25` 全量编译 52 个源文件（classpath = `client.jar` + 131 个库 jar） | **0 error**（85 个 class） |
| 单测（JUnit 5，含语言文件一致性检查） | **79 / 79 通过** |
| 12 个 mixin 的 `@Inject` / `@Accessor` / `@Invoker` / `@Shadow` / `@WrapOperation` 目标名 | **全部能在 26.2 的 jar 里解析到** |
| `fabric.mod.json` / `weavepacks.client.mixins.json` | JSON 合法、`compatibilityLevel=JAVA_25` |
| 同一目标类下的 `weavepacks$*` 成员名 | 无 `@Unique` 与 `@Accessor/@Invoker` 重名 |
| 按 Gradle 产物结构手工打包 | `build/libs/weavepacks-1.0.0.jar`：92 个条目、85 个 class、`fabric.mod.json` 版本已展开、12 个 mixin 类齐全、class 版本 69 |

那个「mixin 目标静态校验」的小脚本值得保留（见 `.port262/check_mixins.py`），它能在**不开游戏**的情况下抓住 90% 的注入点写错：

```text
从 mixin 源码里抠出 @Mixin 目标类 + 各个注入/访问成员名，
再用 javap -p 对着 client.jar 检查名字是否存在。
注意：@Mixin 里写的是简单类名，要靠源文件的 import 还原成全限定名，
内部类要拼成 Outer$Inner 再交给 javap。
```

> ⚠️ 它**不能**证明注入参数表/描述符对得上，也不检查 `@At` 的锚点。真正的验证仍然是实机。

### 5.2 Gradle 侧：26.2 的工程形态变了（本次最重要的发现）

1.21.1 那套 `fabric-loom-remap` + `mappings loom.officialMojangMappings()` **在 26.2 直接不成立**，因为 26.2 的版本 json 里**没有 `client_mappings`**（游戏本身不再混淆）。
实际撞到的顺序是：

| 步骤 | 报错 | 结论 |
|---|---|---|
| `fabric-loom-remap` + `officialMojangMappings()` | `Failed to find official mojang mappings for 26.2` | 26.2 没有 Mojang mappings，这条路彻底不通 |
| 去掉 `mappings` 行 | `Configuration 'mappings' has no dependencies` | remap 变体强制要求 mappings |
| 换成 `id 'net.fabricmc.fabric-loom'`（= `LoomNoRemapGradlePlugin`） | 配置通过 | 26.2 正确的插件形态 |
| 同时把 `modImplementation` 改成 `implementation` | 配置通过 | no-remap 模式下 Loom 不建 remap 配置 |

`fabric-loom` 插件 id 的映射关系（从 Loom 1.19.7 的 `META-INF/gradle-plugins/` 里读出来的）：

```text
net.fabricmc.fabric-loom          -> LoomNoRemapGradlePlugin   ← 26.x（未混淆）
net.fabricmc.fabric-loom-remap    -> LoomRemapGradlePlugin      ← 1.21.x 及以前
fabric-loom                       -> LoomGradlePlugin           ← 老的兼容入口
```

Loom 判定「未混淆」的条件（反编译 `MinecraftMetadataProvider#isUnobfuscated` 得到）：
`releaseTime >= 2025-11-01` 且版本 json 里**没有** `client_mappings`。

### 5.3 为什么这次 `gradlew build` 仍然没跑完

卡在 `Failed to apply transformation to net/minecraft/network/chat/TextColor.class`。
和主笔记第 6 节记录的 `Failed to split minecraft` **是同一个根因**：沙箱里 `Files.isWritable` 恒为 false，Loom 用 zipfs 写 jar 就抛 `ReadOnlyFileSystemException`。
（顺手还能绕过 split 那一步：预先按 `minecraft-common.jar` / `minecraft-client-only.jar` 手工切好，Loom 会复用；但后面处理 jar 的步骤绕不过。）

→ **`gradlew build` 必须在真实机器上跑一次**，这条在真实环境里应该是一次过（配置阶段已经走到 Minecraft jar 处理了）。
## 6. 还没做的（实机必查）

- [ ] 进游戏打开「资源包」界面：拖拽手柄、多选、批量置顶/置底、行内图标点击
  - 特别是**拖拽时行位移 + 落点占位框**：26.2 的 `pose()` 是 `Matrix3x2fStack`（2D），这里用的是 `pushMatrix/popMatrix`
- [ ] 配置档界面：保存 / 应用 / 取消 / 删除 / 重命名 / 复制
- [ ] 导出 / 导入弹窗（模态框、滚动、勾选）
- [ ] `run/logs/latest.log` 里搜 `weavepacks`：确认没有 mixin 相关 warning
- [ ] 在真实机器上跑一次 `gradlew build`（沙箱里过不了 Loom 的 zipfs 写入，见 5.3）
- [ ] 搜索框：输入过滤 / 清空 / 过滤状态下拖拽（代码侧已按 4.5 处理，实机确认一下行高和落点）
- [ ] 窗口拉窄到工具栏放不进列表右侧时，确认工具栏落在两列中间的空隙里、没盖住搜索框

---

## 7. 给下一次（26.x → 27.x）的提示

1. **先看 jar 有没有混淆**。26.x 起没有 obf，手工编译链的成本已经很低，别再背着 ASM remapper 那套。
2. **先扫 `extract*/render*`**：26.x 的渲染 API 还在动（26.2 引入 Vulkan 后端、OpenGL 计划移除），任何直接调 GL 的代码都要迁移到 Blaze3D。
3. **`Minecraft#setScreen` 这类「方法搬家」最容易被漏**：编译报错会提示，但要记得连带检查 `gui.` 前缀。
4. 输入事件已经是记录类了，**不要再用 `(int keyCode, int scanCode, int modifiers)` 的旧签名**。
---

## 附录：这次用到的离线验证工具链

放在仓库同级的 `.port262/`（不属于模组工程，可随时删）：

| 内容 | 说明 |
|---|---|
| `lib/client-26.2.jar` | 26.2 客户端 jar（39 MB，未混淆） |
| `lib/sponge-mixin.jar`、`lib/mixinextras-0.5.5.jar`、`lib/fabric-loader-0.19.3.jar`、`lib/fabric-api-0.161.1+26.2.jar` | 编译期依赖 |
| `lib/junit-platform-console-standalone-1.11.4.jar` | 单测 |
| `lib/vineflower-1.11.1.jar` | 反编译（对出 `src26/` 里的 26.2 源码） |
| `src26/` | 26.2 反编译源码（`net/minecraft/client/gui` 等），用来对照 API |
| `out/classes/` | 手工编译产物（已打包成 jar） |
| `check_mixins.py` | mixin 目标静态校验 |
| `split.py` | 手工切 `minecraft-common.jar` / `minecraft-client-only.jar`（绕 Loom split 的沙箱限制） |
| `dljdk.py` / `dl_libs.py` / `dl2.py` | 重新拉 JDK 25 / 131 个 MC 库 / 编译依赖（脚本里是可直接改的 URL） |

重跑一次完整验证的大致顺序：

```text
1. python dljdk.py        # 拉 JDK 25（Microsoft OpenJDK，~220 MB）
2. python dl_libs.py      # 拉 131 个 MC 库 jar
3. 用 JDK 25 的 javac 编译 src/main/java + src/client/java，classpath = lib/* + mclibs/*
4. 用 junit-platform-console-standalone 跑 src/test/java
5. python check_mixins.py # 校验注入点
```

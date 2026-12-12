# 1.21.4 → 1.21.11 移植记录

> 目标：Minecraft **1.21.11**（1.21.x 的最后一个版本）/ Fabric。
> 基线是仓库里的 1.21.4 分支；26.x 那条线的经验只用来判断方向，不搬代码。

## 1. 一句话结论

改了 **16 个文件、+142 / −125 行**（删掉 2 个 mixin、新增 1 个 access widener）。
`core` 层、10 个测试文件、SQLite / 哈希 / 配置档逻辑 **0 改动**，76 个单测全绿。

1.21.11 和 1.21.4 之间隔了 1.21.5～1.21.10 六个版本，其中 **1.21.9 把输入系统改成了事件对象**、**1.21.6 之后 GUI 矩阵换成 2D 矩阵**，
所以这次不是"改几个签名"，而是**界面/输入层整体对齐一次**：

| 层面 | 改动量 |
|---|---|
| mixin（12 → 11 个） | 几乎全都要动 |
| 屏幕层（3 个 Screen） | 输入回调各改 1～2 处 |
| UI 工具（按钮/绘制） | 1 个文件、3 行 |
| core + 测试 | 0 |

## 2. 工程配置

`gradle.properties` 只改版本号，Loom / Gradle / Java 全部沿用：

```properties
minecraft_version=1.21.11
loader_version=0.20.1
loom_version=1.19.7          # 不变
fabric_api_version=0.141.7+1.21.11
```

`fabric.mod.json` 同步 `"minecraft": "1.21.11"`，并多了一行：

```json
"accessWidener": "weavepacks.accesswidener",
```

## 3. API 差异表（都是实测，不是猜）

| # | 1.21.4 | 1.21.11 | 影响 |
|---|---|---|---|
| 1 | `net.minecraft.resources.ResourceLocation` | `net.minecraft.resources.Identifier` | 2 个文件 |
| 2 | `keyPressed(int keyCode, int scanCode, int modifiers)` | `keyPressed(KeyEvent keyEvent)`（`key()` / `scancode()` / `isConfirmation()`） | 3 个 Screen + 1 个 mixin |
| 3 | `mouseClicked(double, double, int)` | `mouseClicked(MouseButtonEvent event, boolean doubled)`（`x()` / `y()` / `button()`） | PackEntry + ProfileScreen ×2 |
| 4 | `mouseDragged(double x, double y, int button, double dx, double dy)` | `mouseDragged(MouseButtonEvent, double dx, double dy)` | AbstractScrollAreaMixin |
| 5 | `mouseReleased(double x, double y, int button)` | `mouseReleased(MouseButtonEvent)` | AbstractContainerWidgetMixin |
| 6 | `Screen.hasShiftDown()` / `hasControlDown()` | `Minecraft.getInstance().hasShiftDown()`；事件里用 `keyEvent.hasShiftDown()` | PackEntryMixin |
| 7 | `Entry#render(GuiGraphics, index, top, left, width, height, mouseX, mouseY, hovered, partialTick)` | `Entry#renderContent(GuiGraphics, mouseX, mouseY, hovered, partialTick)` + `getX/getY/getWidth/getHeight` | PackEntryMixin、ProfileScreen.Row |
| 8 | `AbstractSelectionList#renderSelection(GuiGraphics, int, int, int, int, int)` | `AbstractSelectionList#renderSelection(GuiGraphics, Entry, int color)`（`Entry` 现在是 **protected**） | 需要 access widener |
| 9 | `PoseStack`：`pushPose() / translate(x,y,z) / popPose()` | `Matrix3x2fStack`：`pushMatrix() / translate(x,y) / popMatrix()` | PackEntryMixin 拖拽位移 |
| 10 | `Util.getPlatform().openFile(File)` | `net.minecraft.util.Util.getPlatform().openPath(Path)`（`Util` 换包了） | ProfileScreen 打开目录 |
| 11 | `blitSprite(Function<ResourceLocation, RenderType>, ResourceLocation, ...)` | `blitSprite(RenderPipeline, Identifier, ...)`（`RenderPipelines.GUI_TEXTURED`） | PackEntryMixin 的 `@WrapOperation` |
| 12 | `PackSelectionScreen#updateFocus(TransferableSelectionList)` | **删除**，改用 `AbstractSelectionList#setFocused(boolean)` | PackSelectionScreenMixin |
| 13 | `PackSelectionScreen#populateLists()` | `populateLists(PackSelectionModel.EntryBase)` | @Invoker 签名 |

顺带确认**没变**的（省下不少事）：`AbstractWidget#renderWidget(GuiGraphics,int,int,float)`、`visible` 仍是 public、
`isHoveredOrFocused()` 还在、`fill(x1,y1,x2,y2,color)` 还有、`PackSelectionModel` 的字段与 `updateRepoSelectedList()` 没动、
`TransferableSelectionList#updateList(...)` 没动、`Entry#getPackId()` 还在。

> 注意：`GuiGraphicsExtractor`（26.x 那套"先收集渲染状态再提交"）**1.21.11 还没有**。它仍然是
> `render(GuiGraphics, mouseX, mouseY, partialTick)` 的老形状，所以 26.x 的写法不能直接搬。

## 4. 逐文件改动

| 文件 | 改了什么 |
|---|---|
| `PackEntryMixin` | 注入点 `render` → `renderContent`；行几何改成读 `getX/getY/getWidth/getHeight`（用 `children().indexOf(this)` 补行号）；`@WrapOperation` 目标换成 `blitSprite(RenderPipeline, Identifier, ...)`；矩阵换 `Matrix3x2fStack`；`mouseClicked` 换事件对象；修饰键换 `Minecraft#hasShiftDown`；`children()` 泛型从 `PackEntry` 变成 `Entry`，取 id 前先 `instanceof` |
| `AbstractSelectionListMixin` | 合并了原来的 `TransferableSelectionListMixin`：`renderSelection(GuiGraphics, Entry, int)` HEAD 直接取消，改由自己画。新增 `setFocused(boolean)` 钩子替代被删的 `updateFocus`。落点槽几何改用公开的 `getRowTop/getRowBottom` |
| `AbstractScrollAreaMixin` / `AbstractContainerWidgetMixin` | 拖拽/松开的回调参数换成 `MouseButtonEvent`，坐标取 `event.y()` |
| `PackSelectionScreenMixin` | 去掉 `updateFocus` 注入；`children()` 泛型修正 |
| `PackSelectionScreenInvoker` | `populateLists(EntryBase)` |
| `PackListSpritesAccessor` | 返回类型 `Identifier`；字段名 `MOVE_UP_SPRITE` 等本来就没变 |
| `PackIconButton` | `onClick(MouseButtonEvent, boolean)` |
| `ProfileScreen` | `mouseClicked / keyPressed` 换事件对象；`Row#render` → `renderContent`；打开目录改 `openPath(Path)` |
| `NameProfileScreen` / `SaveProfileScreen` | `keyPressed(KeyEvent)`，回车判断改用 `keyEvent.key() == GLFW_KEY_ENTER` |
| `weavepacks.client.mixins.json` | 移除 `AbstractSelectionListAccessor`、`TransferableSelectionListMixin` |
| `weavepacks.accesswidener`（新） | `accessible class net/minecraft/client/gui/components/AbstractSelectionList$Entry` |

## 5. 验证

- `./gradlew build`：编译通过，76 个单测全绿，产物 `build/libs/weavepacks-1.0.0.jar`（约 217 KB）
- 开发客户端实机（1.21.11 + Fabric API 0.141.7）：`defaultRequire: 1` 下 11 个 mixin 全部注入成功，否则启动就崩
- 资源包界面：工具栏 6 个图标、页脚 `Open Pack Folder / Revert / Apply / Done`、行内没有原版上下箭头、选中底色 + 左侧色条都正常
- 配置档界面：标题、副标题、空状态文案、`Import backup / Open profiles folder / Back` 正常

![资源包界面](docs/porting-1.21.11/resourcepack-screen.png)

![选中态](docs/porting-1.21.11/resourcepack-selection.png)

![配置档界面](docs/porting-1.21.11/profile-screen.png)

### 5.1 没能自动验证的

移植期间前台有别的游戏占着焦点，所有输入都只能用后台/程序化方式触发，所以**真实鼠标键盘交互没有跑**：

- 拖拽换位的手势路径（`begin → update → finish` 已能被程序化触发，落点槽的绘制已验证）
- `Ctrl/Shift` 多选、批量置顶/置底/启用/禁用
- 配置档的保存 / 应用 / 删除 / 重命名 / 复制、导出导入弹窗
- 页脚 `Apply / Revert` 的提交流程

这些路径的逻辑与 1.21.4 完全一致（`core` 层零改动），本次只换了输入回调的入参形状；但仍建议在正式发布前手工过一遍。

## 6. 给下一次的提示

- 1.21.9 起的 **输入事件化** 是一次性的：`KeyEvent / MouseButtonEvent / CharacterEvent` 都在 `net.minecraft.client.input`，
  且都实现 `InputWithModifiers`（`hasShiftDown()` 等方法在这里）。
- 判断"这版是不是已经改过 GUI 矩阵"，看 `GuiGraphics#pose()` 的返回类型：`Matrix3x2fStack` = 已改（1.21.6+）。
- 判断"这版有没有 extractor"，看 `net.minecraft.client.gui.GuiGraphicsExtractor` 存不存在（26.x 才有）。
- 再往上（26.x）时，`Entry#renderContent` 会再变成带 extractor 的版本，这一层的写法要再翻一次。

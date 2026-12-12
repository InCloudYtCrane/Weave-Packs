# Weave Packs · 1.21.4 移植说明

本目录是从 `../weavepacks`（Fabric 1.21.1）复制出来的 1.21.4 分支，原项目未做任何改动。

## 目标

| 项目 | 1.21.1（原） | 1.21.4（本目录） |
| --- | --- | --- |
| Minecraft | 1.21.1 | 1.21.4 |
| Java | 21 | 21（不变） |
| Fabric Loader | 0.20.1 | 0.16.14 |
| Fabric API | 0.116.19+1.21.1 | 0.119.4+1.21.4 |
| Loom | fabric-loom-remap 1.19-SNAPSHOT | fabric-loom-remap 1.19.7 |
| Gradle | 9.8.2 | 9.8.2（wrapper 未改） |

构建：`./gradlew build`（跑 Gradle 的 JVM 需要 JDK 25，产物仍是 Java 21 字节码）。

## 一句话结论

从 1.21.1 到 1.21.4 的编译报错**只有 1 条**，但**编译期看不见的坑有 2 个**：
列表组件把 `mouseDragged / mouseReleased` 上移到了父类（注入点必须跟着搬家），
以及 `GuiGraphics.blitSprite` 多了一个 `RenderType` 工厂参数（`@WrapOperation` 的 target 描述符要重写）。
真正花时间的是「确认注入点还在不在」，不是改代码。

## 代码改动

### 未改动

- `src/main`（SQLite、哈希、Profile、备份）：纯 Java，零 MC 依赖，76 个单元测试全过。
- `src/test`：同上。
- `client/backup/*`、`client/ui/*`：只用到 `GuiGraphics.fill/drawString/enableScissor/pose`，两版本一致。
- `client/mixin` 里的 `PackSelectionScreenAccessor`、`PackSelectionScreenInvoker`、`PackSelectionModelAccessor`、`ScreenWidgetsAccessor`、`PackEntryAccessor`、`PackListSpritesAccessor`：目标成员在 1.21.4 全部原样存在。
- `PackSelectionScreenMixin`：1.21.4 的 `PackSelectionScreen`（`init` / `repositionElements` / `updateFocus` / `populateLists` / `layout` 字段）与 1.21.1 结构一致，整份文件零改动。
- `TransferableSelectionListMixin`：`renderSelection` 仍在，零改动。

### 改动的文件

1. `client/mixin/AbstractSelectionListMixin`
   - 1.21.4 的 `AbstractSelectionList` 继承链变成 `AbstractContainerWidget → AbstractScrollArea → AbstractWidget`，
     **类里不再声明 `mouseDragged` / `mouseReleased`**。原来挂在这两个方法上的 `@Inject` 会「找不到注入点」直接崩启动，已删除。
   - 只保留 `renderWidget` TAIL 的拖拽占位框绘制（`renderWidget` 仍存在）。

2. 新增 `client/mixin/AbstractScrollAreaMixin`（`mouseDragged`）与 `client/mixin/AbstractContainerWidgetMixin`（`mouseReleased`）
   - 承接上一条搬走的两个事件钩子；两个注入都先判 `PackDragState.isPendingOn(this)`，非本模组列表直接放行。
   - `mouseReleased` 里调用抽出来的 `PackRowDrag.moveTo(...)` 完成换位。

3. 新增 `client/ui/PackRowDrag`
   - 把原先写在 `AbstractSelectionListMixin` 里的 `weavepacks$moveTo / clampTarget / isPinnedRow` 原样搬出来，
     供上面两个 mixin 共用（逻辑一行没改）。

4. `client/mixin/PackEntryMixin`
   - 隐藏原版上下箭头贴图的 `@WrapOperation` target 从
     `blitSprite(Lnet/minecraft/resources/ResourceLocation;IIII)V`
     改成 `blitSprite(Ljava/util/function/Function;Lnet/minecraft/resources/ResourceLocation;IIII)V`，
     处理函数多接一个 `Function<ResourceLocation, RenderType>` 参数（1.21.4 起贴图要走 RenderType 工厂）。

5. `client/profile/ProfileScreen`
   - `AbstractSelectionList#clampScrollAmount()` 在 1.21.4 被删除（滚动状态搬进 `AbstractScrollArea`），
     改为 `refreshScrollAmount()`（语义相同：按新的高度重新夹紧滚动位置）。

6. 构建配置：`gradle.properties` 四个版本号、`fabric.mod.json`（`minecraft 1.21.4`、`fabricloader >=0.16.14`）。
   `build.gradle` 与 `*.mixins.json`（`JAVA_21`）**不需要改**，CI 的 JDK 25 也不用改。

## 实际撞到的 1.21.4 API 差异

| # | API | 1.21.1 | 1.21.4 | 处理 |
| --- | --- | --- | --- | --- |
| 1 | `AbstractSelectionList` 父类 | 直接继承 `AbstractWidget` | 继承 `AbstractContainerWidget → AbstractScrollArea` | 事件钩子搬到父类 |
| 2 | `mouseDragged` | 列表自己声明 | `AbstractScrollArea` 声明 | 新增 `AbstractScrollAreaMixin` |
| 3 | `mouseReleased` | 列表自己声明 | `AbstractContainerWidget` 声明 | 新增 `AbstractContainerWidgetMixin` |
| 4 | `clampScrollAmount()` | 有 | **删除** | 改用 `refreshScrollAmount()` |
| 5 | `setScrollAmount / maxScrollAmount / scrollAmount` | 在列表上 | 搬到 `AbstractScrollArea` | 需要时从父类调 |
| 6 | `GuiGraphics#blitSprite` | 首参是 `ResourceLocation` | 首参是 `Function<ResourceLocation, RenderType>` | 改 `@WrapOperation` 描述符 |
| 7 | `getRowTop/getRowBottom` | `protected` | **public** | `@Invoker` 仍可用，未改 |
| 8 | `TransferableSelectionList#getScrollbarPosition` | 有 | 改名 `scrollBarX` | 本项目未用，无影响 |
| 9 | `Screen#renderBlurredBackground` | `(float)` | `()` | 本项目未用，无影响 |
| 10 | `ObjectSelectionList` 构造 | 5 参 | 多一个 6 参（带 headerHeight）；5 参仍在 | 沿用 5 参 |
| 11 | 列表行渲染次数 | 每帧 1 次 | 每帧 1 次（`renderItem` 里先 `renderBack` 再 `render`） | 无「画两遍」问题 |

### 结构性确认（不是改名，编译期看不出来）

- 1.21.4 的 `PackEntry.render` 里四个箭头仍是 `blitSprite(RenderType::guiTextured, MOVE_*_SPRITE, ...)`，
  `@WrapOperation` 靠 sprite 身份过滤仍然成立（不是改成别的绘制方式）。
- `PackSelectionScreen` 的 `init / repositionElements / updateFocus / populateLists` 与 `layout` 字段原样存在，
  工具栏定位、底部四按钮重排、基线快照 / 回滚逻辑都不用改。
- `renderSelection` 仍在 `TransferableSelectionList` 上，取消原版选中框的做法继续有效。

## 验证情况

在本机真机跑过（`gradlew runClient`，Fabric 开发客户端 1.21.4 + Fabric API 0.119.4）：

- [x] `./gradlew build` 全绿，产物 `build/libs/weavepacks-1.0.0.jar`
- [x] 76 个单元测试 0 失败
- [x] jar 内 `fabric.mod.json` 的 `minecraft` 为 `1.21.4`，`fabricloader >=0.16.14`
- [x] 全部 13 个 mixin 的注解目标已 remap 到 intermediary（`method_xxxx / field_xxxx`），没有残留 mojmap 名字
- [x] 客户端启动无 `Mixin apply failed` / 无异常
- [x] 资源包界面：工具栏 6 个图标按钮渲染、底部四按钮（打开包文件夹 / 取消 / 应用 / 完成）居中排布
- [x] 行选中（本模组自己的多选状态）在左/右列表之间切换正常；点图标把资源包启用 / 停用正常
- [x] 已选列表里「已启用 + 选中」的行出现拖拽手柄（金色九宫格）
- [x] 配置档界面：空态、保存对话框（EditBox + 自定义底板）、保存后列表行渲染（名称 / 启用·关闭计数 / 四个行内操作）
- [x] 全程 `run/logs/latest.log` 无 ERROR、无异常栈

实机截图：[资源包界面](docs/porting-1.21.4/resourcepack-screen.png)（工具栏 + 已选列表的拖拽手柄）、[配置档界面](docs/porting-1.21.4/profile-screen.png)。

未做交互验证（工具限制，非代码问题）：

- 拖拽换位的手势本身：本机自动化拖拽会把窗口最小化，无法完成一次完整的按住-移动-释放；手柄绘制与命中区域已确认正常。
- 应用 / 取消按钮的实际提交、导出 / 导入流程（这两块走的是与 1.21.1 完全相同的 `PopulateLists / updateRepoSelectedList / ProfileService` 路径）。

> 建议第一次正式发布前，手动拖一次排序、点一次「应用」和「取消」，确认这两个动作。

## 已知差异 / 后续

- 窗口较窄时工具栏会退化为水平排布并遮住列表标题（`选择资源包`），这是 1.21.1 就有的回退逻辑，未在本次移植中改动。
- 提交请放到以版本命名的新分支（如 `1.21.4Fabric`），不要覆盖 1.21.1 / 1.20.1 / 26.2 分支。

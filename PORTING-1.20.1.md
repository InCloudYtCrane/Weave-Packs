# Weave Packs · 1.20.1 移植说明

本目录是从 `../weavepacks`（Fabric 1.21.1）复制出来的 1.20.1 分支，原项目未做任何改动。

## 目标

| 项目 | 1.21.1（原） | 1.20.1（本目录） |
| --- | --- | --- |
| Minecraft | 1.21.1 | 1.20.1 |
| Java | 21 | 17 |
| Fabric Loader | 0.20.1 | 0.16.14 |
| Fabric API | 0.116.19+1.21.1 | 0.92.13+1.20.1 |
| Loom / Gradle | fabric-loom-remap 1.19 | 同左（Gradle 9.8.2，wrapper 未改） |

构建：`./gradlew build`（首次会下载 1.20.1 依赖）。

## 代码改动

### 未改动（源码原样可用）

- `src/main`（SQLite 读写、哈希、Profile、备份）：纯 Java，零 MC 依赖，1.20.1 下 76 个单元测试全部通过。
- `src/test`：同上。
- `client/ui/*`、`client/backup/*`、`client/profile/*` 的绝大部分：只用到 `GuiGraphics.fill/drawString/enableScissor/pose`，两版本一致。

### 改动的文件

1. `client/mixin/PackSelectionScreenMixin`
   - 1.20.1 的 `PackSelectionScreen` 没有 `layout`（HeaderAndFooterLayout）字段，也没有 `repositionElements()`：底部按钮是 `init()` 里手工摆的（openFolder 在 `width/2-154`、done 在 `width/2+4`，y=`height-48`）。
   - 因此去掉“扫描 LinearLayout 找按钮行”，改为：`init` TAIL 里取 `doneButton`（新增 accessor）+ 剩下的那个 Button（openFolder），把 4 个按钮（打开文件夹 / 取消 / 应用 / 完成）居中均分。
   - 列表几何改从 `AbstractSelectionList` 的 `x0/x1/y0/y1` 取（1.20.1 的列表不是 AbstractWidget，没有 `getX()/getY()/getWidth()`）。
   - 在 `init` 里调用 `setRenderSelection(false)` 关掉原版选中行高亮（1.20.1 该 API 是 public，不需要 Mixin）。

2. `client/mixin/AbstractSelectionListMixin`
   - 1.20.1 没有 `renderWidget`（那是 1.20.5 拆出来的），注入点改为 `render`。
   - 1.20.1 的列表会把每一行 **render 两次**（先画、再画选中框、再画一遍），所以选中底色和拖拽把手不再放在 `PackEntry` 的 TAIL 里，而是统一在列表 `render` 的 TAIL 里按行绘制一次，避免颜色叠加。
   - 新增 `x0/x1/y0/y1/width` 的 accessor。

3. `client/mixin/PackEntryMixin`
   - 去掉了针对 `GuiGraphics.blitSprite` + `MOVE_*_SPRITE` 的 `@WrapOperation`：1.20.1 根本没有 `blitSprite`，移动箭头是 `blit(resource_packs.png, ...)` 画的。
   - 保留：拖拽时的行位移（pose translate）、被拖行隐藏、shift/ctrl 多选、把手的点击起拖。

4. 删除 `TransferableSelectionListMixin`（1.20.1 无 `renderSelection`）与 `PackListSpritesAccessor`（1.20.1 无 `MOVE_*_SPRITE` 常量）。

5. `client/profile/SaveProfileScreen`、`NameProfileScreen`
   - `renderBackground(GuiGraphics,int,int,float)` → `renderBackground(GuiGraphics)`（1.20.1 只有 1 参数版本）。

6. `client/profile/ProfileScreen`
   - `ObjectSelectionList` 在 1.20.1 不是 widget：`setX/setY/setWidth/setHeight/getX/getWidth/visible` 全都没有。
   - 改为直接写 `x0/x1/y0/y1/width` + `setLeftPos`，隐藏列表用自定义 `weavepacks$hidden` + `render` 早退；
   - `clampScrollAmount()` → `setScrollAmount(getScrollAmount())`；
   - `mouseScrolled` 少一个 scrollX 参数（1.20.1 是 3 参数）。

7. 构建配置：`gradle.properties`、`build.gradle`（release 21→17）、`fabric.mod.json`（`minecraft 1.20.1`、`java >=17`）、`weavepacks.client.mixins.json`（JAVA_21→JAVA_17，去掉两个已删除的 Mixin）。

## 已知的行为差异

- 原版“悬停图标时的箭头/勾选”浮层在 1.20.1 仍然会出现（1.21.1 里被 `@WrapOperation` 屏蔽）。它只是贴图，不影响点击（点击已在 `PackEntry.mouseClicked` 的 HEAD 拦截）。若要完全一致，需要在 1.20.1 重写整行渲染。
- 选中行的底色由本模组绘制（原版高亮已关闭），视觉与 1.21.1 基本一致。

## 验证情况

- 源码用 1.20.1 官方映射反编译后的 jar 编译通过（javac 17，0 error）。
- 全部 76 个单元测试在 Java 17 下通过（`Tests: 76 successful`）。
- 未在真实客户端里跑过：本次环境沙箱导致 Gradle/Loom 无法写 zip 缓存（`Files.isWritable` 恒为 false，zipfs 只读），因此 `gradlew build` 需要在你的机器上跑一次。
## 修复记录

- **2026-12-10 运行期 AbstractMethodError**：`AbstractSelectionListAccessor` 里的 `@Accessor("y0") weavepacks$top()` 与 `AbstractSelectionListMixin` 里的 `@Unique private weavepacks$top()` **同名同签名**，两个都合并进 AbstractSelectionList，导致接口方法被私有方法占位、没有实现，打开资源包界面即崩。
  修复：accessor 改名 `weavepacks$listTop()` / `weavepacks$listBottom()`，并删掉 Mixin 里同名的私有包装方法，调用点直接用 accessor。

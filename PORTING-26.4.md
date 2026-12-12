# Weave Packs → Minecraft 26.4 移植记录

> 源版本：**26.2**（`../weavepacks-26.2`）
> 目标版本：**Minecraft 26.4** / Fabric Loader 0.20.1 / Fabric API 0.169.3+26.4 / Loom 1.20.2 / Gradle 9.9.0 / Java 25
> 上游那条线是 `1.21.1 → 26.2`（见 `../weavepacks-26.2/PORTING-26.2.md`），这次是 26.x 内部的小步跟进。

---

## 0. 一句话结论

改 **5 个文件、约 60 行**，全部是**方法签名层**的适配：26.4 把「鼠标坐标」从渲染回调的参数表里拿掉了，改成从 `GuiGraphicsExtractor` 上读；又把 `blitSprite` 的管线参数从 `RenderPipeline` 换成了 `GuiPipeline`。业务逻辑、`core` 层、配置档 / 备份 / 导入导出流程**一行没动**。

| 层 | 目录 | 改动 |
|---|---|---|
| 核心逻辑 | `core/**` | **0 行**（76 个单测全绿） |
| UI 工具 | `client/ui/**` | 只改 `PackIconButton` 的渲染签名 |
| 注入层 | `client/mixin/**` | 3 个 mixin 改签名 / 改 `@WrapOperation` 描述符 |
| 屏幕层 | `client/profile/**` | 3 个 Screen 改重写签名 + 可见性写法 + 打开文件夹的 API |

---

## 1. 工程配置

```properties
minecraft_version=26.4
loader_version=0.20.1
loom_version=1.20.2
fabric_api_version=0.169.3+26.4
```

- `build.gradle`：`release = 25`、`JavaVersion.VERSION_25`，其余照旧（26.x 仍然是 no-remap 形态）
- `fabric.mod.json`：`minecraft = 26.4`、`fabricloader >= 0.20.1`、`java >= 25`
- `weavepacks.client.mixins.json`：`compatibilityLevel = JAVA_25`，12 个 mixin 不变

### 1.1 【新坑】Loom 1.20.2 要求 Gradle **9.9.0**

```
Plugin net.fabricmc:fabric-loom:1.20.2 requires at least Gradle 9.9.0. This build uses Gradle 9.8.2.
```

26.2 那次用的 Loom 1.19.7 + Gradle 9.8.2 能跑，但 **1.20.2 把 Gradle 下限提到了 9.9**。改 `gradle/wrapper/gradle-wrapper.properties` 的 `distributionUrl` 到 `gradle-9.9.0-bin.zip` 即可（腾讯镜像上有）。

---

## 2. 版本 API 差异清单（26.2 vs 26.4）

这次实际撞到的全部差异：

| # | API | 26.2 | 26.4 | 处理方式 |
|---|---|---|---|---|
| 1 | 屏幕渲染 | `extractRenderState(extractor, int mouseX, int mouseY, float a)` | **`extractRenderState(extractor)`** | 重写签名去掉三个参数 |
| 2 | 背景 | `extractBackground(extractor, int, int, float)` | **`extractBackground(extractor)`** | 同上 |
| 3 | 控件渲染 | `extractWidgetRenderState(extractor, int, int, float)` | **`extractWidgetRenderState(extractor)`** | 同上 |
| 4 | 列表行 | `extractContent(extractor, int mouseX, int mouseY, boolean hovered, float a)` | **`extractContent(extractor, boolean hovered)`** | 同上 |
| 5 | 鼠标坐标从哪来 | 回调参数 | **`extractor.mouseX()` / `extractor.mouseY()`** | `GuiGraphicsExtractor` 新增了这两个读取器，内部存的是本帧指针位置 |
| 6 | hover 判定 | `isHoveredOrFocused()` | **删除** | 自己写 `isHovered() \|\| isFocused()` |
| 7 | 控件可见性 | `public boolean visible` | **`protected boolean visible`** | 外部改 `visible = x` 编译不过，改用 `setVisible(x)` |
| 8 | `blitSprite` 的管线参数 | `RenderPipeline`（`com.mojang.blaze3d.pipeline`） | **`GuiPipeline`**（`net.minecraft.client.gui`） | `@WrapOperation` 的 target 描述符与处理函数参数类型一起换 |
| 9 | 打开文件夹 | `Util.getPlatform().openFile(File)` | **`Blaze3D.openPath(Path)`**（`Util.getPlatform()` 与 `Util\$OS` 整个删掉了） | 换调用，参数从 `File` 变 `Path` |

顺带确认**没变**的：`AbstractContainerWidget#mouseDragged/mouseReleased`（拖拽注入点仍在父类）、`AbstractSelectionList#extractSelection`（仍是两次 `fill`）、`ObjectSelectionList` 五参构造、`HeaderAndFooterLayout` / `LinearLayout`、`PackSelectionModel` 的 `selected/unselected/repository/updateRepoSelectedList`、`TransferableSelectionList#updateList`、`Screen#init/repositionElements`。

---

## 3. 逐文件改动

| 文件 | 改动 |
|---|---|
| `ui/PackIconButton.java` | `extractWidgetRenderState(extractor)`；hover 判定改成 `isHovered() \|\| isFocused()` |
| `profile/NameProfileScreen.java` | `extractBackground(extractor)` / `extractRenderState(extractor)` |
| `profile/SaveProfileScreen.java` | 同上 |
| `profile/ProfileScreen.java` | 三个重写方法改签名；`extractRenderState` 开头取 `mouseX = graphics.mouseX()`；列表行 `extractContent(extractor, hovering)`；15 处 `visible =` 改 `setVisible()`；打开文件夹改 `Blaze3D.openPath`；去掉 `Util` 的 import |
| `mixin/AbstractSelectionListMixin.java` | `extractWidgetRenderState` 的注入处理函数改成两参 |
| `mixin/PackEntryMixin.java` | `extractContent` 的两处注入改成 `(extractor, boolean hovered, ci)`；`blitSprite` 的 `@WrapOperation` target 换成 `GuiPipeline` 版本，处理函数参数同步 |
| `gradle.properties` / `build.gradle` / `fabric.mod.json` / `mixins.json` | 版本号（见第 1 节） |

> `blitSprite` 那个 `@WrapOperation` 是「吞掉原版画在包图标上的上下移动箭头」，26.4 里原版仍然调 `blitSprite(GuiPipeline, Identifier, int, int, int, int)` —— 反编译 `PackEntry#extractContent` 的字节码确认过（`#197: blitSprite:(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V`），所以描述符照抄这个就行。

---

## 4. 验证

### 4.1 编译 + 单测（本机完成）

| 检查 | 结果 |
|---|---|
| `gradlew compileClientJava` | **通过**（第一次 41 个错误 → 改完 0 个） |
| `gradlew build`（含 76 个单测） | **BUILD SUCCESSFUL** |
| 产物 | `build/libs/weavepacks-1.0.0.jar` + `-sources.jar` |

### 4.2 实机（Fabric dev client，26.4 + API 0.169.3）

`gradlew runClient` 起游戏，走 主菜单 → 选项 → 资源包：

![资源包界面](docs/porting-26.4/resourcepack-screen.png)

![配置档界面](docs/porting-26.4/profile-screen.png)

确认：

- 12 个 mixin 全部注入成功（`defaultRequire: 1`，任何一个目标解析失败都会在类加载时直接崩，界面能开就是全过了）
- 工具栏 6 个图标按钮竖排在两列之间（26.4 头区仍是搜索框占满，走的是窄窗口降级布局）
- 页脚一行四个按钮：`Open Pack Folder` / `Revert` / `Apply` / `Done`
- 行内**没有**原版的上/下移动箭头（`@WrapOperation` 生效）
- 选中行有蓝色底 + 左侧色条（`drawSelection` 生效）
- 点工具栏的「配置档」图标能进 `ProfileScreen`，标题 / 副标题 / 空状态文案 / 页脚三按钮都正常，`Back` 能回到资源包界面
- `run/logs/latest.log` 里没有 `weavepacks` 相关的 ERROR / 异常（只有 Realms 的登录噪声）

### 4.3 这次没能自动化验证的

本机 GUI 自动化（CUA）在 26.4 这个窗口上点击定位不稳，**行点击 / 拖拽 / 应用 / 保存**这些需要连续鼠标操作的流程没能完整跑一遍（现象是点击偶发落空或延迟生效）。代码层面这些路径与 26.2 完全一致（26.2 已实机验证过），本次只改了签名，但**发布前建议手工过一遍**：

- [ ] 拖拽排序：按住行右端手柄拖动，其余行让位、落点白块、松手落位
- [ ] 多选（Ctrl / Shift）+ 批量置顶 / 置底 / 启用 / 禁用
- [ ] 配置档：书签保存 → 配置档页应用 / 删除 / 重命名 / 复制一份
- [ ] 页脚 `Apply` / `Revert`：应用后留在界面、`Revert` 回到上次应用的状态并退出
- [ ] 导出 / 导入弹窗（模态框、滚动、勾选、还原文件本体）

---

## 5. 给下一次（26.4 → 26.5/27.x）的提示

1. **每次先扫三个签名**：`extractRenderState` / `extractWidgetRenderState` / `extractContent`。26.x 在持续把「上下文」往 `GuiGraphicsExtractor` 里塞，回调参数只会越来越少。
2. **鼠标坐标不要再从参数拿**，统一走 `extractor.mouseX()/mouseY()` —— 26.4 之后这是唯一来源。
3. **`blitSprite` 两个参数还在动**：1.21.x 是 `(ResourceLocation, ...)`，26.2 加了 `RenderPipeline` 首参，26.4 换成 `GuiPipeline`。写 `@WrapOperation` 之前先去字节码里抄一遍确切描述符。
4. **`Util.getPlatform()` 这一族没了**，平台相关操作现在在 `com.mojang.blaze3d.Blaze3D`（`openPath` 等）。
5. **Loom 的 Gradle 下限会跳**：升级 Loom 前先看它要求的 Gradle，同步改 wrapper，否则配置阶段就失败。

# ACL 动效规范（强制）

> 用户的硬性要求：所有动画都按这四条做，新代码与改动必须遵守。

1. **可打断优先**：使用可随时打断的过渡动画，禁止"必须从头重放"的关键帧动画。
   - 同一节点同一属性上先 `stop()` 旧 Timeline，再从当前值起新 Timeline。
2. **退场不外飞**：元素退场只移动短距离（8–16px）+ 淡出 + 轻模糊（0→4），不要飞出屏幕。
3. **图标交叉淡化**：图标切换用"旧图标淡出+缩小到 0.92+轻模糊、新图标同步淡入放大"，禁止硬切。
4. **入场快起轻收**：ease-out 曲线（前 30% 完成约 70% 位移），禁止线性匀速。

## 实现约定

- 统一入口：`com.mclauncher.ui.Motion`
  - `Motion.fadeInUp(node)`：入场，12px 上移 + 淡入 + 模糊收敛，220ms，可打断
  - `Motion.fadeOutSoft(node)`：退场，12px 位移 + 淡出 + 模糊，160ms，可打断
  - `Motion.crossFadeIcons(oldIcon, newIcon)`：图标交叉淡化，160ms
  - `Motion.run(node, key, millis, from, to, setter)`：通用可打断过渡
- 时长基准：入场 270ms、退场 210ms、图标 190ms（偏柔和；位移 9px、模糊 3px、错峰 55ms）。
- 必须尊重「减少动效」：`CardAnimator.isReducedMotion()` 为 true 时直接写终态。
- 禁止 `transition: all` 式的大包大揽：只动 `translateX/Y`、`opacity`、`scaleX/Y`、`blur radius`。

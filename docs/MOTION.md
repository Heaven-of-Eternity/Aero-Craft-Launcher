# 动效约定

统一入口 `com.mclauncher.ui.Motion`，所有动画应可被下一次操作打断。

## 规则

1. 可打断：同一节点同一属性先 `stop()` 旧 Timeline，再从当前值开始。
2. 退场不外飞：位移 8–16px + 淡出，不飞出屏幕。
3. 图标切换用交叉淡化，不硬切。
4. 入场用 ease-out，不用线性。

## 接口

- `Motion.fadeInUp(node)`：入场，上移 12px + 淡入，220ms
- `Motion.fadeOutSoft(node)`：退场，位移 12px + 淡出，160ms
- `Motion.crossFadeIcons(oldIcon, newIcon)`：图标交叉淡化，160ms
- `Motion.run(node, key, millis, from, to, setter)`：通用可打断过渡

列表错峰使用 `CardAnimator.playStaggered(nodes)`（55ms 间隔）。

开启「减少动效」时（`CardAnimator.isReducedMotion()`）直接写终态。

只动画 `translateX/Y`、`opacity`、`scaleX/Y`，不整体动画布局属性。

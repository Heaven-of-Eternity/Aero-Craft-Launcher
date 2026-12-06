package com.mclauncher.ui;

import javafx.scene.Node;
import javafx.scene.layout.StackPane;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * 4.4 页面栈导航：主页面 + 子页（push/pop + 返回）。
 * MainView 用它管理左侧导航主页面与版本详情等子页，pop 时回到上层页面。
 */
public class PageStack {

    private final StackPane contentPane;
    /** 返回栈最多保留 6 页：更早的页面不再被引用，可被 GC 回收 */
    private static final int MAX_PAGES = 6;

    private final Deque<Node> stack = new ArrayDeque<>();
    private Runnable onChanged;
    /** 导航方向：1=向右，-1=向左，0=无方向 */
    private int navDirection;

    public PageStack(StackPane contentPane) {
        this.contentPane = contentPane;
        // 内容严格裁剪到内容区：避免页面最小宽度过大时溢出窗口
        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.widthProperty().bind(contentPane.widthProperty());
        clip.heightProperty().bind(contentPane.heightProperty());
        contentPane.setClip(clip);
    }

    public void setNavDirection(int direction) {
        this.navDirection = Integer.signum(direction);
    }

    public void setOnChanged(Runnable onChanged) {
        this.onChanged = onChanged;
    }

    /** 显示主页面（清空栈，作为根页面） */
    public void showRoot(Node root) {
        stack.clear();
        stack.push(root);
        apply(root);
    }

    /** 栈顶页面（空栈返回 null） */
    public Node top() {
        return stack.peek();
    }

    /** 压入子页 */
    public void push(Node page) {
        // 离开下载页后，“返回实例”按钮不再保留
        if (!stack.isEmpty()
                && stack.peek() instanceof com.mclauncher.ui.DownloadPage download) {
            download.hideBackToInstance();
        }
        stack.push(page);
        while (stack.size() > MAX_PAGES) {
            stack.removeLast();   // 丢弃最早的历史页，释放其场景图与图片
        }
        apply(page);
    }

    /** 返回上一页；成功返回 true */
    public boolean pop() {
        if (stack.size() <= 1) {
            return false;
        }
        stack.pop();
        apply(stack.peek());
        return true;
    }

    public boolean canPop() {
        return stack.size() > 1;
    }

    private void apply(Node node) {
        node.getProperties().put("nav-dir", navDirection);
        // 切换即彻底移除旧页面：只置 opacity 的旧节点仍留在 StackPane 拦截鼠标，是“幽灵层”根因
        Animator.switchPage(contentPane, node);
        if (onChanged != null) {
            onChanged.run();
        }
    }
}

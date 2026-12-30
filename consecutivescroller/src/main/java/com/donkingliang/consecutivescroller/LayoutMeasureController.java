package com.donkingliang.consecutivescroller;

import android.view.View;
import android.view.ViewGroup;

import java.util.List;

/**
 * 测量与布局控制器，从{@link ConsecutiveScrollerLayout}中拆分出来，
 * 负责子View测量、内容尺寸计算、垂直摆放与滚动范围缓存、
 * 子View水平对齐、滚动定位基准记录，以及底部View的高度自适应。
 *
 * ViewGroup框架的onMeasure/onLayout/measureChildWithMargins回调仍保留在
 * ConsecutiveScrollerLayout中，本控制器只承载具体算法并通过包级可见的宿主字段协作。
 */
class LayoutMeasureController {

    private final ConsecutiveScrollerLayout layout;

    LayoutMeasureController(ConsecutiveScrollerLayout layout) {
        this.layout = layout;
    }

    /**
     * 测量所有子View并返回最终的[宽, 高]尺寸，setMeasuredDimension由布局类调用。
     */
    int[] onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        resetScrollToTopView();

        int contentWidth = 0;
        int contentHeight = 0;

        // 测量子view
        List<View> children = layout.getNonGoneChildren();
        int count = children.size();
        for (int i = 0; i < count; i++) {
            View child = children.get(i);

            // 父布局额外占用的高度空间，在测量子view时，子view的最大高度不大于父view的最大可用高度-heightUsed。
            int heightUsed = 0;

            // 测量底部view，并且需要自动调整高度时，计算吸顶部分占用的空间高度，作为测量子view的条件。
            heightUsed = getAdjustHeightForChild(child);

            layout.measureChildWithMargins(child, widthMeasureSpec, 0, heightMeasureSpec, heightUsed);
            contentWidth = Math.max(contentWidth, getContentWidth(child));
            contentHeight += child.getMeasuredHeight();
        }

        int width = layout.measureSize(widthMeasureSpec, contentWidth + layout.getPaddingLeft() + layout.getPaddingRight());
        int height = layout.measureSize(heightMeasureSpec, contentHeight + layout.getPaddingTop() + layout.getPaddingBottom());
        return new int[]{width, height};
    }

    /**
     * 摆放所有非GONE子View，并累加联动容器的可滚动范围。
     * 布局变化后的滚动位置校验与吸顶排序由布局类在本方法之后执行，保持原有调用顺序。
     */
    void layoutChildren() {
        layout.mScrollRange = 0;
        int childTop = layout.getPaddingTop();
        int paddingLeft = layout.getPaddingLeft();
        int paddingRight = layout.getPaddingRight();
        int parentWidth = layout.getMeasuredWidth();

        List<View> children = layout.getNonGoneChildren();
        int count = children.size();
        for (int i = 0; i < count; i++) {
            View child = children.get(i);
            int bottom = childTop + child.getMeasuredHeight();
            int left = getChildLeft(child, parentWidth, paddingLeft, paddingRight);
            child.layout(left, childTop, left + child.getMeasuredWidth(), bottom);
            childTop = bottom;
            // 联动容器可滚动最大距离
            layout.mScrollRange += child.getHeight();
        }
        // 联动容器可滚动range
        layout.mScrollRange -= layout.getMeasuredHeight() - layout.getPaddingTop() - layout.getPaddingBottom();
        // mScrollRange不能少于0
        if (layout.mScrollRange < 0) {
            layout.mScrollRange = 0;
        }
    }

    /**
     * 获取子view的left
     */
    private int getChildLeft(View child, int parentWidth, int paddingLeft, int paddingRight) {
        ConsecutiveScrollerLayout.LayoutParams lp =
                (ConsecutiveScrollerLayout.LayoutParams) child.getLayoutParams();
        switch (lp.align) {

            case RIGHT:
                return parentWidth - child.getMeasuredWidth() - paddingRight - lp.rightMargin;

            case CENTER:
                return paddingLeft + lp.leftMargin + ((parentWidth - child.getMeasuredWidth()
                        - paddingLeft - lp.leftMargin - paddingRight - lp.rightMargin) / 2);
            case LEFT:
            default:
                return paddingLeft + lp.leftMargin;
        }
    }

    private void resetScrollToTopView() {
        layout.mScrollToTopView = layout.findFirstVisibleView();
        if (layout.mScrollToTopView != null) {
            layout.mAdjust = layout.getScrollY() - layout.mScrollToTopView.getTop();
        }
    }

    private int getContentWidth(View child) {
        int contentWidth = child.getMeasuredWidth();
        ViewGroup.MarginLayoutParams params =
                (ConsecutiveScrollerLayout.LayoutParams) child.getLayoutParams();

        contentWidth += params.leftMargin;
        contentWidth += params.rightMargin;
        return contentWidth;
    }

    /**
     * 返回底部view需要调整的高度
     * 只有mAutoAdjustHeightAtBottomView=true，并且child是底部view时有值，否则返回0
     */
    int getAdjustHeightForChild(View child) {
        if (layout.mAutoAdjustHeightAtBottomView && isLastNonGoneChild(child)) {
            return getAdjustHeight();
        }
        return 0;
    }

    /**
     * 是否是最后一个非GONE的子View。
     * 不能直接用getChildAt(getChildCount() - 1)判断，因为最后一个子View可能是GONE。
     */
    private boolean isLastNonGoneChild(View child) {
        for (int i = layout.getChildCount() - 1; i >= 0; i--) {
            View c = layout.getChildAt(i);
            if (c.getVisibility() != View.GONE) {
                return c == child;
            }
        }
        return false;
    }

    /**
     * 返回底部view需要调整的高度
     * 普通吸顶模式：最后的吸顶view高度 + mAdjustHeightOffset
     * 常驻吸顶模式：所有吸顶view高度 + mAdjustHeightOffset
     * 需要过滤下沉吸顶
     */
    private int getAdjustHeight() {
        List<View> children = layout.mStickyController.getStickyChildren();

        int adjustHeight = layout.mAdjustHeightOffset;

        int count = children.size();
        if (layout.isPermanent) {
            // 常驻吸顶模式
            for (int i = 0; i < count; i++) {
                View child = children.get(i);
                if (!layout.mStickyController.isSink(child)) { // 过滤下沉吸顶View
                    adjustHeight += child.getMeasuredHeight();
                }
            }
        } else {
            // 普通吸顶模式
            for (int i = count - 1; i >= 0; i--) {
                View child = children.get(i);
                if (!layout.mStickyController.isSink(child)) { // 过滤下沉吸顶View
                    adjustHeight += child.getMeasuredHeight();
                    break;
                }
            }
        }

        return adjustHeight;
    }
}

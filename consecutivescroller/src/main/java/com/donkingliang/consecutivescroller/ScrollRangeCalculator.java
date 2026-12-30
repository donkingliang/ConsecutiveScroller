package com.donkingliang.consecutivescroller;

import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 滚动范围与可见子View计算器，从{@link ConsecutiveScrollerLayout}中拆分出来，
 * 负责子View遍历（非GONE/有效高度）、首个/最后一个可见View、滚动边界判断、
 * 联动滚动范围/偏移量/可视区的计算。
 *
 * mScrollRange缓存由布局在onLayout过程中维护，本计算器提供无状态的查询算法，
 * 通过包级可见的宿主方法和字段协作。
 */
class ScrollRangeCalculator {

    private final ConsecutiveScrollerLayout layout;

    ScrollRangeCalculator(ConsecutiveScrollerLayout layout) {
        this.layout = layout;
    }

    /**
     * 返回所有的非GONE子View
     */
    List<View> getNonGoneChildren() {
        List<View> children = new ArrayList<>();
        int count = layout.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = layout.getChildAt(i);
            if (child.getVisibility() != View.GONE) {
                children.add(child);
            }
        }
        return children;
    }

    /**
     * 返回所有高度不为0的view
     */
    List<View> getEffectiveChildren() {
        List<View> children = new ArrayList<>();
        int count = layout.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = layout.getChildAt(i);
            if (child.getVisibility() != View.GONE && child.getHeight() > 0) {
                children.add(child);
            }
        }
        return children;
    }

    View getBottomView() {
        List<View> views = getEffectiveChildren();
        if (!views.isEmpty()) {
            return views.get(views.size() - 1);
        }
        return null;
    }

    /**
     * 找到当前显示的第一个View
     */
    View findFirstVisibleView() {
        int offset = layout.getScrollY() + layout.getPaddingTop();
        List<View> children = getEffectiveChildren();
        int count = children.size();
        for (int i = 0; i < count; i++) {
            View child = children.get(i);
            if (child.getTop() <= offset && child.getBottom() > offset) {
                return child;
            }
        }
        return null;
    }

    /**
     * 找到当前显示的最后一个View
     */
    View findLastVisibleView() {
        int offset = layout.getHeight() - layout.getPaddingBottom() + layout.getScrollY();
        List<View> children = getEffectiveChildren();
        int count = children.size();
        for (int i = 0; i < count; i++) {
            View child = children.get(i);
            if (child.getTop() < offset && child.getBottom() >= offset) {
                return child;
            }
        }
        return null;
    }

    /**
     * 是否滑动到顶部
     */
    boolean isScrollTop() {
        List<View> children = getEffectiveChildren();
        int size = children.size();
        if (size > 0) {
            View child = children.get(0);

            boolean isScrollTop = layout.getScrollY() <= 0 && !ScrollUtils.canScrollVertically(child, -1);

            if (isScrollTop) {
                for (int i = size - 1; i >= 0; i--) {
                    View view = children.get(i);
                    if (ScrollUtils.isConsecutiveScrollerChild(view)
                            && ScrollUtils.canScrollVertically(view, -1)) {
                        return false;
                    }
                }
            }

            return isScrollTop;
        }
        return true;
    }

    /**
     * 是否滑动到底部
     */
    boolean isScrollBottom() {
        List<View> children = getEffectiveChildren();
        int size = children.size();
        if (size > 0) {
            View child = children.get(children.size() - 1);
            boolean isScrollBottom = layout.getScrollY() >= layout.mScrollRange && !ScrollUtils.canScrollVertically(child, 1);

            if (isScrollBottom) {
                for (int i = size - 1; i >= 0; i--) {
                    View view = children.get(i);
                    if (ScrollUtils.isConsecutiveScrollerChild(view)
                            && ScrollUtils.canScrollVertically(view, 1)) {
                        return false;
                    }
                }
            }
            return isScrollBottom;
        }
        return true;
    }

    /**
     * 容器可滚动的范围：所有子View内容范围减去父布局可视高度
     */
    int getScrollRange() {
        int scrollRange = 0;
        if (layout.getChildCount() > 0) {
            int childSize = computeVerticalScrollRange();
            int parentSpace = layout.getHeight() - layout.getPaddingTop() - layout.getPaddingBottom();
            scrollRange = Math.max(0, childSize - parentSpace);
        }
        return scrollRange;
    }

    int computeVerticalScrollRange() {
        int range = 0;

        List<View> children = getNonGoneChildren();
        int count = children.size();
        for (int i = 0; i < count; i++) {
            View child = children.get(i);
            if (!ScrollUtils.isConsecutiveScrollerChild(child)) {
                range += child.getHeight();
            } else {
                if (ScrollUtils.canScrollVertically(child)) {
                    View view = ScrollUtils.getScrolledView(child);
                    range += ScrollUtils.computeVerticalScrollRange(view) + view.getPaddingTop() + view.getPaddingBottom();
                } else {
                    range += child.getHeight();
                }
            }
        }

        return range;
    }

    int computeVerticalScrollOffset() {
        int scrollOffset = layout.getScrollY();
        List<View> children = getNonGoneChildren();
        int count = children.size();
        for (int i = 0; i < count; i++) {
            View child = children.get(i);
            if (ScrollUtils.isConsecutiveScrollerChild(child)) {
                scrollOffset += ScrollUtils.computeVerticalScrollOffset(child);
            }
        }

        return scrollOffset;
    }

    int computeVerticalScrollExtent() {
        return layout.getHeight() - layout.getPaddingTop() - layout.getPaddingBottom();
    }

    /**
     * 获取从index到最后view，所有view的滑动offset总量
     */
    int getViewsScrollOffset(int index) {
        int offset = 0;
        int count = layout.getChildCount();
        for (int i = index; i < count; i++) {
            View child = layout.getChildAt(i);
            if (child.getVisibility() != View.GONE && ScrollUtils.isConsecutiveScrollerChild(child)) {
                offset += ScrollUtils.computeVerticalScrollOffset(child);
            }
        }
        return offset;
    }
}

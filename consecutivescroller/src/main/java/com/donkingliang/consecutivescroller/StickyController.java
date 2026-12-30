package com.donkingliang.consecutivescroller;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 吸顶逻辑控制器，从{@link ConsecutiveScrollerLayout}中拆分出来，
 * 负责吸顶View的判定、排序（绘制顺序）、位置计算、常驻吸顶、
 * 吸顶状态监听以及滚动过程中的吸顶重置。
 *
 * 它持有吸顶相关状态，而滚动、测量、触摸分发等核心机制仍保留在
 * ConsecutiveScrollerLayout中，通过包级可见的方法和字段协作。
 */
class StickyController {

    private final ConsecutiveScrollerLayout layout;

    /**
     * 吸顶view到顶部的偏移量
     */
    private int mStickyOffset = 0;

    /**
     * 保存当前吸顶的view(普通吸顶模式中，正在吸顶的view只有一个)
     */
    private View mCurrentStickyView;

    /**
     * 保存当前吸顶的view(常驻吸顶模式中，正在吸顶的view可能有多个)
     */
    private final List<View> mCurrentStickyViews = new ArrayList<>();

    /**
     * 临时保存吸顶的view，用于判断吸顶view是否改变了
     */
    private final List<View> mTempStickyViews = new ArrayList<>();

    private int mOldScrollY = 0;

    /**
     * 下沉吸顶之外的吸顶View排在列表后面，用于控制绘制顺序
     */
    private final List<View> mDrawingViews = new ArrayList<>();

    /**
     * 普通吸顶模式,监听吸顶变化
     */
    private ConsecutiveScrollerLayout.OnStickyChangeListener mOnStickyChangeListener;

    /**
     * 常驻吸顶模式,监听吸顶变化
     */
    private ConsecutiveScrollerLayout.OnPermanentStickyChangeListener mOnPermanentStickyChangeListener;

    StickyController(ConsecutiveScrollerLayout layout) {
        this.layout = layout;
    }

    void initStickyOffset(int stickyOffset) {
        mStickyOffset = stickyOffset;
    }

    int getStickyOffset() {
        return mStickyOffset;
    }

    void setStickyOffset(int offset) {
        if (mStickyOffset != offset) {
            mStickyOffset = offset;
            resetSticky();
        }
    }

    View getCurrentStickyView() {
        return mCurrentStickyView;
    }

    List<View> getCurrentStickyViews() {
        // 返回副本，避免外部直接修改内部吸顶View列表
        return Collections.unmodifiableList(new ArrayList<>(mCurrentStickyViews));
    }

    ConsecutiveScrollerLayout.OnStickyChangeListener getOnStickyChangeListener() {
        return mOnStickyChangeListener;
    }

    void setOnStickyChangeListener(ConsecutiveScrollerLayout.OnStickyChangeListener l) {
        this.mOnStickyChangeListener = l;
    }

    ConsecutiveScrollerLayout.OnPermanentStickyChangeListener getOnPermanentStickyChangeListener() {
        return mOnPermanentStickyChangeListener;
    }

    void setOnPermanentStickyChangeListener(ConsecutiveScrollerLayout.OnPermanentStickyChangeListener l) {
        this.mOnPermanentStickyChangeListener = l;
    }

    boolean theChildIsStick(View child) {
        return (!layout.isPermanent && mCurrentStickyView == child)
                || (layout.isPermanent && mCurrentStickyViews.contains(child));
    }

    /**
     * 布局绘制时滚动位置发生变化，需要重新计算吸顶。
     */
    void onDrawScrollChanged(int scrollY) {
        if (mOldScrollY != scrollY) {
            mOldScrollY = scrollY;
            resetSticky();
        }
    }

    /**
     * 控制子View的绘制顺序：非下沉吸顶的吸顶View绘制在最后。
     *
     * @return 对应的真实子View索引，返回-1时由ViewGroup使用默认绘制顺序
     */
    int getChildDrawingOrder(int childCount, int drawingPosition) {
        if (mDrawingViews.size() > drawingPosition) {
            int index = layout.indexOfChild(mDrawingViews.get(drawingPosition));
            if (index != -1) {
                return index;
            }
        }
        return -1;
    }

    int getDrawingPosition(View child) {
        return mDrawingViews.indexOf(child);
    }

    /**
     * 重新排列绘制顺序列表
     */
    void sortViews() {
        List<View> list = new ArrayList<>();
        int count = layout.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = layout.getChildAt(i);
            if (!isStickyView(child) || isSink(child)) {
                list.add(child);
            }
        }

        for (int i = 0; i < count; i++) {
            View child = layout.getChildAt(i);
            if (isStickyView(child) && !isSink(child)) {
                list.add(child);
            }
        }
        mDrawingViews.clear();
        mDrawingViews.addAll(list);
    }

    /**
     * 返回所有的吸顶子View(非GONE)
     */
    List<View> getStickyChildren() {
        List<View> children = new ArrayList<>();
        int count = layout.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = layout.getChildAt(i);
            if (child.getVisibility() != View.GONE && isStickyView(child)) {
                children.add(child);
            }
        }
        return children;
    }

    /**
     * 是否是需要吸顶的View
     */
    boolean isStickyView(View child) {
        ViewGroup.LayoutParams lp = child.getLayoutParams();
        if (lp instanceof ConsecutiveScrollerLayout.LayoutParams) {
            return ((ConsecutiveScrollerLayout.LayoutParams) lp).isSticky;
        }
        return false;
    }

    /**
     * 吸顶view是否是下沉模式
     */
    boolean isSink(View stickyView) {
        ViewGroup.LayoutParams lp = stickyView.getLayoutParams();
        if (lp instanceof ConsecutiveScrollerLayout.LayoutParams) {
            return ((ConsecutiveScrollerLayout.LayoutParams) lp).isSink;
        }
        return false;
    }

    /**
     * 重置脱离吸顶的view的TranslationY
     */
    private void resetTranslationYOffSticky(View child) {
        child.setTranslationY(0);
    }

    private void resetTranslationYOffSticky(List<View> newStickyViews, List<View> oldStickyViews) {
        for (View child : oldStickyViews) {
            if (!newStickyViews.contains(child)) {
                resetTranslationYOffSticky(child);
            }
        }
    }

    /**
     * 重置吸顶
     */
    void resetSticky() {
        List<View> children = getStickyChildren();
        if (!children.isEmpty()) {
            int count = children.size();
            // 让所有的View恢复原来的状态
            for (int i = 0; i < count; i++) {
                View child = children.get(i);
                child.setTranslationY(0);
            }
            if (layout.isPermanent) {//常驻
                clearCurrentStickyView();
                permanentStickyChild(children);
            } else {

                clearCurrentStickyViews();

                // 需要吸顶的View
                View stickyView = null;
                // 下一个需要吸顶的View
                View nextStickyView = null;

                // 找到需要吸顶的View
                for (int i = count - 1; i >= 0; i--) {
                    View child = children.get(i);
                    //新增处理顶部越界下拉时，让吸顶view继续吸在顶部
                    int scrollY = layout.getScrollY();
                    boolean find = scrollY < 0 && child.getTop() + scrollY <= getStickyY();
                    if (find || child.getTop() <= getStickyY()) {
                        stickyView = child;
                        if (i != count - 1) {
                            nextStickyView = children.get(i + 1);
                        }
                        break;
                    }
                }

                View oldStickyView = mCurrentStickyView;
                View newStickyView = stickyView;

                if (stickyView != null) {
                    int offset = 0;
                    if (nextStickyView != null && !isSink(stickyView)) {
                        int mOffset = stickyView.getHeight() - (nextStickyView.getTop() - getStickyY());
                        offset = Math.max(0, mOffset);
                    }
                    stickyChild(stickyView, offset);
                }

                if (oldStickyView != newStickyView) {
                    mCurrentStickyView = newStickyView;
                    if (oldStickyView != null) {
                        resetTranslationYOffSticky(oldStickyView);
                    }
                    stickyChange(oldStickyView, newStickyView);
                }
            }
        } else {
            // 没有吸顶view
            clearCurrentStickyView();
            clearCurrentStickyViews();
        }
    }

    private void clearCurrentStickyView() {
        if (mCurrentStickyView != null) {
            View oldStickyView = mCurrentStickyView;
            mCurrentStickyView = null;
            resetTranslationYOffSticky(oldStickyView);
            stickyChange(oldStickyView, null);
        }
    }

    private void clearCurrentStickyViews() {
        if (!mCurrentStickyViews.isEmpty()) {
            for (View child : mCurrentStickyViews) {
                resetTranslationYOffSticky(child);
            }
            mCurrentStickyViews.clear();
            permanentStickyChange(mCurrentStickyViews);
        }
    }

    /**
     * 子View吸顶
     *
     * @param child
     * @param offset
     */
    private void stickyChild(View child, int offset) {
        child.setY(getStickyY() - offset);

        // 把View设置为可点击的，避免吸顶View与其他子View重叠是，触摸事件透过吸顶View传递给下面的View，
        // 导致ConsecutiveScrollerLayout追踪布局的滑动出现偏差
        child.setClickable(true);
    }

    /**
     * 获取吸顶的位置。
     */
    private int getStickyY() {
        return layout.getScrollY() + layout.getPaddingTop() + mStickyOffset;
    }

    /**
     * 子View吸顶常驻
     */
    private void permanentStickyChild(List<View> children) {
        mTempStickyViews.clear();
        for (int i = 0; i < children.size(); i++) {
            View child = children.get(i);
            int permanentHeight = getPermanentHeight(children, i);
            if (child.getTop() <= getStickyY() + permanentHeight) {
                child.setY(getStickyY() + permanentHeight);
                child.setClickable(true);
                mTempStickyViews.add(child);
            }
        }

        resetTranslationYOffSticky(mTempStickyViews, mCurrentStickyViews);

        if (!isListEqual()) {
            mCurrentStickyViews.clear();
            mCurrentStickyViews.addAll(mTempStickyViews);
            mTempStickyViews.clear();
            permanentStickyChange(mCurrentStickyViews);
        }
    }

    private int getPermanentHeight(List<View> children, int currentPosition) {
        int height = 0;
        for (int i = 0; i < currentPosition; i++) {
            View child = children.get(i);
            if (!isSink(child)) {
                height += child.getMeasuredHeight();
            }
        }
        return height;
    }

    private boolean isListEqual() {
        if (mTempStickyViews.size() == mCurrentStickyViews.size()) {
            int size = mTempStickyViews.size();
            for (int i = 0; i < size; i++) {
                if (mTempStickyViews.get(i) != mCurrentStickyViews.get(i)) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    private void stickyChange(@Nullable View oldStickyView, @Nullable View newStickyView) {
        if (mOnStickyChangeListener != null) {
            mOnStickyChangeListener.onStickyChange(oldStickyView, newStickyView);
        }
    }

    private void permanentStickyChange(@NonNull List<View> currentStickyViews) {
        if (mOnPermanentStickyChangeListener != null) {
            mOnPermanentStickyChangeListener.onStickyChange(currentStickyViews);
        }
    }
}

package com.donkingliang.consecutivescroller;

import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.core.view.ViewCompat;
import androidx.core.widget.EdgeEffectCompat;

import java.util.HashMap;

/**
 * 触摸处理类，从{@link ConsecutiveScrollerLayout}中拆分出来，
 * 负责手势方向判定、触摸事件分发、嵌套滑动预处理、边界阴影与fling速度计算。
 *
 * 它持有触摸相关的状态，而滚动、吸顶、越界回弹等核心逻辑仍保留在
 * ConsecutiveScrollerLayout中，通过包级可见的方法和字段协作。
 */
class TouchHandler {

    private final ConsecutiveScrollerLayout layout;

    /**
     * 不能用0作为未初始化的哨兵值，因为触摸点可能位于y=0的位置。
     */
    private static final int INVALID_TOUCH_Y = Integer.MIN_VALUE;

    private int mTouchY = INVALID_TOUCH_Y;
    private int mEventX;
    private int mEventY;

    private final HashMap<Integer, Float> mFixedYMap = new HashMap<>();

    private boolean mTouching = false;

    private int mActivePointerId = -1;

    private final int[] mDownLocation = new int[2];

    /**
     * 滑动方向，使用{@link ConsecutiveScrollerLayout#SCROLL_NONE}等常量
     */
    private int SCROLL_ORIENTATION = ConsecutiveScrollerLayout.SCROLL_NONE;

    /**
     * 是否正在处理被用户打断的settling状态
     */
    private boolean isBrake = false;

    /**
     * 当前触摸点下的View是否需要拦截事件
     */
    private boolean isIntercept = false;

    /**
     * 触摸的是否是不触发滚动的吸顶View
     */
    private boolean isTouchNotTriggerScrollStick = false;

    private boolean isDisallowInterceptTouchEvent = false;

    /**
     * 手指抬起时记录的fling速度
     */
    private int mAdjustYVelocity;

    /**
     * 嵌套滑动过程中，事件的纵向偏移量
     */
    private int mNestedYOffset = 0;

    /**
     * 用于判断fling速度的VelocityTracker
     */
    private VelocityTracker mVelocityTracker;

    /**
     * 用于修正fling速度的VelocityTracker
     */
    private VelocityTracker mAdjustVelocityTracker;

    private int mMaximumVelocity;
    private int mMinimumVelocity;
    private int mTouchSlop;

    TouchHandler(ConsecutiveScrollerLayout layout) {
        this.layout = layout;
        ViewConfiguration viewConfiguration = ViewConfiguration.get(layout.getContext());
        mMaximumVelocity = viewConfiguration.getScaledMaximumFlingVelocity();
        mMinimumVelocity = viewConfiguration.getScaledMinimumFlingVelocity();
        mTouchSlop = ViewConfiguration.getTouchSlop();
    }

    boolean isTouching() {
        return mTouching;
    }

    void setDisallowInterceptTouchEvent(boolean disallowIntercept) {
        isDisallowInterceptTouchEvent = disallowIntercept;
    }

    void recycleVelocityTrackers() {
        recycleVelocityTracker();
        recycleAdjustVelocityTracker();
    }

    boolean dispatchTouchEvent(MotionEvent ev) {
        final int actionIndex = ev.getActionIndex();

        if (SCROLL_ORIENTATION == ConsecutiveScrollerLayout.SCROLL_HORIZONTAL) {
            // 如果是横向滑动，设置ev的y坐标始终为开始的坐标，避免子view自己消费了垂直滑动事件。
            if (mActivePointerId != -1 && mFixedYMap.get(mActivePointerId) != null) {
                final int pointerIndex = ev.findPointerIndex(mActivePointerId);
                if (pointerIndex < 0 || pointerIndex >= ev.getPointerCount()) {
                    return false;
                }

                ev.offsetLocation(0, mFixedYMap.get(mActivePointerId) - ev.getY(pointerIndex));
            }
        }

        MotionEvent vtev = MotionEvent.obtain(ev);

        if (vtev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            mNestedYOffset = 0;
        }
        vtev.offsetLocation(0, mNestedYOffset);

        /**
         * 打断动画
         */
        layout.interceptAnimatorByAction(vtev.getAction());

        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                layout.mCurrentVelocity = 0;
                isBrake = layout.getScrollState() == ConsecutiveScrollerLayout.SCROLL_STATE_SETTLING;

                // 停止滑动
                layout.stopScroll();
                mTouching = true;
                layout.checkTargetsScroll(false, false);
                SCROLL_ORIENTATION = ConsecutiveScrollerLayout.SCROLL_NONE;
                mActivePointerId = ev.getPointerId(actionIndex);
                mFixedYMap.put(mActivePointerId, ev.getY(actionIndex));
                mEventY = (int) ev.getY(actionIndex);
                mEventX = (int) ev.getX(actionIndex);

                initOrResetAdjustVelocityTracker();
                mAdjustVelocityTracker.addMovement(vtev);

                layout.startNestedScroll(ViewCompat.SCROLL_AXIS_VERTICAL, ViewCompat.TYPE_TOUCH);

                mDownLocation[0] = ScrollUtils.getRawX(layout, ev, actionIndex);
                mDownLocation[1] = ScrollUtils.getRawY(layout, ev, actionIndex);
                isIntercept = isIntercept(mDownLocation[0], mDownLocation[1]);
                isTouchNotTriggerScrollStick = ScrollUtils.isTouchNotTriggerScrollStick(layout, mDownLocation[0], mDownLocation[1]);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                mActivePointerId = ev.getPointerId(actionIndex);
                mFixedYMap.put(mActivePointerId, ev.getY(actionIndex));
                mEventY = (int) ev.getY(actionIndex);
                mEventX = (int) ev.getX(actionIndex);
                if (!isDisallowInterceptTouchEvent) {
                    // 改变滑动的手指，如果能够拦截事件, 重新询问事件拦截
                    layout.requestDisallowInterceptTouchEvent(false);
                }
                mDownLocation[0] = ScrollUtils.getRawX(layout, ev, actionIndex);
                mDownLocation[1] = ScrollUtils.getRawY(layout, ev, actionIndex);
                isIntercept = isIntercept(mDownLocation[0], mDownLocation[1]);
                isTouchNotTriggerScrollStick = ScrollUtils.isTouchNotTriggerScrollStick(layout, mDownLocation[0], mDownLocation[1]);

                initAdjustVelocityTrackerIfNotExists();
                mAdjustVelocityTracker.addMovement(vtev);

                break;
            case MotionEvent.ACTION_MOVE:

                final int pointerIndex = ev.findPointerIndex(mActivePointerId);
                if (pointerIndex < 0 || pointerIndex >= ev.getPointerCount()) {
                    return false;
                }

                initAdjustVelocityTrackerIfNotExists();
                mAdjustVelocityTracker.addMovement(vtev);

                int offsetY = (int) ev.getY(pointerIndex) - mEventY;
                int offsetX = (int) ev.getX(pointerIndex) - mEventX;
                if (SCROLL_ORIENTATION == ConsecutiveScrollerLayout.SCROLL_NONE
                        && (isIntercept || isIntercept(ev))) {
                    if (layout.disableChildHorizontalScroll) {
                        if (Math.abs(offsetY) >= mTouchSlop) {
                            SCROLL_ORIENTATION = ConsecutiveScrollerLayout.SCROLL_VERTICAL;
                        }
                    } else {
                        if (Math.abs(offsetX) > Math.abs(offsetY)) {
                            if (Math.abs(offsetX) >= mTouchSlop) {
                                SCROLL_ORIENTATION = ConsecutiveScrollerLayout.SCROLL_HORIZONTAL;
                                // 如果是横向滑动，设置ev的y坐标始终为开始的坐标，避免子view自己消费了垂直滑动事件。
                                if (mActivePointerId != -1 && mFixedYMap.get(mActivePointerId) != null) {
                                    final int pointerIn = ev.findPointerIndex(mActivePointerId);
                                    if (pointerIn >= 0 && pointerIndex < ev.getPointerCount()) {
                                        ev.offsetLocation(0, mFixedYMap.get(mActivePointerId) - ev.getY(pointerIn));
                                    }
                                }
                            }
                        } else {
                            if (Math.abs(offsetY) >= mTouchSlop) {
                                SCROLL_ORIENTATION = ConsecutiveScrollerLayout.SCROLL_VERTICAL;
                            }
                        }
                    }

                    if (SCROLL_ORIENTATION == ConsecutiveScrollerLayout.SCROLL_NONE) {
                        return true;
                    }
                }

                mEventY = (int) ev.getY(pointerIndex);
                mEventX = (int) ev.getX(pointerIndex);

                break;
            case MotionEvent.ACTION_POINTER_UP:
                mFixedYMap.remove(ev.getPointerId(actionIndex));
                if (mActivePointerId == ev.getPointerId(actionIndex)) { // 如果松开的是活动手指, 让还停留在屏幕上的最后一根手指作为活动手指
                    // This was our active pointer going up. Choose a new
                    // active pointer and adjust accordingly.
                    // pointerIndex都是像0, 1, 2这样连续的
                    final int newPointerIndex = actionIndex == 0 ? 1 : 0;
                    mActivePointerId = ev.getPointerId(newPointerIndex);
                    mFixedYMap.put(mActivePointerId, ev.getY(newPointerIndex));
                    mEventY = (int) ev.getY(newPointerIndex);
                    mEventX = (int) ev.getX(newPointerIndex);
                    mDownLocation[0] = ScrollUtils.getRawX(layout, ev, newPointerIndex);
                    mDownLocation[1] = ScrollUtils.getRawY(layout, ev, newPointerIndex);
                    isIntercept = isIntercept(mDownLocation[0], mDownLocation[1]);
                    isTouchNotTriggerScrollStick = ScrollUtils.isTouchNotTriggerScrollStick(layout, mDownLocation[0], mDownLocation[1]);
                }
                initAdjustVelocityTrackerIfNotExists();
                mAdjustVelocityTracker.addMovement(vtev);

                break;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_UP:
                if (mAdjustVelocityTracker != null) {
                    mAdjustVelocityTracker.addMovement(vtev);
                    mAdjustVelocityTracker.computeCurrentVelocity(1000, mMaximumVelocity);
                    int yVelocity = (int) mAdjustVelocityTracker.getYVelocity();
                    layout.mCurrentVelocity = yVelocity;

                    // 记录AdjustVelocity的fling速度
                    mAdjustYVelocity = Math.max(-mMaximumVelocity, Math.min(yVelocity, mMaximumVelocity));
                    recycleAdjustVelocityTracker();
                    int touchX = ScrollUtils.getRawX(layout, ev, actionIndex);
                    int touchY = ScrollUtils.getRawY(layout, ev, actionIndex);
                    View targetView = getTouchTarget(touchX, touchY);
                    boolean canScrollVerticallyChild = ScrollUtils.canScrollVertically(targetView);
                    boolean canScrollHorizontallyChild = ScrollUtils.isHorizontalScroll(layout, touchX, touchY);
                    if (SCROLL_ORIENTATION != ConsecutiveScrollerLayout.SCROLL_VERTICAL && canScrollVerticallyChild
                            && Math.abs(yVelocity) >= mMinimumVelocity
                            && !canScrollHorizontallyChild) {
                        //如果当前是横向滑动，但是触摸的控件可以垂直滑动，并且产生垂直滑动的fling事件，
                        // 为了不让这个控件垂直fling，把事件设置为MotionEvent.ACTION_CANCEL。
                        ev.setAction(MotionEvent.ACTION_CANCEL);
                    }

                    if (SCROLL_ORIENTATION != ConsecutiveScrollerLayout.SCROLL_VERTICAL && !ScrollUtils.isConsecutiveScrollParent(layout)
                            && isIntercept(ev) && Math.abs(yVelocity) >= mMinimumVelocity) {
                        if (SCROLL_ORIENTATION == ConsecutiveScrollerLayout.SCROLL_NONE || !canScrollHorizontallyChild) {
                            layout.fling(-mAdjustYVelocity);
                        }
                    }
                }

                mEventY = 0;
                mEventX = 0;
                mTouching = false;
                mDownLocation[0] = 0;
                mDownLocation[1] = 0;
                isTouchNotTriggerScrollStick = false;
                isIntercept = false;
                layout.overSpinner();
                break;
        }

        vtev.recycle();

        boolean dispatch = layout.superDispatchTouchEvent(ev);

        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_UP:
                SCROLL_ORIENTATION = ConsecutiveScrollerLayout.SCROLL_NONE;
                mAdjustYVelocity = 0;
                mFixedYMap.clear();
                mActivePointerId = -1;
                if (layout.mScroller.isFinished()) {
                    layout.setScrollState(ConsecutiveScrollerLayout.SCROLL_STATE_IDLE);
                }
                break;
        }

        return dispatch;
    }

    boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                initOrResetVelocityTracker();
                mVelocityTracker.addMovement(ev);
                break;

            case MotionEvent.ACTION_MOVE:

                // 需要拦截事件
                if (SCROLL_ORIENTATION != ConsecutiveScrollerLayout.SCROLL_HORIZONTAL
                        && (isIntercept || isIntercept(ev))) {
                    return true;
                }
                break;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_UP:
                layout.stopNestedScroll(ViewCompat.TYPE_TOUCH);

                if (isBrake && SCROLL_ORIENTATION == ConsecutiveScrollerLayout.SCROLL_NONE) {
                    return true;
                }
                break;
        }
        return layout.superOnInterceptTouchEvent(ev);
    }

    boolean onTouchEvent(MotionEvent ev) {

        if (ScrollUtils.isConsecutiveScrollParent(layout) // 如果父级容器设置isConsecutive：true，则自己不消费滑动
                || isTouchNotTriggerScrollStick) { // 触摸正在吸顶的view，不消费滑动
            return layout.superOnTouchEvent(ev);
        }

        MotionEvent vtev = MotionEvent.obtain(ev);

        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            mNestedYOffset = 0;
        }
        vtev.offsetLocation(0, mNestedYOffset);

        final int pointerIndex = ev.findPointerIndex(mActivePointerId);
        if (pointerIndex < 0 || pointerIndex >= ev.getPointerCount()) {
            return false;
        }
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                layout.startNestedScroll(ViewCompat.SCROLL_AXIS_VERTICAL, ViewCompat.TYPE_TOUCH);

            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP:
                mTouchY = (int) ev.getY(pointerIndex);
                break;
            case MotionEvent.ACTION_MOVE:
                if (mTouchY == INVALID_TOUCH_Y) {
                    mTouchY = (int) ev.getY(pointerIndex);
                    return true;
                }

                layout.mScrollConsumed[1] = 0;
                int y = (int) ev.getY(pointerIndex);
                int deltaY = mTouchY - y;
                mTouchY = y;
                if (layout.dispatchNestedPreScroll(0, deltaY, layout.mScrollConsumed, layout.mScrollOffset, ViewCompat.TYPE_TOUCH)) {
                    deltaY -= layout.mScrollConsumed[1];
                    ev.offsetLocation(0, layout.mScrollOffset[1]);
                    mNestedYOffset += layout.mScrollOffset[1];
                    mTouchY -= layout.mScrollOffset[1];
                    layout.getParent().requestDisallowInterceptTouchEvent(true);
                }

                int oldScrollY = layout.mSecondScrollY;

                if (layout.getScrollState() != ConsecutiveScrollerLayout.SCROLL_STATE_DRAGGING) {
                    boolean startScroll = false;
                    if (layout.canScrollVertically() && Math.abs(deltaY) > 0) {
                        startScroll = true;
                    }
                    if (startScroll) {
                        layout.setScrollState(ConsecutiveScrollerLayout.SCROLL_STATE_DRAGGING);
                    }
                }

                if (layout.getScrollState() == ConsecutiveScrollerLayout.SCROLL_STATE_DRAGGING) {
                    layout.dispatchScroll(deltaY);
                }

                final int scrolledDeltaY = layout.mSecondScrollY - oldScrollY;

                if (scrolledDeltaY != 0) {
                    layout.getParent().requestDisallowInterceptTouchEvent(true);
                }

                deltaY = deltaY - scrolledDeltaY;
                if (layout.dispatchNestedScroll(0, scrolledDeltaY, 0, deltaY, layout.mScrollOffset,
                        ViewCompat.TYPE_TOUCH)) {
                    deltaY += layout.mScrollOffset[1];
                    mTouchY -= layout.mScrollOffset[1];
                    mNestedYOffset += layout.mScrollOffset[1];
                    ev.offsetLocation(0, layout.mScrollOffset[1]);
                    layout.getParent().requestDisallowInterceptTouchEvent(true);
                }

                // 判断是否显示边界阴影 额外判断是否设置了越界拖动，如果设置了越界拖动，则不显示边界阴影
                final int range = layout.getScrollRange();
                final int overscrollMode = layout.getOverScrollMode();
                boolean canOverscroll = overscrollMode == View.OVER_SCROLL_ALWAYS
                        || (overscrollMode == View.OVER_SCROLL_IF_CONTENT_SCROLLS && range > 0);
                if (canOverscroll) {
                    layout.ensureGlows();
                    final int pulledToY = oldScrollY + deltaY;
                    if (pulledToY < 0 && layout.overDragMaxDistanceOfTop <= 0) {
                        // 滑动距离超出顶部边界，设置阴影
                        EdgeEffectCompat.onPull(layout.mEdgeGlowTop, (float) deltaY / layout.getHeight(),
                                ev.getX(pointerIndex) / layout.getWidth());
                        if (!layout.mEdgeGlowBottom.isFinished()) {
                            layout.mEdgeGlowBottom.onRelease();
                        }
                    } else if (pulledToY > range && layout.overDragMaxDistanceOfBottom <= 0) {
                        // 滑动距离超出底部边界，设置阴影
                        EdgeEffectCompat.onPull(layout.mEdgeGlowBottom, (float) deltaY / layout.getHeight(),
                                1.f - ev.getX(pointerIndex)
                                        / layout.getWidth());
                        if (!layout.mEdgeGlowTop.isFinished()) {
                            layout.mEdgeGlowTop.onRelease();
                        }
                    }
                    if (layout.mEdgeGlowTop != null
                            && (!layout.mEdgeGlowTop.isFinished() || !layout.mEdgeGlowBottom.isFinished())) {
                        ViewCompat.postInvalidateOnAnimation(layout);
                    }
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                endDrag();
                mTouchY = INVALID_TOUCH_Y;
                recycleVelocityTracker();
                layout.setScrollState(ConsecutiveScrollerLayout.SCROLL_STATE_IDLE);
                break;
            case MotionEvent.ACTION_UP:
                endDrag();
                mTouchY = INVALID_TOUCH_Y;

                if (mVelocityTracker != null) {
                    mVelocityTracker.addMovement(vtev);
                    mVelocityTracker.computeCurrentVelocity(1000, mMaximumVelocity);
                    int yVelocity = (int) mVelocityTracker.getYVelocity();
                    yVelocity = Math.max(-mMaximumVelocity, Math.min(yVelocity, mMaximumVelocity));
                    if (yVelocity == 0 && mAdjustYVelocity != 0) {
                        // 如果VelocityTracker没有检测到fling速度，并且mAdjustYVelocity记录到速度，就已mAdjustYVelocity为准，
                        // 避免快速上下滑动时，fling失效。
                        yVelocity = mAdjustYVelocity;
                    }
                    layout.fling(-yVelocity);
                    recycleVelocityTracker();
                }
                break;
        }
        if (mVelocityTracker != null) {
            mVelocityTracker.addMovement(vtev);
        }
        vtev.recycle();
        return true;
    }

    private void endDrag() {
        if (layout.mEdgeGlowTop != null) {
            layout.mEdgeGlowTop.onRelease();
            layout.mEdgeGlowBottom.onRelease();
        }
    }

    //根据坐标返回触摸到的View
    private View getTouchTarget(int touchX, int touchY) {
        View targetView = null;
        // 获取可触摸的View
        for (View touchableView : layout.getNonGoneChildren()) {
            if (ScrollUtils.isTouchPointInView(touchableView, touchX, touchY)) {
                targetView = touchableView;
                break;
            }
        }
        return targetView;
    }

    /**
     * 判断是否需要拦截事件
     */
    private boolean isIntercept(MotionEvent ev) {
        final int pointerIndex = ev.findPointerIndex(mActivePointerId);
        if (pointerIndex < 0 || pointerIndex >= ev.getPointerCount()) {
            // 无效的触摸，不要往下传递
            return true;
        }
        return isIntercept(ScrollUtils.getRawX(layout, ev, pointerIndex),
                ScrollUtils.getRawY(layout, ev, pointerIndex));
    }

    /**
     * 判断是否需要拦截事件
     */
    private boolean isIntercept(int touchX, int touchY) {
        View target = getTouchTarget(touchX, touchY);
        if (target != null) {
            return ScrollUtils.isConsecutiveScrollerChild(target);
        }

        return false;
    }

    /**
     * 初始化VelocityTracker
     */
    private void initOrResetVelocityTracker() {
        if (mVelocityTracker == null) {
            mVelocityTracker = VelocityTracker.obtain();
        } else {
            mVelocityTracker.clear();
        }
    }

    /**
     * 初始化VelocityTracker
     */
    private void initVelocityTrackerIfNotExists() {
        if (mVelocityTracker == null) {
            mVelocityTracker = VelocityTracker.obtain();
        }
    }

    /**
     * 回收VelocityTracker
     */
    private void recycleVelocityTracker() {
        if (mVelocityTracker != null) {
            mVelocityTracker.recycle();
            mVelocityTracker = null;
        }
    }

    /**
     * 初始化VelocityTracker
     */
    private void initOrResetAdjustVelocityTracker() {
        if (mAdjustVelocityTracker == null) {
            mAdjustVelocityTracker = VelocityTracker.obtain();
        } else {
            mAdjustVelocityTracker.clear();
        }
    }

    /**
     * 初始化VelocityTracker
     */
    private void initAdjustVelocityTrackerIfNotExists() {
        if (mAdjustVelocityTracker == null) {
            mAdjustVelocityTracker = VelocityTracker.obtain();
        }
    }

    /**
     * 回收VelocityTracker
     */
    private void recycleAdjustVelocityTracker() {
        if (mAdjustVelocityTracker != null) {
            mAdjustVelocityTracker.recycle();
            mAdjustVelocityTracker = null;
        }
    }
}

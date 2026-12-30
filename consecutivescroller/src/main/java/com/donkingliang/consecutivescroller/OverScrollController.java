package com.donkingliang.consecutivescroller;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.view.animation.Interpolator;

/**
 * 越界滚动与回弹控制器，从{@link ConsecutiveScrollerLayout}中拆分出来，
 * 负责越界阻尼移动（黏性移动）、惯性越界后的回弹动画以及动画打断。
 *
 * 越界距离、阻尼等配置仍由ConsecutiveScrollerLayout持有（触摸分发、滚动聚合等
 * 多处逻辑共用），本控制器只负责动画引擎与移动算法，通过包级可见的宿主方法协作。
 */
class OverScrollController {

    private final ConsecutiveScrollerLayout layout;

    protected int mReboundDuration = 300;
    protected Interpolator mReboundInterpolator;
    protected ValueAnimator reboundAnimator;
    protected Runnable animationRunnable;
    private final Handler mHandler = new Handler(Looper.getMainLooper());

    OverScrollController(ConsecutiveScrollerLayout layout) {
        this.layout = layout;
        mReboundInterpolator = new OverScrollInterpolator(OverScrollInterpolator.INTERPOLATOR_VISCOUS_FLUID);
    }

    /**
     * 回弹动画是否正在执行（不包含BounceRunnable的惯性阶段）
     */
    boolean isReboundAnimatorRunning() {
        return reboundAnimator != null;
    }

    /**
     * 在动画执行时，触摸屏幕，打断动画，转为拖动状态
     *
     * @param action MotionEvent
     * @return 是否成功打断
     */
    boolean interceptAnimatorByAction(int action) {
        if (action == MotionEvent.ACTION_DOWN) {
            cancelAnimation();
        }
        return reboundAnimator != null;
    }

    /**
     * 取消越界回弹动画以及惯性滚动的回调
     */
    void cancelAnimation() {
        if (reboundAnimator != null) {
            reboundAnimator.setDuration(0);//cancel会触发End调用，可以判断0来确定是否被cancel
            reboundAnimator.cancel();//会触发 cancel 和 end 调用
            reboundAnimator = null;
        }
        if (animationRunnable != null) {
            mHandler.removeCallbacks(animationRunnable);
            animationRunnable = null;
        }
    }

    /**
     * View脱离窗口时释放全部延迟回调
     */
    void release() {
        cancelAnimation();
        mHandler.removeCallbacksAndMessages(null);
    }

    protected class BounceRunnable implements Runnable {
        int mFrame = 0;
        int mFrameDelay = 10;
        int mSmoothDistance;
        long mLastTime;
        float mOffset = 0;
        float mVelocity;

        /**
         * @param velocity 大于0 为往底部走 否则 为往顶部走
         */
        BounceRunnable(float velocity, int smoothDistance) {
            mVelocity = velocity;
            mSmoothDistance = smoothDistance;
            mLastTime = AnimationUtils.currentAnimationTimeMillis();
            mHandler.postDelayed(this, mFrameDelay);
        }

        @Override
        public void run() {
            if (animationRunnable == this) {
//                mVelocity *= Math.pow(0.45f, ++mFrame * 2);//回弹滚动数度衰减
                mVelocity *= Math.pow(0.85f, ++mFrame * 2);//回弹滚动数度衰减
                long now = AnimationUtils.currentAnimationTimeMillis();
                float t = 1f * (now - mLastTime) / 1000;
                float velocity = mVelocity * t;
                if (Math.abs(velocity) >= 1) {
                    mLastTime = now;
                    mOffset += velocity;
                    int oldScrollY = layout.getScrollY();
                    moveSpinnerInfinitely(mOffset);
                    if (oldScrollY != layout.mSecondScrollY) {
                        layout.scrollChange(layout.mSecondScrollY, oldScrollY);
                    }
                    mHandler.postDelayed(this, mFrameDelay);
                } else {
                    animationRunnable = null;
                    int startY = layout.getScrollY();
                    int duration;
                    duration = 10 * Math.min(Math.max((int) Util.px2dp(Math.abs(startY - mSmoothDistance)), 30), 100);
                    animSpinner(startY, mSmoothDistance, 0, mReboundInterpolator, duration);
                }
            }
        }
    }

    /**
     * 黏性移动
     *
     * @param spinner 偏移量
     */
    void moveSpinnerInfinitely(float spinner) {
        final View thisView = layout;

        final float maxDragHeight;

        final double M;
        final double H = Math.max(layout.getResources().getDisplayMetrics().heightPixels / 2, thisView.getHeight());
        final double x;
        final double y;
        int finalScrollY;
        if (spinner > 0) {
            //偏移量为正数 则是 底部越界 向上拖拽
            maxDragHeight = layout.overDragMaxDistanceOfBottom;
            M = maxDragHeight;
            x = Math.max(0, spinner * layout.mDragRate);
            y = Math.min(M * (1 - Math.pow(100, -x / (H == 0 ? 1 : H))), x);// 公式 y = M(1-100^(-x/H))
        } else {
            //偏移量为负数 则是 顶部越界 拖拽
            maxDragHeight = layout.overDragMaxDistanceOfTop;
            M = maxDragHeight;
            x = -Math.min(0, spinner * layout.mDragRate);
            y = -Math.min(M * (1 - Math.pow(100, -x / (H == 0 ? 1 : H))), x);// 公式 y = M(1-100^(-x/H))
        }
        int mSpinner = (int) y;
        if (Math.abs(spinner) >= 1 && mSpinner == 0) {
            mSpinner = (int) spinner;
        }
        finalScrollY = layout.getScrollY() + mSpinner;
        layout.mSecondScrollY += mSpinner;
        layout.scrollSelf(finalScrollY);
    }

    /**
     * 执行回弹动画
     *
     * @param endSpinner   目标值
     * @param startDelay   延时参数
     * @param interpolator 加速器
     * @param duration     时长
     * @return ValueAnimator or null
     */
    ValueAnimator animSpinner(int startSpinner, int endSpinner, int startDelay, Interpolator interpolator, int duration) {
        if (startSpinner != endSpinner) {
            if (reboundAnimator != null) {
                reboundAnimator.setDuration(0);//cancel会触发End调用，可以判断0来确定是否被cancel
                reboundAnimator.cancel();//会触发 cancel 和 end 调用
                reboundAnimator = null;
            }
            animationRunnable = null;
            reboundAnimator = ValueAnimator.ofInt(startSpinner, endSpinner);
            reboundAnimator.setDuration(duration);
            reboundAnimator.setInterpolator(interpolator);
            reboundAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (animation != null && animation.getDuration() == 0) {
                        /*
                         * 2020-3-15 修复
                         * onAnimationEnd 因为 cancel 调用是, 同样触发 onAnimationEnd 导致的各种问题
                         * 在取消之前调用 reboundAnimator.setDuration(0) 来标记动画被取消
                         */
                        return;
                    }
                    reboundAnimator = null;
                    layout.checkTargetsScroll(false, false);
                }
            });
            reboundAnimator.addUpdateListener(animation -> {
                int animatedValue = (int) animation.getAnimatedValue();
                int oldScrollY = layout.computeVerticalScrollOffset();
                layout.scrollSelf(animatedValue);
                layout.mSecondScrollY = layout.computeVerticalScrollOffset();
                if (oldScrollY != layout.mSecondScrollY) {
                    layout.scrollChange(layout.mSecondScrollY, oldScrollY);
                }
            });
            reboundAnimator.setStartDelay(startDelay);
            reboundAnimator.start();
            return reboundAnimator;
        }
        return null;
    }

    /**
     * 越界回弹动画
     *
     * @param velocity 速度
     */
    void animSpinnerBounce(final float velocity) {
        if (reboundAnimator == null) {
            if (velocity < 0 && layout.overDragMaxDistanceOfTop > 0) {
                //顶部越界 回弹到 0
                animationRunnable = new BounceRunnable(velocity, 0);
            } else if (velocity > 0 && layout.overDragMaxDistanceOfBottom > 0) {
                //底部越界 回弹到 mScrollRange
                animationRunnable = new BounceRunnable(velocity, layout.mScrollRange);
            }
        }
    }

    /**
     * 手势拖动结束
     * 开始执行回弹动画
     */
    void overSpinner() {
        //还在滑动中则无视
        int mScrollY = layout.getScrollY();
        if (mScrollY < 0) {
            if (reboundAnimator == null) {
                animSpinner(mScrollY, 0,
                        0, mReboundInterpolator, mReboundDuration);
            }
        } else if (mScrollY > layout.mScrollRange) {
            if (reboundAnimator == null) {
                //这里是底部回弹，需要用总滑动高度减去超出的部分
                animSpinner(mScrollY, layout.mScrollRange,
                        0, mReboundInterpolator, mReboundDuration);
            }
        }
    }
}

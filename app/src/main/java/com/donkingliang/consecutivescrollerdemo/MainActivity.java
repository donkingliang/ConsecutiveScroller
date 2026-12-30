package com.donkingliang.consecutivescrollerdemo;

import androidx.appcompat.app.AppCompatActivity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;

public class MainActivity extends AppCompatActivity {

    /**
     * 点击防抖的最小间隔
     */
    private static final long MIN_CLICK_INTERVAL = 500L;

    /**
     * 全局记录上一次点击的时间，避免短时间内重复点击打开多个页面
     */
    private static long sLastClickTime = 0L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bindActivityButton(R.id.btn_sample, SampleActivity.class);
        bindActivityButton(R.id.btn_sticky, StickyActivity.class);
        bindActivityButton(R.id.btn_sink_sticky, SinkStickyActivity.class);
        bindActivityButton(R.id.btn_consecutive, ConsecutiveActivity.class);
        bindActivityButton(R.id.btn_scroll_child, ScrollChildActivity.class);
        bindActivityButton(R.id.btn_viewpager, ViewPagerActivity.class);
        bindActivityButton(R.id.btn_viewpager2, ViewPager2Activity.class);
        bindActivityButton(R.id.btn_sticky_permanent, PermanentStickyActivity.class);
        bindActivityButton(R.id.btn_fragment, FragmentActivity.class);
    }

    /**
     * 为按钮绑定跳转到指定Activity的点击事件，并带点击防抖。
     *
     * @param viewId    按钮id
     * @param targetClass 目标Activity
     */
    private void bindActivityButton(int viewId, Class<? extends Activity> targetClass) {
        findViewById(viewId).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                long now = SystemClock.elapsedRealtime();
                if (now - sLastClickTime < MIN_CLICK_INTERVAL) {
                    // 短时间内重复点击，忽略
                    return;
                }
                sLastClickTime = now;
                startActivity(new Intent(MainActivity.this, targetClass));
            }
        });
    }

}

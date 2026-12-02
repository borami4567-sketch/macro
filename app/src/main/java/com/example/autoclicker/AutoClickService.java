package com.example.autoclicker;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.PixelFormat;
import android.graphics.PointF;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class AutoClickService extends AccessibilityService {
    public static final String PREFS_NAME = "MacroPrefs";
    public static boolean isServiceArmed = false;
    public static int macroMode = 1;
    public static AutoClickService instance = null;

    public static int clicksPerSecond = 20;
    public static float pointSpacingPx = 50f;

    private boolean isClicking = false;
    private float targetX1 = -1f, targetY1 = -1f;
    private float targetX2 = -1f, targetY2 = -1f;
    private int pointStep = 0;
    private boolean clickFirstNext = true;

    private Path drawPath = null;
    private final List<PointF> pathPoints = new ArrayList<>();
    private int currentPathIndex = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private View overlayView;
    private WindowManager windowManager;

    private final Runnable clickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isClicking || !isServiceArmed) return;

            long intervalMs = Math.max(10L, 1000L / Math.max(1, clicksPerSecond));
            long tapDurationMs = Math.min(30L, Math.max(10L, intervalMs / 2));

            if (macroMode == 1) {
                if (targetX1 < 0 || targetY1 < 0) return;
                performTap(targetX1, targetY1, tapDurationMs);
                handler.postDelayed(this, intervalMs);
            } else if (macroMode == 2) {
                if (targetX1 < 0 || targetY1 < 0 || targetX2 < 0 || targetY2 < 0) return;
                if (clickFirstNext) {
                    performTap(targetX1, targetY1, tapDurationMs);
                } else {
                    performTap(targetX2, targetY2, tapDurationMs);
                }
                clickFirstNext = !clickFirstNext;
                handler.postDelayed(this, intervalMs);
            } else if (macroMode == 3) {
                if (pathPoints.isEmpty()) return;

                PointF pt = pathPoints.get(currentPathIndex);
                performTap(pt.x, pt.y, tapDurationMs);

                currentPathIndex = (currentPathIndex + 1) % pathPoints.size();
                handler.postDelayed(this, intervalMs);
            }
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        // [추가] 서비스 연결 시 저장된 설정 불러오기
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        macroMode = prefs.getInt("macroMode", 1);
        clicksPerSecond = prefs.getInt("clicksPerSecond", 20);
        pointSpacingPx = prefs.getFloat("pointSpacingPx", 50f);
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (!isServiceArmed) {
            return super.onKeyEvent(event);
        }

        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN) {
                if (!isClicking && overlayView == null) {
                    showTargetOverlay();
                }
                return true;
            } else if (event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_UP) {
                stopClicking();
                return true;
            }
        }
        return super.onKeyEvent(event);
    }

    public void forceStopAll() {
        isClicking = false;
        pointStep = 0;
        handler.removeCallbacks(clickRunnable);
        removeOverlay();
    }

    private void showTargetOverlay() {
        if (overlayView != null) return;
        pointStep = 0;

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        overlayView = new View(this);

        if (macroMode == 3) {
            overlayView.setBackgroundColor(Color.argb(60, 0, 200, 100));
        } else {
            overlayView.setBackgroundColor(Color.argb(60, 0, 150, 255));
        }

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);

        overlayView.setOnTouchListener((v, event) -> {
            if (macroMode == 1) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    targetX1 = event.getRawX();
                    targetY1 = event.getRawY();
                    removeOverlay();
                    startClicking();
                    return true;
                }
            } else if (macroMode == 2) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    if (pointStep == 0) {
                        targetX1 = event.getRawX();
                        targetY1 = event.getRawY();
                        pointStep = 1;
                        overlayView.setBackgroundColor(Color.argb(60, 255, 100, 0));
                        Toast.makeText(this, "두 번째 클릭할 위치를 터치하세요", Toast.LENGTH_SHORT).show();
                    } else {
                        targetX2 = event.getRawX();
                        targetY2 = event.getRawY();
                        pointStep = 0;
                        removeOverlay();
                        startClicking();
                    }
                    return true;
                }
            } else if (macroMode == 3) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        drawPath = new Path();
                        drawPath.moveTo(event.getRawX(), event.getRawY());
                        pathPoints.clear();
                        pathPoints.add(new PointF(event.getRawX(), event.getRawY()));
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        if (drawPath != null) {
                            drawPath.lineTo(event.getRawX(), event.getRawY());
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (drawPath != null) {
                            drawPath.lineTo(event.getRawX(), event.getRawY());
                            extractPointsFromPath(drawPath);
                            currentPathIndex = 0;
                            removeOverlay();
                            startClicking();
                        }
                        return true;
                }
            }
            return false;
        });

        windowManager.addView(overlayView, params);

        if (macroMode == 1) {
            Toast.makeText(this, "반복 클릭할 위치를 터치하세요", Toast.LENGTH_SHORT).show();
        } else if (macroMode == 2) {
            Toast.makeText(this, "첫 번째 클릭할 위치를 터치하세요", Toast.LENGTH_SHORT).show();
        } else if (macroMode == 3) {
            Toast.makeText(this, "클릭할 동선을 화면에 드래그하세요", Toast.LENGTH_SHORT).show();
        }
    }

    private void extractPointsFromPath(Path path) {
        pathPoints.clear();
        PathMeasure pm = new PathMeasure(path, false);
        float length = pm.getLength();
        float[] pos = new float[2];

        if (length == 0f) {
            pm.getPosTan(0f, pos, null);
            pathPoints.add(new PointF(pos[0], pos[1]));
            return;
        }

        float spacing = Math.max(10f, pointSpacingPx);
        for (float distance = 0f; distance <= length; distance += spacing) {
            pm.getPosTan(distance, pos, null);
            pathPoints.add(new PointF(pos[0], pos[1]));
        }

        pm.getPosTan(length, pos, null);
        pathPoints.add(new PointF(pos[0], pos[1]));
    }

    private void removeOverlay() {
        if (overlayView != null && windowManager != null) {
            try {
                windowManager.removeView(overlayView);
            } catch (Exception ignored) {}
            overlayView = null;
        }
    }

    private void startClicking() {
        isClicking = true;
        clickFirstNext = true;
        currentPathIndex = 0;
        Toast.makeText(this, "매크로 시작 (초당 " + clicksPerSecond + "회 / 볼륨 올리기로 중지)", Toast.LENGTH_SHORT).show();
        handler.post(clickRunnable);
    }

    private void stopClicking() {
        isClicking = false;
        pointStep = 0;
        handler.removeCallbacks(clickRunnable);
        removeOverlay();
        Toast.makeText(this, "자동 클릭 중지됨", Toast.LENGTH_SHORT).show();
    }

    private void performTap(float x, float y, long durationMs) {
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription.Builder builder = new GestureDescription.Builder();
        builder.addStroke(new GestureDescription.StrokeDescription(path, 0, durationMs));
        dispatchGesture(builder.build(), null, null);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override
    public void onInterrupt() {
        forceStopAll();
        instance = null;
    }
}

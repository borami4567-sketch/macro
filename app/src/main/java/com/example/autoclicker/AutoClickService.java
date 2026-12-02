package com.example.autoclicker;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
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
    public static boolean isServiceArmed = false;
    // 1: 1지점(초당 1회), 2: 2지점 번갈아(초당 20회), 3: 드래그 동선 따라 연속 클릭
    public static int macroMode = 1;
    public static AutoClickService instance = null;

    private boolean isClicking = false;
    private float targetX1 = -1f, targetY1 = -1f;
    private float targetX2 = -1f, targetY2 = -1f;
    private int pointStep = 0;
    private boolean clickFirstNext = true;

    // [추가] 드래그 동선 좌표 리스트 및 관련 변수
    private Path drawPath = null;
    private final List<PointF> pathPoints = new ArrayList<>();
    private int currentPathIndex = 0;
    private static final float POINT_SPACING_PX = 50f; // 클릭 지점 간격 (픽셀 단위, 작을수록 촘촘함)
    private static final long PATH_CLICK_INTERVAL_MS = 50L; // 동선 클릭 속도 (50ms = 초당 20회)

    private final Handler handler = new Handler(Looper.getMainLooper());
    private View overlayView;
    private WindowManager windowManager;

    private final Runnable clickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isClicking || !isServiceArmed) return;

            if (macroMode == 1) {
                if (targetX1 < 0 || targetY1 < 0) return;
                performTap(targetX1, targetY1, 50);
                handler.postDelayed(this, 1000);
            } else if (macroMode == 2) {
                if (targetX1 < 0 || targetY1 < 0 || targetX2 < 0 || targetY2 < 0) return;
                if (clickFirstNext) {
                    performTap(targetX1, targetY1, 15);
                } else {
                    performTap(targetX2, targetY2, 15);
                }
                clickFirstNext = !clickFirstNext;
                handler.postDelayed(this, 50);
            } else if (macroMode == 3) {
                // [추가] 추출된 동선 좌표를 순서대로 클릭
                if (pathPoints.isEmpty()) return;

                PointF pt = pathPoints.get(currentPathIndex);
                performTap(pt.x, pt.y, 15);

                // 다음 좌표로 이동 (끝에 도달하면 처음 0번으로 돌아감)
                currentPathIndex = (currentPathIndex + 1) % pathPoints.size();
                handler.postDelayed(this, PATH_CLICK_INTERVAL_MS);
            }
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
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
                // [추가] 드래그 경로를 그린 후 일정 간격의 클릭 좌표로 변환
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

    // [추가] PathMeasure를 이용해 드래그 선 위의 좌표를 일정 간격으로 추출
    private void extractPointsFromPath(Path path) {
        pathPoints.clear();
        PathMeasure pm = new PathMeasure(path, false);
        float length = pm.getLength();
        float[] pos = new float[2];

        // 드래그 길이가 매우 짧아도 최소 시작점 1개는 추가
        if (length == 0f) {
            pm.getPosTan(0f, pos, null);
            pathPoints.add(new PointF(pos[0], pos[1]));
            return;
        }

        // 0부터 전체 길이까지 POINT_SPACING_PX(50px) 간격으로 좌표 추출
        for (float distance = 0f; distance <= length; distance += POINT_SPACING_PX) {
            pm.getPosTan(distance, pos, null);
            pathPoints.add(new PointF(pos[0], pos[1]));
        }

        // 마지막 끝점 좌표가 빠지지 않도록 추가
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
        Toast.makeText(this, "동선 반복 클릭 시작 (볼륨 올리기로 중지)", Toast.LENGTH_SHORT).show();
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

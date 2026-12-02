package com.example.autoclicker;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class MainActivity extends Activity {

    private static final String GITHUB_API_LATEST = "https://api.github.com/repos/borami4567-sketch/macro/releases";
    private static final String CHANNEL_ID = "macro_update_channel";
    private long downloadId = -1L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // [추가] 앱 실행 시 저장된 설정값 불러오기
        SharedPreferences prefs = getSharedPreferences(AutoClickService.PREFS_NAME, MODE_PRIVATE);
        AutoClickService.macroMode = prefs.getInt("macroMode", 1);
        AutoClickService.clicksPerSecond = prefs.getInt("clicksPerSecond", 20);
        AutoClickService.pointSpacingPx = prefs.getFloat("pointSpacingPx", 50f);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }

        ScrollView scrollView = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(60, 70, 60, 70);

        TextView guide = new TextView(this);
        guide.setText("1. 최초 1회 아래 권한들을 허용해 주세요.\n2. 사용할 매크로 모드와 속도·간격을 조절하세요 (자동 저장).\n3. [대기 모드 켜기] 후 볼륨 내리기로 시작, 볼륨 올리기로 중지합니다.\n");
        guide.setTextSize(14f);
        layout.addView(guide);

        // 1. 모드 선택
        TextView modeTitle = new TextView(this);
        modeTitle.setText("📌 매크로 모드 선택:");
        modeTitle.setTextSize(16f);
        layout.addView(modeTitle);

        RadioGroup radioGroup = new RadioGroup(this);

        RadioButton rbMode1 = new RadioButton(this);
        rbMode1.setId(1);
        rbMode1.setText("모드 1: 1개 지점 반복 클릭");
        rbMode1.setTextSize(15f);

        RadioButton rbMode2 = new RadioButton(this);
        rbMode2.setId(2);
        rbMode2.setText("모드 2: 2개 지점 번갈아 클릭");
        rbMode2.setTextSize(15f);

        RadioButton rbMode3 = new RadioButton(this);
        rbMode3.setId(3);
        rbMode3.setText("모드 3: 드래그 동선 따라 연속 클릭");
        rbMode3.setTextSize(15f);

        radioGroup.addView(rbMode1);
        radioGroup.addView(rbMode2);
        radioGroup.addView(rbMode3);

        if (AutoClickService.macroMode == 3) {
            rbMode3.setChecked(true);
        } else if (AutoClickService.macroMode == 2) {
            rbMode2.setChecked(true);
        } else {
            rbMode1.setChecked(true);
        }

        // 2. 클릭 속도 조절 슬라이더 (1 ~ 50회/초)
        TextView tvSpeed = new TextView(this);
        tvSpeed.setText("\n⚡ 클릭 속도: 초당 " + AutoClickService.clicksPerSecond + "회 (" + (1000 / AutoClickService.clicksPerSecond) + "ms 간격)");
        tvSpeed.setTextSize(15f);
        layout.addView(radioGroup);
        layout.addView(tvSpeed);

        SeekBar sbSpeed = new SeekBar(this);
        sbSpeed.setMax(49);
        sbSpeed.setProgress(Math.max(0, AutoClickService.clicksPerSecond - 1));
        sbSpeed.setPadding(0, 15, 0, 25);
        sbSpeed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int cps = progress + 1;
                AutoClickService.clicksPerSecond = cps;
                tvSpeed.setText("\n⚡ 클릭 속도: 초당 " + cps + "회 (" + (1000 / cps) + "ms 간격)");
                // [추가] 속도 변경 즉시 저장
                prefs.edit().putInt("clicksPerSecond", cps).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        layout.addView(sbSpeed);

        // 3. 지점 간격 조절 슬라이더 (10px ~ 150px, 5px 단위)
        TextView tvSpacing = new TextView(this);
        tvSpacing.setText("📏 드래그 지점 간격 (모드 3): " + (int) AutoClickService.pointSpacingPx + "px");
        tvSpacing.setTextSize(15f);
        layout.addView(tvSpacing);

        SeekBar sbSpacing = new SeekBar(this);
        sbSpacing.setMax(28);
        sbSpacing.setProgress(Math.max(0, ((int) AutoClickService.pointSpacingPx - 10) / 5));
        sbSpacing.setPadding(0, 15, 0, 30);
        sbSpacing.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int spacing = 10 + (progress * 5);
                AutoClickService.pointSpacingPx = (float) spacing;
                tvSpacing.setText("📏 드래그 지점 간격 (모드 3): " + spacing + "px");
                // [추가] 간격 변경 즉시 저장
                prefs.edit().putFloat("pointSpacingPx", (float) spacing).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        layout.addView(sbSpacing);

        // 모드 변경 시 선택된 모드 저장 (기존에 맞춰둔 속도는 그대로 유지)
        radioGroup.setOnCheckedChangeListener((group, checkedId) -> {
            AutoClickService.macroMode = checkedId;
            prefs.edit().putInt("macroMode", checkedId).apply();
            if (AutoClickService.instance != null) {
                AutoClickService.instance.forceStopAll();
            }
            String msg;
            if (checkedId == 1) msg = "모드 1 선택됨 (1지점 반복)";
            else if (checkedId == 2) msg = "모드 2 선택됨 (2지점 번갈아)";
            else msg = "모드 3 선택됨 (드래그 동선 클릭)";
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        });

        Button btnToggle = new Button(this);
        updateToggleText(btnToggle);
        btnToggle.setOnClickListener(v -> {
            AutoClickService.isServiceArmed = !AutoClickService.isServiceArmed;
            if (!AutoClickService.isServiceArmed && AutoClickService.instance != null) {
                AutoClickService.instance.forceStopAll();
            }
            updateToggleText(btnToggle);
            Toast.makeText(this, AutoClickService.isServiceArmed ? "매크로 대기 모드 켜짐" : "매크로 완전히 꺼짐 (일반 음량 모드)", Toast.LENGTH_SHORT).show();
        });
        layout.addView(btnToggle);

        Button btnOverlay = new Button(this);
        btnOverlay.setText("권한 1: 다른 앱 위에 표시 권한 허용");
        btnOverlay.setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        });
        layout.addView(btnOverlay);

        Button btnAccess = new Button(this);
        btnAccess.setText("권한 2: 접근성 서비스 켜기 (나만의 오토클리커)");
        btnAccess.setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            startActivity(intent);
        });
        layout.addView(btnAccess);

        Button btnCheckUpdate = new Button(this);
        btnCheckUpdate.setText("🔄 최신 버전 확인 (현재 v" + BuildConfig.VERSION_NAME + ")");
        btnCheckUpdate.setOnClickListener(v -> {
            Toast.makeText(this, "최신 버전을 확인 중입니다...", Toast.LENGTH_SHORT).show();
            checkForUpdates(true);
        });
        layout.addView(btnCheckUpdate);

        scrollView.addView(layout);
        setContentView(scrollView);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(onDownloadComplete, new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(onDownloadComplete, new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE));
        }

        checkForUpdates(false);
    }

    private void updateToggleText(Button btn) {
        if (AutoClickService.isServiceArmed) {
            btn.setText("🟢 현재 상태: 매크로 대기 중 (눌러서 끄기)");
        } else {
            btn.setText("⚪ 현재 상태: 매크로 꺼짐 (눌러서 켜기)");
        }
    }

    private void checkForUpdates(boolean isManual) {
        new Thread(() -> {
            try {
                URL url = new URL(GITHUB_API_LATEST);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setRequestProperty("Accept", "application/vnd.github.v3+json");
                conn.setRequestProperty("User-Agent", "AutoClicker-App");
                conn.setConnectTimeout(5000);

                if (conn.getResponseCode() == 200) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) sb.append(line);
                    reader.close();
                    
JSONArray releases = new JSONArray(sb.toString());
JSONObject release = releases.getJSONObject(0);
String tagName = release.optString("tag_name", "");
String body = release.optString("body", "");
int remoteVersionCode = 0;
for (String bLine : body.split("\n")) {
if (bLine.trim().startsWith("VERSION_CODE:")) {
remoteVersionCode = Integer.parseInt(bLine.trim().split(":")[1].trim());
}
}
String apkUrl = null;
JSONArray assets = release.optJSONArray("assets");
if (assets != null) {
for (int i = 0; i < assets.length(); i++) {
JSONObject asset = assets.getJSONObject(i);
if (asset.optString("name", "").endsWith(".apk")) {
apkUrl = asset.optString("browser_download_url");
break;
}
}
}
if (remoteVersionCode > BuildConfig.VERSION_CODE && apkUrl != null) {
final String finalApkUrl = apkUrl;
runOnUiThread(() -> {
showUpdateNotification(tagName);
showUpdateDialog(tagName, finalApkUrl);
});
} else if (isManual) {
runOnUiThread(() -> Toast.makeText(this, "현재 최신 버전입니다!", Toast.LENGTH_SHORT).show());
}
} else if (isManual) {
runOnUiThread(() -> Toast.makeText(this, "배포된 릴리즈를 찾을 수 없습니다.", Toast.LENGTH_SHORT).show());
}
} catch (Exception e) {
if (isManual) {
runOnUiThread(() -> Toast.makeText(this, "업데이트 확인 실패: 네트워크를 확인하세요.", Toast.LENGTH_SHORT).show());
}
}
}).start();
}
private void showUpdateNotification(String versionTag) {
NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "앱 업데이트 알림", NotificationManager.IMPORTANCE_HIGH);
nm.createNotificationChannel(channel);
}
Intent intent = new Intent(this, MainActivity.class);
PendingIntent pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE);
android.app.Notification.Builder builder = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
? new android.app.Notification.Builder(this, CHANNEL_ID)
: new android.app.Notification.Builder(this);
builder.setSmallIcon(android.R.drawable.stat_sys_download_done)
.setContentTitle("매크로 앱 새 버전 출시 (" + versionTag + ")")
.setContentText("터치하여 최신 버전으로 바로 업데이트하세요.")
.setContentIntent(pi)
.setAutoCancel(true);
nm.notify(1001, builder.build());
}
private void showUpdateDialog(String versionTag, String apkUrl) {
new AlertDialog.Builder(this)
.setTitle("새 버전 업데이트 (" + versionTag + ")")
.setMessage("새로운 기능이 반영된 버전이 있습니다.\n지금 바로 다운로드하여 업데이트할까요?")
.setPositiveButton("지금 업데이트", (dialog, which) -> startApkDownload(apkUrl))
.setNegativeButton("나중에", null)
.show();
}
private void startApkDownload(String apkUrl) {
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
if (!getPackageManager().canRequestPackageInstalls()) {
Toast.makeText(this, "앱 업데이트를 위해 '출처를 알 수 없는 앱 설치'를 허용해 주세요.", Toast.LENGTH_LONG).show();
Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()));
startActivity(intent);
return;
}
}
Toast.makeText(this, "업데이트 파일 다운로드 시작...", Toast.LENGTH_SHORT).show();
java.io.File oldFile = new java.io.File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "macro_update.apk");
if (oldFile.exists()) oldFile.delete();    
DownloadManager.Request request = new DownloadManager.Request(Uri.parse(apkUrl));
request.setTitle("매크로 앱 업데이트 다운로드");
request.setDescription("새 버전을 다운로드하는 중입니다...");
request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "macro_update.apk");
DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
downloadId = manager.enqueue(request);
}
private final BroadcastReceiver onDownloadComplete = new BroadcastReceiver() {
@Override
public void onReceive(Context context, Intent intent) {
long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
if (downloadId == id) {
DownloadManager manager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
Uri apkUri = manager.getUriForDownloadedFile(downloadId);
if (apkUri != null) {
Intent installIntent = new Intent(Intent.ACTION_VIEW);
installIntent.setDataAndType(apkUri, "application/vnd.android.package-archive");
installIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
startActivity(installIntent);
}
}
}
};
@Override
protected void onDestroy() {
super.onDestroy();
try {
unregisterReceiver(onDownloadComplete);
} catch (Exception ignored) {}
}
}

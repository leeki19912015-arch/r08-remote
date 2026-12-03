package io.github.r08remote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.anezium.ringhealth.HealthSample;
import com.anezium.ringhealth.RingHealthBackend;
import com.anezium.ringhealth.RingHealthSnapshot;
import com.anezium.ringhealth.SleepSession;
import com.anezium.ringhealth.StepDay;
import com.anezium.ringhealth.PeriodicSyncPolicy;
import com.anezium.ringhealth.domain.AutoMeasurementSettings;
import com.anezium.ringhealth.domain.ConnectionState;
import com.anezium.ringhealth.domain.HealthMetric;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Phone-sized wellness UI. All measurements and storage use the same upstream GATT owner. */
public final class HealthActivity extends Activity {
    private static final int PERMISSIONS = 82, EXPORT = 83, IMPORT = 84;
    private static final long CHART_WINDOW = 12L * 60L * 60L * 1000L;
    private static final long MAX_IMPORT = 25L * 1024L * 1024L;
    private static final Executor FILES = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable redraw = this::render;
    private final Consumer<RingHealthSnapshot> listener = s -> {
        snapshot = s;
        main.removeCallbacks(redraw);
        main.postDelayed(redraw, 80L);
    };
    private RingHealthSnapshot snapshot;
    private ScrollView page;
    private LinearLayout content;
    private int bg, cardColor, ink, muted, accent, onAccent, line;
    private boolean dark, visible, backupBusy;

    private String tr(String ko, String en) { return Lang.text(ko, en); }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle state) {
        dark = new RemoteSettings(this).darkTheme();
        setTheme(dark ? R.style.R08DarkTheme : R.style.R08LightTheme);
        super.onCreate(state);
        bg = dark ? 0xff101113 : 0xfff5f5f6;
        cardColor = dark ? 0xff202124 : Color.WHITE;
        ink = dark ? 0xfff4f4f5 : 0xff18181b;
        muted = dark ? 0xffa1a1aa : 0xff52525b;
        accent = dark ? 0xffc4f4e0 : 0xff16664e;
        onAccent = dark ? 0xff10231b : Color.WHITE;
        line = dark ? 0xff38393d : 0xffe4e4e7;
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0 :
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        RingHealthRuntime.uiActive(this, true);
        RingHealthRuntime.addListener(this, listener);
        snapshot = RingHealthRuntime.snapshot();
        render();
    }

    @Override protected void onPause() {
        visible = false;
        main.removeCallbacks(redraw);
        RingHealthRuntime.removeListener(listener);
        RingHealthRuntime.uiActive(this, false);
        super.onPause();
    }

    private RemoteHealthBackend backend() { return RingHealthRuntime.backend(this); }
    private boolean ready() {
        return snapshot != null && snapshot.connectionState == ConnectionState.READY
                && RingHealthRuntime.hasPermissions(this);
    }

    private void connect() {
        if (!RingHealthRuntime.hasPermissions(this)) {
            requestPermissions(RingHealthRuntime.permissions(), PERMISSIONS);
        } else {
            RingHealthRuntime.reconnect(this);
            toast(tr("연결 요청", "Connection requested"));
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == PERMISSIONS && RingHealthRuntime.hasPermissions(this)) connect();
        render();
    }

    private void render() {
        if (!visible || isFinishing() || isDestroyed()) return;
        int offset = page == null ? 0 : page.getScrollY();
        LinearLayout root = vertical();
        root.setBackgroundColor(bg);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(6), dp(16), dp(6));
        Button back = button(header, tr("뒤로", "Back"), this::finish, false);
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(72), dp(44)));
        TextView title = text(header, tr("건강", "Health"), ink, 25, true);
        title.setPadding(dp(12), 0, 0, 0);
        root.addView(header, -1, -2);

        page = new ScrollView(this);
        page.setFillViewport(true);
        content = vertical();
        content.setPadding(dp(16), 0, dp(16), dp(24));
        page.addView(content, -1, -2);
        root.addView(page, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        renderConnection();
        renderMeasurements();
        renderSteps();
        renderSleep();
        renderSync();
        renderBackup();
        text(content, tr("건강 관리 참고용이며 의료 진단용이 아닙니다. 착용 상태와 펌웨어에 따라 측정값이 달라질 수 있습니다.",
                "For wellness only, not medical diagnosis. Readings depend on fit and firmware."), muted, 12, false);
        ScrollView rendered = page;
        rendered.post(() -> rendered.scrollTo(0, offset));
    }

    private void renderConnection() {
        LinearLayout c = card(tr("반지 상태", "Ring status"));
        text(c, connection(), ink, 19, true);
        RingHealthSnapshot s = snapshot;
        String battery = s == null || s.batteryPercent < 0 ? tr("배터리 정보 없음", "Battery unavailable")
                : tr("배터리 ", "Battery ") + s.batteryPercent + "%" + (s.batteryCharging ? tr(" · 충전 중", " · Charging") : "");
        text(c, battery, muted, 14, false);
        if (!RingHealthRuntime.hasPermissions(this)) {
            text(c, tr("반지 검색 및 연결 권한이 필요합니다. Android 11 이하에서는 BLE 검색에 위치 권한이 필요합니다.",
                    "Allow ring scanning and connection. Android 11 and earlier require location permission for BLE scanning."), muted, 13, false);
        }
        button(c, tr("반지 다시 연결", "Reconnect ring"), this::connect, false);
        Button refresh = button(c, tr("배터리 새로고침", "Refresh battery"), () -> backend().requestBatteryRefresh(), false);
        refresh.setEnabled(ready());
        button(c, tr("BLE 진단", "BLE diagnostics"), () -> {
            RingHealthSnapshot state = snapshot;
            String log = state == null ? connection() : connection() + "\n\n" + String.join("\n", state.diagnostics);
            TextView t = new TextView(this);
            t.setText(log);
            t.setTextIsSelectable(true);
            t.setTextColor(ink);
            t.setPadding(dp(16), dp(12), dp(16), dp(12));
            ScrollView scroll = new ScrollView(this);
            scroll.addView(t);
            new AlertDialog.Builder(this).setTitle(tr("BLE 진단", "BLE diagnostics"))
                    .setView(scroll).setPositiveButton(tr("닫기", "Close"), null).show();
        }, false);
    }

    private String connection() {
        if (!RingHealthRuntime.hasPermissions(this)) return tr("블루투스 권한 필요", "Bluetooth permissions required");
        if (snapshot == null) return tr("연결 대기", "Waiting for ring");
        return switch (snapshot.connectionState) {
            case READY -> tr("BLE 연결됨", "BLE ready");
            case WAITING_FOR_WAKE -> tr("반지 깨우기 대기", "Waiting for ring wake");
            case DISCONNECTED_RETRYING -> tr("자동 재연결 중", "Reconnecting");
            case UNPAIRED -> tr("반지 미등록", "Ring not paired");
            case SCANNING -> tr("반지 검색 중", "Scanning");
            case BONDING -> tr("반지 페어링 중", "Pairing");
            case CONNECTING_GATT, DISCOVERING_SERVICES, ENABLING_NOTIFICATIONS, INITIALIZING ->
                    tr("BLE 연결 및 설정 중", "Connecting and configuring");
            case FATAL_ERROR -> tr("연결 오류", "Connection error");
        };
    }

    private void renderMeasurements() {
        RingHealthSnapshot s = snapshot;
        boolean busy = s != null && (s.syncing || s.activeMeasurement != null || s.autoMeasurementSettings.updating);
        if (s != null && s.activeMeasurement != null) {
            LinearLayout c = card(tr("측정 중", "Measuring"));
            text(c, metricName(s.activeMeasurement) + " · " + s.measurementStatus, ink, 16, true);
            text(c, tr("반지를 착용한 상태에서 움직이지 마세요.", "Keep the ring on and remain still."), muted, 13, false);
            button(c, tr("측정 중지", "Stop measurement"), () -> backend().cancelMeasurement("Cancelled"), false);
        }
        for (HealthMetric metric : HealthMetric.values()) {
            LinearLayout c = card(metricName(metric));
            HealthSample latest = s == null ? null : s.latest.get(metric);
            text(c, latest == null ? "—" : value(metric, latest.value()) + " " + unit(metric), ink, 30, true);
            if (latest != null) {
                text(c, date(latest.observedAtEpochMs()) + " · "
                        + (latest.source() == HealthSample.Source.MANUAL ? tr("수동", "Manual") : tr("자동", "Automatic")), muted, 12, false);
            } else {
                text(c, tr("측정 기록 없음", "No measurements"), muted, 12, false);
            }
            ArrayList<HealthSample> samples = new ArrayList<>();
            long since = System.currentTimeMillis() - CHART_WINDOW;
            if (s != null) for (HealthSample item : s.history) {
                if (item.metric() == metric && item.observedAtEpochMs() >= since
                        && Double.isFinite(item.value())) samples.add(item);
            }
            samples.sort(Comparator.comparingLong(HealthSample::observedAtEpochMs));
            text(c, tr("최근 12시간", "Last 12 hours"), muted, 12, false);
            if (!samples.isEmpty()) {
                double[] xs = new double[samples.size()], ys = new double[samples.size()];
                for (int i=0; i<samples.size(); i++) {
                    xs[i] = samples.get(i).observedAtEpochMs();
                    ys[i] = samples.get(i).value();
                }
                c.addView(new Trend(xs, ys, since, System.currentTimeMillis()), -1, dp(112));
                button(c, tr("측정 기록", "History"), () -> showHistory(metric, samples), false);
            } else text(c, tr("차트 데이터 없음", "No chart data"), muted, 12, false);
            Button measure = button(c, tr("지금 측정", "Measure now"), () -> backend().measure(metric), true);
            measure.setEnabled(ready() && !busy && s.capabilities.supportsManual(metric));
            if (metric.hasAutoSettings()) {
                AutoMeasurementSettings.MetricSetting setting = s == null
                        ? AutoMeasurementSettings.UNKNOWN : s.autoMeasurementSettings.forMetric(metric);
                toggle(c, tr("반지 자동 측정", "Ring automatic measurement"),
                        setting.enabled(), ready() && !busy && setting.loaded(), enabled -> backend().setAutoMeasurement(metric, enabled));
                if (setting.loaded()) {
                    text(c, tr("측정 간격: ", "Measurement interval: ") + setting.intervalMinutes() + tr("분", " min"), muted, 12, false);
                    if (metric == HealthMetric.HEART_RATE) {
                        Button interval = button(c, tr("심박 측정 간격", "Heart-rate interval"), () -> heartInterval(setting), false);
                        interval.setEnabled(ready() && !busy);
                    }
                }
            } else {
                text(c, tr("지원되는 수동 측정 및 저장 기록", "Manual measurements and saved history"), muted, 12, false);
            }
        }
    }

    private void heartInterval(AutoMeasurementSettings.MetricSetting setting) {
        int[] intervals = RingHealthBackend.supportedHeartRateIntervals(setting.minimumIntervalMinutes());
        String[] labels = new String[intervals.length];
        int selected = -1;
        for (int i=0; i<intervals.length; i++) {
            labels[i] = intervals[i] + tr("분", " min");
            if (intervals[i] == setting.intervalMinutes()) selected = i;
        }
        new AlertDialog.Builder(this).setTitle(tr("심박 측정 간격", "Heart-rate interval"))
                .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                    dialog.dismiss();
                    backend().setHeartRateInterval(intervals[index]);
                }).setNegativeButton(tr("취소", "Cancel"), null).show();
    }

    private void showHistory(HealthMetric metric, List<HealthSample> samples) {
        StringBuilder out = new StringBuilder();
        for (int i=samples.size()-1; i>=0; i--) {
            HealthSample item = samples.get(i);
            out.append(date(item.observedAtEpochMs())).append("  ")
                    .append(value(metric, item.value())).append(' ').append(unit(metric)).append('\n');
        }
        showText(metricName(metric), out.toString());
    }

    private void renderSteps() {
        RingHealthSnapshot s = snapshot;
        LinearLayout c = card(tr("걸음 수", "Steps"));
        boolean known = s != null && (s.lastStepSyncAt > 0 || !s.stepHistory.isEmpty());
        text(c, known ? String.format(Locale.getDefault(), "%,d", s.todaySteps) : "—", ink, 30, true);
        text(c, tr("오늘", "Today"), muted, 13, false);
        if (s == null || s.stepHistory.isEmpty()) {
            text(c, tr("기록 동기화 후 표시됩니다.", "Available after history sync."), muted, 13, false);
            return;
        }
        ArrayList<StepDay> days = new ArrayList<>(s.stepHistory);
        days.sort(Comparator.comparing(StepDay::localDate));
        int start = Math.max(0, days.size() - 7), count = days.size() - start;
        double[] xs = new double[count], ys = new double[count];
        for (int i=0; i<count; i++) { xs[i] = i; ys[i] = days.get(i+start).steps(); }
        text(c, tr("최근 기록 7일", "Last 7 recorded days"), muted, 12, false);
        c.addView(new Trend(xs, ys, 0, Math.max(1, count-1)), -1, dp(112));
        StringBuilder history = new StringBuilder();
        for (int i=days.size()-1; i>=0; i--) {
            StepDay day = days.get(i);
            history.append(day.localDate()).append("  ").append(day.steps()).append(tr("걸음", " steps")).append('\n');
        }
        button(c, tr("일별 기록", "Daily history"), () -> showText(tr("걸음 수", "Steps"), history.toString()), false);
    }

    private void renderSleep() {
        LinearLayout c = card(tr("수면", "Sleep"));
        RingHealthSnapshot s = snapshot;
        SleepSession sleep = s == null ? null : s.latestSleep;
        if (sleep == null) text(c, tr("수면 기록 없음", "No sleep data"), muted, 14, false);
        else {
            text(c, duration(sleep.totalSleepMinutes()), ink, 30, true);
            text(c, date(sleep.startEpochMs()) + " – " + date(sleep.endEpochMs()), muted, 12, false);
            int[] mins = {sleep.lightMinutes(), sleep.deepMinutes(), sleep.remMinutes(), sleep.awakeMinutes()};
            int[] colors = {0xff7797e3, 0xff4258a7, 0xffa78bfa, 0xffc49b50};
            LinearLayout bar = new LinearLayout(this);
            bar.setPadding(0, dp(8), 0, dp(8));
            for (int i=0; i<mins.length; i++) {
                if (mins[i] <= 0) continue;
                View part = new View(this);
                part.setBackgroundColor(colors[i]);
                bar.addView(part, new LinearLayout.LayoutParams(0, dp(16), mins[i]));
            }
            c.addView(bar, -1, -2);
            text(c, tr("얕은 수면 ", "Light ") + duration(mins[0]) + "   " + tr("깊은 수면 ", "Deep ") + duration(mins[1]), ink, 14, false);
            text(c, "REM " + duration(mins[2]) + "   " + tr("각성 ", "Awake ") + duration(mins[3]), ink, 14, false);
            if (!sleep.stages().isEmpty()) button(c, tr("수면 단계 상세", "Sleep stages"), () -> {
                StringBuilder out = new StringBuilder();
                for (SleepSession.Segment stage : sleep.stages()) out.append(date(stage.startEpochMs())).append("  ")
                        .append(stageName(stage.stage())).append("  ").append(duration(stage.durationMinutes())).append('\n');
                showText(tr("수면 단계", "Sleep stages"), out.toString());
            }, false);
        }
        if (s != null && !s.sleepHistory.isEmpty()) button(c, tr("수면 기록", "Sleep history"), () -> {
            StringBuilder out = new StringBuilder();
            for (SleepSession session : s.sleepHistory) out.append(date(session.startEpochMs())).append("  ")
                    .append(session.kind() == SleepSession.Kind.NAP ? tr("낮잠", "Nap") : tr("야간", "Night"))
                    .append("  ").append(duration(session.totalSleepMinutes())).append('\n');
            showText(tr("수면 기록", "Sleep history"), out.toString());
        }, false);
        if (s != null) toggle(c, tr("수면 기록 가져오기", "Import sleep history"), s.sleepSyncEnabled,
                RingHealthRuntime.hasPermissions(this), enabled -> backend().setSleepSyncEnabled(enabled));
    }

    private void renderSync() {
        LinearLayout c = card(tr("기록 동기화", "History sync"));
        RingHealthSnapshot s = snapshot;
        if (s != null) {
            text(c, s.syncStatus, muted, 13, false);
            text(c, tr("최근 자동 동기화: ", "Last autosync: ") + date(s.lastPeriodicSyncAt), muted, 12, false);
        }
        Button sync = button(c, tr("모든 지원 기록 동기화", "Sync all supported history"), () -> backend().synchronizeToday(), true);
        sync.setEnabled(ready() && !s.syncing && s.activeMeasurement == null && !s.autoMeasurementSettings.updating);
        if (s != null) {
            toggle(c, tr("자동 기록 동기화", "Automatic history sync"), s.periodicSyncEnabled,
                    RingHealthRuntime.hasPermissions(this), enabled -> backend().setPeriodicSyncEnabled(enabled));
            Button interval = button(c, tr("동기화 간격 ", "Sync interval ") + s.periodicSyncIntervalMinutes + tr("분", " min"),
                    () -> periodicInterval(s.periodicSyncIntervalMinutes), false);
            interval.setEnabled(RingHealthRuntime.hasPermissions(this));
            if (s.periodicSyncEnabled) {
                text(c, tr("다음 예정: ", "Next scheduled: ") + date(s.nextPeriodicSyncAt), muted, 12, false);
                text(c, tr("Android 절전 정책에 따라 시간이 지연될 수 있습니다.", "Android battery management may delay sync."), muted, 12, false);
            }
        }
    }

    private void periodicInterval(int selectedMinutes) {
        int[] values = PeriodicSyncPolicy.supportedIntervalsMinutes();
        String[] labels = new String[values.length];
        int selected = -1;
        for(int i=0;i<values.length;i++) { labels[i] = values[i] + tr("분", " min"); if(values[i]==selectedMinutes) selected=i; }
        new AlertDialog.Builder(this).setTitle(tr("자동 동기화 간격", "Autosync interval"))
                .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                    dialog.dismiss(); backend().setPeriodicSyncInterval(values[index]);
                }).setNegativeButton(tr("취소", "Cancel"), null).show();
    }

    private void renderBackup() {
        LinearLayout c = card(tr("기록 백업", "Data backup"));
        text(c, tr("센서 측정 기록 JSON을 선택한 위치로 내보내거나 가져옵니다. 걸음 및 수면 기록은 원본 백업 형식에 포함되지 않습니다. 건강 정보는 앱 내부에 저장됩니다.",
                "Export or import sensor-sample JSON using a location you choose. The upstream backup excludes steps and sleep. Records stay in local app storage."), muted, 13, false);
        Button export = button(c, tr("측정 기록 내보내기", "Export measurements"), () -> {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_TITLE, "r08-health-" + System.currentTimeMillis() + ".json");
            startActivityForResult(intent, EXPORT);
        }, false);
        export.setEnabled(!backupBusy);
        Button restore = button(c, tr("측정 기록 가져오기", "Import measurements"), () -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(intent, IMPORT);
        }, false);
        restore.setEnabled(!backupBusy);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (code == EXPORT) exportTo(uri);
        if (code == IMPORT) importFrom(uri);
    }

    private File tempDirectory() {
        File root = new File(getCacheDir(), "health-" + java.util.UUID.randomUUID());
        if (!root.mkdirs()) throw new IllegalStateException("Cannot create temporary directory");
        return root;
    }

    private void exportTo(Uri uri) {
        if (backupBusy) return;
        backupBusy = true;
        render();
        File directory;
        try { directory = tempDirectory(); }
        catch (RuntimeException e) { finishBackup(tr("백업 준비 실패", "Cannot prepare backup")); return; }
        backend().exportHealthData(directory, result -> {
            if (!result.success) {
                clean(directory); finishBackup(result.message); return;
            }
            FILES.execute(() -> {
                String message;
                try (InputStream in = new java.io.FileInputStream(new File(directory, result.fileName));
                     OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new java.io.IOException("No output stream");
                    copy(in, out, Long.MAX_VALUE);
                    message = tr("내보내기 완료: ", "Exported: ") + result.sampleCount;
                } catch (Exception e) { message = tr("내보내기 실패: ", "Export failed: ") + e.getMessage(); }
                clean(directory);
                String done = message;
                main.post(() -> finishBackup(done));
            });
        });
    }

    private void importFrom(Uri uri) {
        if (backupBusy) return;
        backupBusy = true;
        render();
        RemoteHealthBackend b = backend();
        FILES.execute(() -> {
            File directory = null;
            try {
                directory = tempDirectory();
                long now = System.currentTimeMillis();
                String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(new Date(now));
                File file = new File(directory, "r08-health-" + stamp + "_" + now + ".json");
                try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(file)) {
                    if (in == null) throw new java.io.IOException("No input stream");
                    copy(in, out, MAX_IMPORT);
                }
                File imported = directory;
                b.importLatestHealthData(imported, result -> {
                    clean(imported);
                    finishBackup(result.success ? tr("가져온 새 측정 기록: ", "New measurements imported: ") + result.sampleCount : result.message);
                });
            } catch (Exception e) {
                if (directory != null) clean(directory);
                main.post(() -> finishBackup(tr("가져오기 실패: ", "Import failed: ") + e.getMessage()));
            }
        });
    }

    private static void copy(InputStream in, OutputStream out, long limit) throws java.io.IOException {
        byte[] buffer = new byte[8192];
        long total = 0;
        for (int n; (n = in.read(buffer)) != -1;) {
            total += n;
            if (total > limit) throw new java.io.IOException("Backup too large");
            out.write(buffer, 0, n);
        }
    }

    private static void clean(File directory) {
        File[] files = directory.listFiles();
        if (files != null) for (File f : files) f.delete();
        directory.delete();
    }

    private void finishBackup(String message) { backupBusy = false; toast(message); render(); }
    private void toast(String message) {
        if (!isFinishing() && !isDestroyed()) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void showText(String title, String value) {
        ScrollView scroll = new ScrollView(this);
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextColor(ink);
        t.setTextIsSelectable(true);
        t.setPadding(dp(18), dp(12), dp(18), dp(12));
        scroll.addView(t);
        new AlertDialog.Builder(this).setTitle(title).setView(scroll)
                .setPositiveButton(tr("닫기", "Close"), null).show();
    }

    private String metricName(HealthMetric metric) {
        return switch (metric) {
            case HEART_RATE -> tr("심박수", "Heart rate");
            case SPO2 -> tr("산소포화도", "Blood oxygen");
            case TEMPERATURE -> tr("피부 온도", "Skin temperature");
            case HRV -> tr("심박변이도 (HRV)", "Heart rate variability");
            case STRESS -> tr("스트레스", "Stress");
        };
    }

    private String unit(HealthMetric metric) {
        return switch(metric) {
            case HEART_RATE -> "bpm";
            case SPO2 -> "%";
            case TEMPERATURE -> "°C";
            case HRV -> "ms";
            case STRESS -> tr("점", "score");
        };
    }
    private String stageName(SleepSession.Stage stage) {
        return switch(stage) {
            case LIGHT -> tr("얕은 수면", "Light");
            case DEEP -> tr("깊은 수면", "Deep");
            case REM -> "REM";
            case AWAKE -> tr("각성", "Awake");
            case UNKNOWN -> tr("미분류", "Unknown");
        };
    }
    private String date(long epoch) {
        return epoch <= 0 ? "—" : DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(epoch));
    }
    private String duration(int minutes) {
        return minutes / 60 + tr("시간 ", "h ") + minutes % 60 + tr("분", "m");
    }
    private String value(HealthMetric metric, double value) {
        return String.format(Locale.getDefault(), metric == HealthMetric.TEMPERATURE ? "%.1f" : "%.0f", value);
    }
    private LinearLayout vertical() { LinearLayout view = new LinearLayout(this); view.setOrientation(LinearLayout.VERTICAL); return view; }
    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color); shape.setCornerRadius(dp(radius)); return shape;
    }
    private LinearLayout card(String name) {
        LinearLayout c = vertical();
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(rounded(cardColor, 20));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(12);
        content.addView(c, p);
        text(c, name, ink, 18, true);
        return c;
    }
    private TextView text(LinearLayout parent, String label, int color, int size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(label); t.setTextColor(color); t.setTextSize(size);
        t.setPadding(0, dp(3), 0, dp(3));
        if(bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        parent.addView(t, -1, -2);
        return t;
    }
    private Button button(LinearLayout parent, String label, Runnable action, boolean primary) {
        Button b = new Button(this);
        b.setAllCaps(false); b.setText(label); b.setTextColor(primary ? onAccent : ink);
        b.setBackground(rounded(primary ? accent : line, 12)); b.setStateListAnimator(null);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(46)); p.topMargin = dp(8);
        parent.addView(b, p);
        return b;
    }
    private void toggle(LinearLayout parent, String label, boolean checked, boolean enabled, Consumer<Boolean> action) {
        Switch sw = new Switch(this);
        sw.setText(label); sw.setTextColor(ink); sw.setChecked(checked); sw.setEnabled(enabled);
        sw.setPadding(0, dp(6), 0, dp(6));
        sw.setOnCheckedChangeListener((view, value) -> action.accept(value));
        parent.addView(sw, -1, -2);
    }

    private final class Trend extends View {
        private final double[] x, y;
        private final double xmin, xmax, ymin, ymax;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Trend(double[] x, double[] y, double start, double end) {
            super(HealthActivity.this);
            this.x = x; this.y = y; xmin = start; xmax = Math.max(start + 1, end);
            double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
            for(double v : y) { low = Math.min(low, v); high = Math.max(high, v); }
            if (high <= low) { low -= 1; high += 1; }
            ymin = low; ymax = high;
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float left = dp(42), top = dp(16), right = getWidth()-dp(10), bottom = getHeight()-dp(18);
            if(right<=left || bottom<=top) return;
            paint.setTextSize(dp(10)); paint.setColor(muted);
            c.drawText(String.format(Locale.getDefault(), "%.1f", ymax), dp(1), top, paint);
            c.drawText(String.format(Locale.getDefault(), "%.1f", ymin), dp(1), bottom, paint);
            paint.setColor(line); paint.setStrokeWidth(dp(1));
            c.drawLine(left, top, right, top, paint);
            c.drawLine(left, bottom, right, bottom, paint);
            paint.setColor(accent); paint.setStrokeWidth(dp(2));
            float px=0,py=0;
            for(int i=0;i<y.length;i++) {
                float nx=left+(float)((Math.max(xmin,Math.min(xmax,x[i]))-xmin)/(xmax-xmin))*(right-left);
                float ny=bottom-(float)((y[i]-ymin)/(ymax-ymin))*(bottom-top);
                if(i>0) c.drawLine(px,py,nx,ny,paint);
                c.drawCircle(nx,ny,dp(2.5f),paint); px=nx; py=ny;
            }
        }
    }
}

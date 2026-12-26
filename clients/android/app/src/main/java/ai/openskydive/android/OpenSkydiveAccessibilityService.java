package ai.openskydive.android;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.accessibilityservice.AccessibilityService.ScreenshotResult;
import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class OpenSkydiveAccessibilityService extends AccessibilityService {
    private static volatile OpenSkydiveAccessibilityService active;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private volatile boolean running;
    private String apiKey;
    private String model;
    private String task;
    private String previousResult = "No action has been taken yet.";
    private int steps;
    private int screenWidth;
    private int screenHeight;
    private int taskGeneration;
    private int proposedGeneration;
    private WindowManager windowManager;
    private LinearLayout approvalOverlay;
    private JSONObject proposedAction;

    private static final int MAX_STEPS = 18;
    private static final int MAX_SCREENSHOT_EDGE = 1280;

    public static OpenSkydiveAccessibilityService current() {
        return active;
    }

    public boolean isTaskRunning() {
        return running;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        active = this;
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public void onAccessibilityEvent(android.view.accessibility.AccessibilityEvent event) {
        // Screen observation is requested only while an explicitly started task is running.
    }

    @Override
    public void onInterrupt() {
        stopTask("أوقف Android خدمة الوصول.");
    }

    @Override
    public void onDestroy() {
        stopTask(null);
        if (active == this) active = null;
        hideOverlay();
        network.shutdownNow();
        super.onDestroy();
    }

    public void beginTask(String key, String modelName, String instruction) {
        if (running) {
            showStatus("هناك مهمة تعمل بالفعل. أوقفها قبل بدء مهمة أخرى.");
            return;
        }
        int generation = ++taskGeneration;
        apiKey = key;
        model = modelName;
        task = instruction;
        previousResult = "No action has been taken yet.";
        steps = 0;
        running = true;
        showStatus("ستبدأ المهمة بعد الانتقال إلى الشاشة الرئيسية.");
        main.postDelayed(() -> {
            if (!isCurrent(generation)) return;
            performGlobalAction(GLOBAL_ACTION_HOME);
            main.postDelayed(() -> captureAndPlan(generation), 900);
        }, 350);
    }

    public void stopTask(String message) {
        running = false;
        taskGeneration++;
        apiKey = null;
        proposedAction = null;
        hideOverlay();
        if (message != null && !message.isEmpty()) showStatus(message);
    }

    private boolean isCurrent(int generation) {
        return running && taskGeneration == generation;
    }

    private void captureAndPlan(int generation) {
        if (!isCurrent(generation)) return;
        if (steps >= MAX_STEPS) {
            stopTask("توقفت المهمة بعد بلوغ حد الخطوات. ابدأ مهمة جديدة للمتابعة.");
            return;
        }
        if (containsPasswordField(getRootInActiveWindow())) {
            stopTask("توقفت لأن الشاشة تحتوي على حقل كلمة مرور. لم تُرسل لقطة هذه الشاشة.");
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            stopTask("يلزم Android 11 أو أحدث لالتقاط الشاشة بأمان.");
            return;
        }
        hideOverlay();
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
            @Override
            public void onSuccess(ScreenshotResult result) {
                if (!isCurrent(generation)) {
                    HardwareBuffer staleBuffer = result.getHardwareBuffer();
                    if (staleBuffer != null) staleBuffer.close();
                    return;
                }
                byte[] jpeg;
                try {
                    jpeg = screenshotJpeg(result);
                } catch (IllegalArgumentException | IllegalStateException | SecurityException exception) {
                    stopTask("تعذر تجهيز لقطة الشاشة.");
                    return;
                }
                if (jpeg == null) {
                    stopTask("تعذر تجهيز لقطة الشاشة.");
                    return;
                }
                showStatus("Gemini يعالج لقطة الشاشة. يمكنك إيقاف المهمة من البطاقة.");
                network.execute(() -> requestNextAction(jpeg, generation));
            }

            @Override
            public void onFailure(int errorCode) {
                if (isCurrent(generation)) stopTask("تعذر التقاط الشاشة (رمز " + errorCode + ").");
            }
        });
    }

    private byte[] screenshotJpeg(ScreenshotResult result) {
        HardwareBuffer buffer = result.getHardwareBuffer();
        if (buffer == null) return null;
        Bitmap hardwareBitmap = null;
        Bitmap source = null;
        Bitmap scaled = null;
        try {
            ColorSpace colorSpace = result.getColorSpace();
            hardwareBitmap = Bitmap.wrapHardwareBuffer(buffer, colorSpace);
            if (hardwareBitmap == null) return null;
            source = hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false);
            if (source == null) return null;
            screenWidth = source.getWidth();
            screenHeight = source.getHeight();
            float scale = Math.min(1f, (float) MAX_SCREENSHOT_EDGE / Math.max(screenWidth, screenHeight));
            if (scale < 1f) {
                scaled = Bitmap.createScaledBitmap(source, Math.round(screenWidth * scale), Math.round(screenHeight * scale), true);
            } else {
                scaled = source;
                source = null;
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            if (!scaled.compress(Bitmap.CompressFormat.JPEG, 72, output)) return null;
            return output.toByteArray();
        } finally {
            if (scaled != null) scaled.recycle();
            if (source != null) source.recycle();
            if (hardwareBitmap != null) hardwareBitmap.recycle();
            buffer.close();
        }
    }

    private void requestNextAction(byte[] jpeg, int generation) {
        if (!isCurrent(generation)) return;
        String requestKey = apiKey;
        String requestModel = model;
        String requestTask = task;
        String requestPreviousResult = previousResult;
        HttpURLConnection connection = null;
        try {
            String prompt = "You control an Android phone for the user's task. Inspect the attached current screenshot " +
                    "and return exactly one JSON object, no markdown. Allowed actions: " +
                    "{\"action\":\"tap\",\"x\":0.5,\"y\":0.5} with normalized screenshot coordinates from 0 to 1; " +
                    "{\"action\":\"swipe\",\"x1\":0.5,\"y1\":0.8,\"x2\":0.5,\"y2\":0.2}; " +
                    "{\"action\":\"type\",\"text\":\"...\"}; {\"action\":\"back\"}; " +
                    "{\"action\":\"wait\",\"seconds\":1}; or {\"action\":\"done\",\"message\":\"...\"}. " +
                    "Never enter passwords, payment details, or security codes. If the task needs a secret, ask the user to do it manually and return done. " +
                    "Only propose a single small step. User confirmation is required before every tap, swipe, type, or back action. " +
                    "User task: " + requestTask + "\nPrevious step result: " + requestPreviousResult + "\n" +
                    "Return the next safe action as JSON.";

            JSONObject imagePart = new JSONObject()
                    .put("inlineData", new JSONObject()
                            .put("mimeType", "image/jpeg")
                            .put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP)));
            JSONArray parts = new JSONArray()
                    .put(new JSONObject().put("text", prompt))
                    .put(imagePart);
            JSONObject generationConfig = new JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("maxOutputTokens", 256)
                    .put("temperature", 0.2);
            JSONObject body = new JSONObject()
                    .put("contents", new JSONArray().put(new JSONObject().put("parts", parts)))
                    .put("generationConfig", generationConfig);

            URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/"
                    + encodePath(requestModel) + ":generateContent");
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(45000);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("x-goog-api-key", requestKey);
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(bytes);
            }
            int code = connection.getResponseCode();
            InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
            String response = readBounded(stream, 128 * 1024);
            if (code < 200 || code >= 300) {
                String detail = response.length() > 600 ? response.substring(0, 600) + "..." : response;
                throw new IllegalStateException("Gemini API returned HTTP " + code + ": " + detail);
            }
            JSONObject root = new JSONObject(response);
            JSONArray candidates = root.getJSONArray("candidates");
            String resultText = candidates.getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text");
            JSONObject action = new JSONObject(resultText.trim());
            main.post(() -> {
                if (isCurrent(generation)) handleAction(action, generation);
            });
        } catch (IOException | JSONException | IllegalArgumentException | IllegalStateException exception) {
            String message = exception.getMessage() == null ? "تعذر الاتصال بـ Gemini." : exception.getMessage();
            main.post(() -> {
                if (isCurrent(generation)) stopTask(message);
            });
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private String encodePath(String value) {
        if (value == null || !value.matches("[A-Za-z0-9._-]{1,100}")) {
            throw new IllegalArgumentException("اسم النموذج غير صالح.");
        }
        return value;
    }

    private String readBounded(InputStream stream, int maxBytes) throws IOException {
        if (stream == null) throw new IllegalStateException("استجابة Gemini فارغة.");
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > maxBytes) throw new IllegalStateException("استجابة Gemini أكبر من الحد المسموح.");
                output.write(buffer, 0, count);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private void handleAction(JSONObject action, int generation) {
        if (!isCurrent(generation)) return;
        try {
            String kind = action.getString("action");
            switch (kind) {
                case "tap":
                    normalized(action, "x");
                    normalized(action, "y");
                    requestApproval(action, generation,
                            "نقرة على " + describeTarget(action.getDouble("x"), action.getDouble("y")));
                    return;
                case "swipe":
                    normalized(action, "x1");
                    normalized(action, "y1");
                    normalized(action, "x2");
                    normalized(action, "y2");
                    requestApproval(action, generation, describeSwipe(action));
                    return;
                case "type":
                    String text = action.getString("text");
                    if (text.length() > 500 || text.isEmpty()) throw new IllegalArgumentException("نص الكتابة غير صالح.");
                    String fieldLabel = focusedFieldLabel();
                    if (fieldLabel == null) throw new IllegalArgumentException("لا يوجد حقل نصي نشط للكتابة فيه.");
                    requestApproval(action, generation, "كتابة النص في " + fieldLabel + ":\n" + text);
                    return;
                case "back":
                    requestApproval(action, generation, "الرجوع إلى الشاشة السابقة");
                    return;
                case "wait":
                    int seconds = Math.max(1, Math.min(5, action.optInt("seconds", 1)));
                    previousResult = "Waited " + seconds + " second(s).";
                    steps++;
                    showStatus("انتظار قصير قبل قراءة الشاشة من جديد.");
                    main.postDelayed(() -> captureAndPlan(generation), seconds * 1000L);
                    return;
                case "done":
                    String message = action.optString("message", "اكتملت المهمة.");
                    stopTask(message.length() > 500 ? message.substring(0, 500) : message);
                    return;
                default:
                    throw new IllegalArgumentException("اقترح النموذج نوع خطوة غير مدعوم.");
            }
        } catch (JSONException | IllegalArgumentException exception) {
            stopTask("تعذر التحقق من خطوة Gemini: " + exception.getMessage());
        }
    }

    private double normalized(JSONObject action, String key) throws JSONException {
        double value = action.getDouble(key);
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0 || value > 1) {
            throw new IllegalArgumentException("إحداثيات الشاشة خارج النطاق.");
        }
        return value;
    }

    private void requestApproval(JSONObject action, int generation, String summary) {
        proposedAction = action;
        proposedGeneration = generation;
        showApproval("Gemini يقترح:\n" + summary);
    }

    private String describeTarget(double normalizedX, double normalizedY) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || screenWidth <= 0 || screenHeight <= 0) return "موضعًا على الشاشة";
        int x = (int) (normalizedX * screenWidth);
        int y = (int) (normalizedY * screenHeight);
        AccessibilityNodeInfo target = smallestNodeAt(root, x, y, 0);
        if (target == null || target.isPassword()) return "موضعًا على الشاشة";
        CharSequence description = target.getContentDescription();
        CharSequence label = description;
        if (label == null || label.length() == 0) {
            label = target.isEditable() ? null : target.getText();
        }
        if (label == null || label.length() == 0) return "عنصرًا على الشاشة";
        String value = label.toString().replace('\n', ' ').trim();
        return value.length() > 100 ? value.substring(0, 100) : value;
    }

    private AccessibilityNodeInfo smallestNodeAt(AccessibilityNodeInfo node, int x, int y, int depth) {
        if (node == null || depth > 24) return null;
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        AccessibilityNodeInfo best = bounds.contains(x, y) ? node : null;
        int bestArea = best == null ? Integer.MAX_VALUE : bounds.width() * bounds.height();
        for (int index = 0; index < node.getChildCount(); index++) {
            AccessibilityNodeInfo child = node.getChild(index);
            AccessibilityNodeInfo candidate = smallestNodeAt(child, x, y, depth + 1);
            if (candidate == null) continue;
            Rect candidateBounds = new Rect();
            candidate.getBoundsInScreen(candidateBounds);
            int area = candidateBounds.width() * candidateBounds.height();
            if (area <= bestArea) {
                best = candidate;
                bestArea = area;
            }
        }
        return best;
    }

    private String describeSwipe(JSONObject action) throws JSONException {
        double startX = action.getDouble("x1");
        double startY = action.getDouble("y1");
        double endX = action.getDouble("x2");
        double endY = action.getDouble("y2");
        String direction;
        if (Math.abs(endX - startX) > Math.abs(endY - startY)) {
            direction = endX > startX ? "أفقيًا إلى اليمين" : "أفقيًا إلى اليسار";
        } else {
            direction = endY > startY ? "إلى أسفل" : "إلى أعلى";
        }
        return "سحب " + direction + " على الشاشة";
    }

    private void approveAction() {
        JSONObject action = proposedAction;
        int generation = proposedGeneration;
        proposedAction = null;
        hideOverlay();
        if (!isCurrent(generation) || action == null) return;
        try {
            String kind = action.getString("action");
            switch (kind) {
                case "tap":
                    gesture(action.getDouble("x"), action.getDouble("y"),
                            action.getDouble("x"), action.getDouble("y"));
                    previousResult = "User approved and performed tap.";
                    break;
                case "swipe":
                    gesture(action.getDouble("x1"), action.getDouble("y1"),
                            action.getDouble("x2"), action.getDouble("y2"));
                    previousResult = "User approved and performed swipe.";
                    break;
                case "type":
                    typeIntoFocusedField(action.getString("text"));
                    previousResult = "User approved text entry.";
                    break;
                case "back":
                    if (!performGlobalAction(GLOBAL_ACTION_BACK)) throw new IllegalStateException("تعذر تنفيذ الرجوع.");
                    previousResult = "User approved and performed Back.";
                    break;
                default:
                    throw new IllegalArgumentException("نوع خطوة غير صالح.");
            }
            steps++;
            showStatus("تم تنفيذ الخطوة بموافقتك. جارٍ فحص الشاشة من جديد.");
            main.postDelayed(() -> captureAndPlan(generation), 1100);
        } catch (JSONException | IllegalArgumentException | IllegalStateException | SecurityException exception) {
            stopTask(exception.getMessage() == null ? "تعذر تنفيذ الخطوة." : exception.getMessage());
        }
    }

    private void gesture(double x1, double y1, double x2, double y2) {
        if (screenWidth <= 0 || screenHeight <= 0) throw new IllegalStateException("لا توجد لقطة شاشة حديثة.");
        float startX = coordinate(x1, screenWidth);
        float startY = coordinate(y1, screenHeight);
        float endX = coordinate(x2, screenWidth);
        float endY = coordinate(y2, screenHeight);
        Path path = new Path();
        path.moveTo(startX, startY);
        if (Math.abs(startX - endX) < 1 && Math.abs(startY - endY) < 1) {
            path.lineTo(Math.min(startX + 1, screenWidth - 1), startY);
        } else {
            path.lineTo(endX, endY);
        }
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, x1 == x2 && y1 == y2 ? 90 : 450);
        boolean accepted = dispatchGesture(new GestureDescription.Builder().addStroke(stroke).build(), null, null);
        if (!accepted) throw new IllegalStateException("رفض Android تنفيذ الإيماءة.");
    }

    private float coordinate(double normalized, int dimension) {
        return (float) Math.max(0, Math.min(dimension - 1, normalized * dimension));
    }

    private void typeIntoFocusedField(String text) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) throw new IllegalStateException("لا يوجد حقل نشط للكتابة فيه.");
        AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focused == null || !focused.isEditable()) throw new IllegalStateException("اضغط داخل حقل نصي أولًا.");
        if (focused.isPassword()) throw new IllegalStateException("الكتابة في حقول كلمات المرور ممنوعة.");
        Bundle arguments = new Bundle();
        arguments.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        if (!focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) {
            throw new IllegalStateException("تعذر إدخال النص في الحقل.");
        }
    }

    private String focusedFieldLabel() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return null;
        AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focused == null || !focused.isEditable() || focused.isPassword()) return null;
        CharSequence label = focused.getHintText();
        if (label == null || label.length() == 0) label = focused.getContentDescription();
        if (label == null || label.length() == 0) return "حقل النص النشط";
        String value = label.toString().replace('\n', ' ').trim();
        return value.length() > 80 ? value.substring(0, 80) : value;
    }

    private boolean containsPasswordField(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (node.isPassword()) return true;
        for (int index = 0; index < node.getChildCount(); index++) {
            AccessibilityNodeInfo child = node.getChild(index);
            if (child != null && containsPasswordField(child)) return true;
        }
        return false;
    }

    private void showApproval(String message) {
        hideOverlay();
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(12), dp(16), dp(12));
        panel.setBackgroundColor(0xfff7f8fa);

        TextView text = new TextView(this);
        text.setText(message);
        text.setTextSize(16);
        text.setTextColor(0xff202124);
        panel.addView(text);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        Button approve = new Button(this);
        approve.setText("موافقة وتنفيذ");
        approve.setOnClickListener(view -> approveAction());
        Button stop = new Button(this);
        stop.setText("إيقاف");
        stop.setOnClickListener(view -> stopTask("أوقفت المهمة."));
        buttons.addView(approve, new LinearLayout.LayoutParams(0, -2, 1));
        buttons.addView(stop, new LinearLayout.LayoutParams(0, -2, 1));
        panel.addView(buttons);

        addOverlay(panel);
    }

    private void showStatus(String message) {
        main.post(() -> {
            hideOverlay();
            LinearLayout panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(dp(16), dp(12), dp(16), dp(12));
            panel.setBackgroundColor(0xfff7f8fa);
            TextView text = new TextView(this);
            text.setText(message);
            text.setTextSize(15);
            text.setTextColor(0xff202124);
            panel.addView(text);
            if (running) {
                Button stop = new Button(this);
                stop.setText("إيقاف المهمة");
                stop.setOnClickListener(view -> stopTask("أوقفت المهمة."));
                panel.addView(stop);
            } else {
                Button close = new Button(this);
                close.setText("إغلاق");
                close.setOnClickListener(view -> hideOverlay());
                panel.addView(close);
            }
            addOverlay(panel);
        });
    }

    private void addOverlay(LinearLayout panel) {
        if (windowManager == null) {
            failOverlay();
            return;
        }
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP;
        params.y = dp(24);
        approvalOverlay = panel;
        try {
            windowManager.addView(panel, params);
        } catch (WindowManager.BadTokenException | IllegalStateException | SecurityException exception) {
            failOverlay(exception);
        }
    }

    private void failOverlay() {
        failOverlay(null);
    }

    private void failOverlay(RuntimeException exception) {
        approvalOverlay = null;
        running = false;
        taskGeneration++;
        apiKey = null;
        proposedAction = null;
        if (exception != null) {
            android.util.Log.e("OpenSkydiveAndroid", "Could not display the approval overlay.", exception);
        }
        android.widget.Toast.makeText(this, "تعذر عرض بطاقة الموافقة؛ أوقفت المهمة.", android.widget.Toast.LENGTH_LONG).show();
    }

    private void hideOverlay() {
        if (approvalOverlay == null || windowManager == null) return;
        try {
            windowManager.removeView(approvalOverlay);
        } catch (IllegalArgumentException ignored) {
            // The system may have removed the accessibility overlay during a window transition.
        }
        approvalOverlay = null;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

package ai.openskydive.android;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private EditText apiKeyField;
    private EditText modelField;
    private EditText taskField;
    private CheckBox disclosure;
    private TextView status;
    private Button startButton;
    private Button stopButton;

    @Override
    protected void onCreate(android.os.Bundle state) {
        super.onCreate(state);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshServiceState();
    }

    private void buildUi() {
        int pad = dp(20);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Open Skydive على Android");
        title.setTextSize(24);
        title.setTextColor(0xff202124);
        content.addView(title, matchWrap());

        TextView intro = new TextView(this);
        intro.setText("نسخة تجريبية تستخدم Gemini عبر الإنترنت. ستُرسل لقطات الشاشة إلى Google وقد تُحتسب رسوم على استخدام API. يطلب التطبيق موافقتك قبل كل نقرة أو كتابة أو رجوع.");
        intro.setTextSize(15);
        intro.setPadding(0, dp(10), 0, dp(16));
        content.addView(intro, matchWrap());

        apiKeyField = field("مفتاح Gemini API", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        apiKeyField.setSaveEnabled(false);
        apiKeyField.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        content.addView(apiKeyField, matchWrap());

        modelField = field("اسم النموذج", InputType.TYPE_CLASS_TEXT);
        modelField.setText("gemini-2.5-flash");
        content.addView(modelField, matchWrap());

        taskField = field("اكتب ما تريد من المساعد فعله", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        taskField.setMinLines(3);
        taskField.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        content.addView(taskField, matchWrap());

        disclosure = new CheckBox(this);
        disclosure.setText("أوافق على إرسال لقطات الشاشة وتعليماتي إلى Google Gemini لإنجاز المهمة.");
        disclosure.setTextSize(14);
        content.addView(disclosure, matchWrap());

        Button settingsButton = new Button(this);
        settingsButton.setText("إعداد صلاحية الوصول للشاشة");
        settingsButton.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        content.addView(settingsButton, matchWrap());

        startButton = new Button(this);
        startButton.setText("ابدأ المهمة");
        startButton.setOnClickListener(v -> startTask());
        content.addView(startButton, matchWrap());

        stopButton = new Button(this);
        stopButton.setText("إيقاف");
        stopButton.setEnabled(false);
        stopButton.setOnClickListener(v -> {
            OpenSkydiveAccessibilityService service = OpenSkydiveAccessibilityService.current();
            if (service != null) service.stopTask("أوقفت المهمة.");
            setRunning(false);
        });
        content.addView(stopButton, matchWrap());

        status = new TextView(this);
        status.setTextSize(14);
        status.setPadding(0, dp(12), 0, 0);
        content.addView(status, matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(content);
        setContentView(scroll);
        refreshServiceState();
    }

    private EditText field(String hint, int inputType) {
        EditText edit = new EditText(this);
        edit.setHint(hint);
        edit.setInputType(inputType);
        edit.setTextSize(16);
        edit.setSingleLine(false);
        edit.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams params = matchWrap();
        params.bottomMargin = dp(10);
        edit.setLayoutParams(params);
        return edit;
    }

    private void startTask() {
        String apiKey = apiKeyField.getText().toString().trim();
        String model = modelField.getText().toString().trim();
        String task = taskField.getText().toString().trim();

        if (apiKey.isEmpty() || model.isEmpty() || task.isEmpty()) {
            status.setText("أدخل مفتاح API واسم النموذج والمهمة.");
            return;
        }
        if (task.length() > 1200) {
            status.setText("اجعل وصف المهمة أقصر من 1200 حرف.");
            return;
        }
        if (!disclosure.isChecked()) {
            status.setText("وافق على إرسال لقطات الشاشة إلى Gemini أولًا.");
            return;
        }
        OpenSkydiveAccessibilityService service = OpenSkydiveAccessibilityService.current();
        if (service == null) {
            status.setText("فعّل صلاحية Open Skydive من إعدادات إمكانية الوصول، ثم ارجع إلى هنا.");
            return;
        }
        if (service.isTaskRunning()) {
            status.setText("هناك مهمة تعمل بالفعل. أوقفها قبل بدء مهمة أخرى.");
            setRunning(true);
            return;
        }
        service.beginTask(apiKey, model, task);
        if (!service.isTaskRunning()) return;
        apiKeyField.setText("");
        disclosure.setChecked(false);
        setRunning(true);
        status.setText("بدأت المهمة. انتظر ظهور بطاقة الموافقة فوق التطبيق.");
    }

    private void refreshServiceState() {
        if (status == null) return;
        if (!isAccessibilityEnabled()) {
            status.setText("فعّل خدمة إمكانية الوصول كي يستطيع التطبيق قراءة الشاشة وتنفيذ الخطوات التي توافق عليها.");
        } else {
            status.setText("الخدمة مفعّلة. مفتاح API لا يُحفظ في التطبيق.");
        }
        OpenSkydiveAccessibilityService service = OpenSkydiveAccessibilityService.current();
        setRunning(service != null && service.isTaskRunning());
    }

    private boolean isAccessibilityEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        String expected = new ComponentName(this, OpenSkydiveAccessibilityService.class).flattenToString();
        for (String component : enabled.split(":")) {
            if (expected.equalsIgnoreCase(component)) return true;
        }
        return false;
    }

    private void setRunning(boolean running) {
        startButton.setEnabled(!running);
        stopButton.setEnabled(running);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

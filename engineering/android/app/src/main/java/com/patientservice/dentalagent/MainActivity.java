package com.patientservice.dentalagent;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public final class MainActivity extends Activity {
    private static final String LOG_TAG = "DentalAgentValidation";
    private static final int REQUEST_RECORD_AUDIO = 100;
    private FramedSocketClient socket;
    private TinycapMicStreamer mic;
    private AgentController controller;
    private PrevisitClient previsitClient;
    private PrevisitCoordinator previsitCoordinator;
    private PostvisitClient postvisitClient;
    private PostvisitCoordinator postvisitCoordinator;
    private DeviceWorkflowClient deviceWorkflowClient;
    private final PcmPlayer player = new PcmPlayer();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final RealtimeAgentPanelState realtimeAgentState = new RealtimeAgentPanelState();

    private TextView connectionText;
    private TextView statusText;
    private TextView levelText;
    private TextView speakerText;
    private TextView transcriptText;
    private TextView translationText;
    private TextView entitiesText;
    private TextView historyText;
    private TextView agentComplaintHistoryText;
    private TextView agentObservationText;
    private TextView agentExplanationText;
    private TextView agentOptionsText;
    private TextView agentEffectRiskFeeText;
    private TextView agentQuestionsText;
    private TextView agentEntitiesText;
    private TextView previsitStatusText;
    private TextView previsitSummaryText;
    private TextView previsitConsentText;
    private Button doctorButton;
    private Button patientButton;
    private Button repeatButton;
    private Button pauseButton;
    private Button endButton;
    private Button showQrButton;
    private Button startConsultationButton;
    private Button previsitTab;
    private Button consultationTab;
    private Button postvisitTab;
    private Button createdTab;
    private Button doctorConfirmationTab;
    private FrameLayout stageContainer;
    private View previsitPage;
    private View consultationPage;
    private View postvisitPage;
    private Button previsitDetailsButton;
    private TextView previsitDetailsText;
    private TextView postvisitStatusText;
    private TextView postvisitSummaryText;
    private Button postvisitQrButton;
    private Spinner languagePairSpinner;

    private int ttsSampleRate;
    private int ttsChannels;
    private boolean sessionReady;
    private boolean consultationStarted;
    private boolean consultationEnded;
    private VisitStagePolicy.Stage currentStage = VisitStagePolicy.Stage.PREVISIT;
    private PrevisitState latestPrevisitState;
    private PostvisitState latestPostvisitState;
    private Dialog previsitDialog;
    private ImageView previsitQrImage;
    private TextView previsitQrStatus;
    private Dialog postvisitDialog;
    private ImageView postvisitQrImage;
    private TextView postvisitQrStatus;
    private boolean qrOpenedWhilePending;
    private String visitId = "";
    private String deviceToken = "";
    private DeviceBinding deviceBinding;
    private String latestTranscript = "等待双方开始对话";
    private String latestTranslation = "译文将在这里显示";
    private String latestEntities = "";
    private String latestFinalSpeaker = "";
    private final List<String> history = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setContentView(buildUi());
        hideSystemBars();
        deviceWorkflowClient = new DeviceWorkflowClient("http://127.0.0.1:8780");
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQUEST_RECORD_AUDIO);
        }
        showPairingDialog();
    }

    @Override
    protected void onDestroy() {
        if (previsitDialog != null && previsitDialog.isShowing()) previsitDialog.dismiss();
        if (previsitCoordinator != null) {
            previsitCoordinator.closeQr();
            previsitCoordinator.close();
        }
        if (previsitClient != null) previsitClient.close();
        if (postvisitCoordinator != null) postvisitCoordinator.close();
        if (postvisitClient != null) postvisitClient.close();
        if (deviceWorkflowClient != null) deviceWorkflowClient.close();
        if (postvisitDialog != null && postvisitDialog.isShowing()) postvisitDialog.dismiss();
        if (mic != null) mic.close();
        if (socket != null) socket.close();
        super.onDestroy();
    }

    private void hideSystemBars() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                );
            }
        }
    }

    private void showPairingDialog() {
        EditText input = new EditText(this);
        input.setHint("六位设备配对码");
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setPadding(dp(18), dp(12), dp(18), dp(12));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("绑定本次就诊")
                .setMessage("请输入管理员页面生成的设备配对码。")
                .setView(input)
                .setNegativeButton("退出", (value, which) -> finish())
                .setPositiveButton("绑定", null)
                .setCancelable(false)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    String code = input.getText().toString().trim();
                    if (code.length() != 6) {
                        input.setError("请输入六位配对码");
                        return;
                    }
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                    deviceWorkflowClient.pair(code, "RK3576-ROOM", new PrevisitClient.Callback<>() {
                        @Override public void onSuccess(DeviceBinding binding) {
                            runOnUiThread(() -> {
                                dialog.dismiss();
                                activateBinding(binding);
                            });
                        }

                        @Override public void onError(int statusCode, String message) {
                            runOnUiThread(() -> {
                                input.setError(message);
                                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                            });
                        }
                    });
                }));
        dialog.show();
    }

    private void activateBinding(DeviceBinding binding) {
        deviceBinding = binding;
        visitId = binding.visitId;
        deviceToken = binding.deviceToken;
        setupServices();
        languagePairSpinner.setSelection(LanguagePairSelection.indexOf(
                binding.patientLanguage, binding.doctorLanguage));
        languagePairSpinner.setEnabled(false);
        applySelectedLanguages();
        previsitCoordinator.start();
        statusText.setText("已绑定 " + binding.patientDisplayName + "，等待完成诊前准备");
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(246, 248, 252));

        root.addView(buildStageNavigation(), matchWrap(54));
        stageContainer = new FrameLayout(this);
        previsitPage = buildPrevisitPage();
        consultationPage = buildConsultationPage();
        postvisitPage = buildPostvisitPage();
        stageContainer.addView(previsitPage, new FrameLayout.LayoutParams(-1, -1));
        stageContainer.addView(consultationPage, new FrameLayout.LayoutParams(-1, -1));
        stageContainer.addView(postvisitPage, new FrameLayout.LayoutParams(-1, -1));
        consultationPage.setVisibility(View.GONE);
        postvisitPage.setVisibility(View.GONE);
        root.addView(stageContainer, new LinearLayout.LayoutParams(-1, 0, 1f));
        return root;
    }

    private View buildStageNavigation() {
        LinearLayout navigation = new LinearLayout(this);
        navigation.setOrientation(LinearLayout.HORIZONTAL);
        navigation.setGravity(Gravity.CENTER);
        navigation.setPadding(dp(16), dp(4), dp(16), dp(4));
        navigation.setBackgroundColor(Color.WHITE);
        createdTab = actionButton("① 建档", Color.rgb(220, 252, 231), Color.rgb(22, 101, 52));
        previsitTab = actionButton("② 诊前准备", Color.rgb(37, 99, 235), Color.WHITE);
        consultationTab = actionButton("③ 诊中沟通", Color.rgb(229, 231, 235), Color.rgb(55, 65, 81));
        doctorConfirmationTab = actionButton("④ 医生确认", Color.rgb(229, 231, 235), Color.rgb(55, 65, 81));
        postvisitTab = actionButton("⑤ 患者查看", Color.rgb(229, 231, 235), Color.rgb(55, 65, 81));
        previsitTab.setOnClickListener(view -> showStage(VisitStagePolicy.Stage.PREVISIT));
        consultationTab.setOnClickListener(view -> showStage(VisitStagePolicy.Stage.CONSULTATION));
        postvisitTab.setOnClickListener(view -> showStage(VisitStagePolicy.Stage.POSTVISIT));
        doctorConfirmationTab.setOnClickListener(view -> showStage(VisitStagePolicy.Stage.POSTVISIT));
        createdTab.setEnabled(false);
        navigation.addView(createdTab, new LinearLayout.LayoutParams(0, dp(46), 0.8f));
        navigation.addView(previsitTab, new LinearLayout.LayoutParams(0, dp(46), 1f));
        LinearLayout.LayoutParams consultationParams = new LinearLayout.LayoutParams(0, dp(46), 1f);
        consultationParams.setMarginStart(dp(8));
        navigation.addView(consultationTab, consultationParams);
        LinearLayout.LayoutParams doctorParams = new LinearLayout.LayoutParams(0, dp(46), 1f);
        doctorParams.setMarginStart(dp(8));
        navigation.addView(doctorConfirmationTab, doctorParams);
        LinearLayout.LayoutParams postvisitParams = new LinearLayout.LayoutParams(0, dp(46), 1f);
        postvisitParams.setMarginStart(dp(8));
        navigation.addView(postvisitTab, postvisitParams);

        languagePairSpinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_item,
                LanguagePairSelection.labels()
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        languagePairSpinner.setAdapter(adapter);
        languagePairSpinner.setSelection(0);
        languagePairSpinner.setBackground(roundRect(Color.rgb(30, 64, 175), 12));
        LinearLayout.LayoutParams pairParams = new LinearLayout.LayoutParams(dp(240), dp(46));
        pairParams.setMarginStart(dp(14));
        navigation.addView(languagePairSpinner, pairParams);

        connectionText = text("", 1, Color.TRANSPARENT, false);
        connectionText.setVisibility(View.GONE);
        return navigation;
    }

    private View buildPrevisitPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), dp(14), dp(24), dp(18));
        page.addView(buildPrevisitSummary(), matchWrap(170));
        LinearLayout details = card();
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(22), dp(16), dp(22), dp(16));
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(text("医生查看患者诊前信息", 20, Color.rgb(17, 24, 39), true),
                new LinearLayout.LayoutParams(0, -2, 1f));
        previsitDetailsButton = actionButton("查看完整诊前信息",
                Color.rgb(219, 234, 254), Color.rgb(30, 64, 175));
        previsitDetailsButton.setTextSize(14);
        previsitDetailsButton.setEnabled(false);
        previsitDetailsButton.setOnClickListener(view -> togglePrevisitDetails());
        header.addView(previsitDetailsButton, new LinearLayout.LayoutParams(dp(240), dp(52)));
        details.addView(header);
        ScrollView scroll = new ScrollView(this);
        previsitDetailsText = text("患者尚未提交诊前信息", 17, Color.rgb(55, 65, 81), false);
        previsitDetailsText.setLineSpacing(dp(6), 1f);
        scroll.addView(previsitDetailsText, matchWrap(0));
        scroll.setVisibility(View.GONE);
        scroll.setTag("previsit-details-scroll");
        details.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        page.addView(details, new LinearLayout.LayoutParams(-1, 0, 1f));
        return page;
    }

    private View buildConsultationPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setPadding(dp(24), dp(16), dp(24), dp(16));
        content.addView(buildConversationPanel(), new LinearLayout.LayoutParams(0, -1, 3f));
        content.addView(new SpaceView(this), new LinearLayout.LayoutParams(dp(18), 1));
        content.addView(buildStatusPanel(), new LinearLayout.LayoutParams(0, -1, 1f));
        page.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));
        page.addView(buildControls(), matchWrap(100));
        return page;
    }

    private View buildPostvisitPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), dp(18), dp(24), dp(22));
        LinearLayout card = card();
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(28), dp(22), dp(28), dp(22));
        card.addView(text("患者版诊后小结", 25, Color.rgb(17, 24, 39), true));
        postvisitStatusText = text("沟通尚未结束，暂无诊后小结", 18,
                Color.rgb(146, 64, 14), true);
        postvisitStatusText.setPadding(0, dp(12), 0, dp(16));
        card.addView(postvisitStatusText);
        ScrollView scroll = new ScrollView(this);
        postvisitSummaryText = text("医生完整记录请在 Web 查看。", 18,
                Color.rgb(55, 65, 81), false);
        postvisitSummaryText.setLineSpacing(dp(7), 1f);
        scroll.addView(postvisitSummaryText, matchWrap(0));
        card.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.END);
        Button refresh = actionButton("刷新确认状态", Color.rgb(229, 231, 235), Color.rgb(31, 41, 55));
        refresh.setOnClickListener(view -> postvisitCoordinator.refresh());
        postvisitQrButton = actionButton("显示患者手机二维码", Color.rgb(37, 99, 235), Color.WHITE);
        postvisitQrButton.setVisibility(View.GONE);
        postvisitQrButton.setOnClickListener(view -> showPostvisitQr());
        actions.addView(refresh, new LinearLayout.LayoutParams(dp(220), dp(58)));
        LinearLayout.LayoutParams qrParams = new LinearLayout.LayoutParams(dp(270), dp(58));
        qrParams.setMarginStart(dp(12));
        actions.addView(postvisitQrButton, qrParams);
        card.addView(actions);
        page.addView(card, new LinearLayout.LayoutParams(-1, -1));
        return page;
    }

    private void showStage(VisitStagePolicy.Stage stage) {
        boolean listening = controller != null
                && controller.state() == SessionState.Value.LISTENING;
        VisitStagePolicy.Decision decision = VisitStagePolicy.manual(
                stage, currentStage, listening, consultationEnded);
        if (decision.pauseMic() && controller != null) {
            runAction(controller::pause);
            pauseButton.setText("继续");
            statusText.setText("切换页面，采音已暂停；返回诊中后请点击继续");
        }
        currentStage = decision.stage();
        previsitPage.setVisibility(currentStage == VisitStagePolicy.Stage.PREVISIT
                ? View.VISIBLE : View.GONE);
        consultationPage.setVisibility(currentStage == VisitStagePolicy.Stage.CONSULTATION
                ? View.VISIBLE : View.GONE);
        postvisitPage.setVisibility(currentStage == VisitStagePolicy.Stage.POSTVISIT
                ? View.VISIBLE : View.GONE);
        if (currentStage == VisitStagePolicy.Stage.POSTVISIT) {
            if (decision.restrictionMessage() != null && latestPostvisitState == null) {
                postvisitStatusText.setText(decision.restrictionMessage());
                postvisitSummaryText.setText("结束诊中沟通并由医生确认后，患者版小结才会显示。");
                postvisitQrButton.setVisibility(View.GONE);
            }
            if (decision.refreshPostvisit() && postvisitCoordinator != null) {
                postvisitCoordinator.start();
            }
        }
        styleStageTabs();
    }

    private void styleStageTabs() {
        styleStageTab(createdTab, false, !visitId.isEmpty());
        styleStageTab(previsitTab, currentStage == VisitStagePolicy.Stage.PREVISIT,
                latestPrevisitState != null && latestPrevisitState.type != PrevisitState.Type.PENDING);
        styleStageTab(consultationTab, currentStage == VisitStagePolicy.Stage.CONSULTATION,
                consultationEnded);
        boolean published = latestPostvisitState != null
                && latestPostvisitState.type == PostvisitState.Type.PUBLISHED;
        styleStageTab(doctorConfirmationTab,
                currentStage == VisitStagePolicy.Stage.POSTVISIT && !published, published);
        styleStageTab(postvisitTab,
                currentStage == VisitStagePolicy.Stage.POSTVISIT && published, published);
    }

    private void styleStageTab(Button button, boolean selected, boolean completed) {
        int background = selected
                ? Color.rgb(37, 99, 235)
                : completed ? Color.rgb(220, 252, 231) : Color.rgb(229, 231, 235);
        int foreground = selected
                ? Color.WHITE
                : completed ? Color.rgb(22, 101, 52) : Color.rgb(55, 65, 81);
        button.setTextColor(foreground);
        button.setBackground(roundRect(background, 14));
    }

    private void togglePrevisitDetails() {
        ScrollView scroll = previsitPage.findViewWithTag("previsit-details-scroll");
        boolean opening = scroll.getVisibility() != View.VISIBLE;
        scroll.setVisibility(opening ? View.VISIBLE : View.GONE);
        previsitDetailsButton.setText(opening ? "收起完整信息" : "查看完整诊前信息");
    }

    private void renderPrevisitDetails(PrevisitState state) {
        ScrollView scroll = previsitPage.findViewWithTag("previsit-details-scroll");
        if (state.intakeDetails.isEmpty()) {
            previsitDetailsText.setText("患者尚未提交诊前信息");
            previsitDetailsButton.setEnabled(false);
            previsitDetailsButton.setText("查看完整诊前信息");
            scroll.setVisibility(View.GONE);
            return;
        }
        previsitDetailsButton.setEnabled(true);
        previsitDetailsText.setText(String.join("\n\n",
                detailLine("本次目标", state.intakeDetails.get("goal")),
                detailLine("主要症状", state.intakeDetails.get("concerns")),
                detailLine("既往牙科操作", state.intakeDetails.get("previousDental")),
                detailLine("疾病史", state.intakeDetails.get("medicalHistory")),
                detailLine("过敏史", state.intakeDetails.get("allergies")),
                detailLine("当前用药", state.intakeDetails.get("medications")),
                detailLine("妊娠相关", state.intakeDetails.get("pregnancy")),
                detailLine("既往麻醉问题", state.intakeDetails.get("anesthesiaIssues")),
                detailLine("出血或抗凝相关", state.intakeDetails.get("bleedingRisk")),
                detailLine("费用构成", selectedLabel(state.intakeDetails.get("wantsCosts"))),
                detailLine("恢复时间", selectedLabel(state.intakeDetails.get("wantsRecovery"))),
                detailLine("替代方案", selectedLabel(state.intakeDetails.get("wantsAlternatives"))),
                detailLine("AI 辅助授权", consentLabel(state.intakeDetails.get("aiConsent"))),
                detailLine("录音授权", consentLabel(state.intakeDetails.get("audioConsent")))
        ));
    }

    private static String detailLine(String label, String value) {
        return label + "：" + valueOrDash(value);
    }

    private static String selectedLabel(String value) {
        return "true".equals(value) ? "希望了解" : "未选择";
    }

    private static String consentLabel(String value) {
        return "true".equals(value) ? "已同意" : "未同意";
    }

    private View buildPrevisitSummary() {
        LinearLayout summary = new LinearLayout(this);
        summary.setOrientation(LinearLayout.VERTICAL);
        summary.setPadding(dp(24), dp(10), dp(24), dp(10));
        summary.setBackgroundColor(Color.rgb(238, 243, 251));

        LinearLayout information = new LinearLayout(this);
        information.setOrientation(LinearLayout.HORIZONTAL);
        information.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.addView(text("患者诊前登记", 18, Color.rgb(17, 24, 39), true));
        previsitStatusText = text("正在读取本次就诊…", 14, Color.rgb(75, 85, 99), false);
        heading.addView(previsitStatusText);
        information.addView(heading, new LinearLayout.LayoutParams(dp(250), -2));

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(16), 0, dp(16), 0);
        previsitSummaryText = text(
                "尚未提交 · 请患者使用手机扫码填写",
                15,
                Color.rgb(55, 65, 81),
                true
        );
        previsitSummaryText.setMaxLines(3);
        previsitConsentText = text(
                "诊前登记完成前不启动采音",
                13,
                Color.rgb(146, 64, 14),
                false
        );
        details.addView(previsitSummaryText);
        details.addView(previsitConsentText);
        information.addView(details, new LinearLayout.LayoutParams(0, -2, 1f));
        summary.addView(information, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        showQrButton = actionButton("显示全屏二维码", Color.rgb(37, 99, 235), Color.WHITE);
        showQrButton.setTextSize(15);
        showQrButton.setOnClickListener(view -> showPrevisitQr());
        actions.addView(showQrButton, new LinearLayout.LayoutParams(dp(220), dp(58)));

        startConsultationButton = actionButton(
                "开始诊中翻译",
                Color.rgb(15, 118, 110),
                Color.WHITE
        );
        startConsultationButton.setTextSize(15);
        startConsultationButton.setVisibility(View.GONE);
        startConsultationButton.setOnClickListener(view -> confirmIdentityAndBegin());
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(dp(200), dp(58));
        startParams.setMarginStart(dp(10));
        actions.addView(startConsultationButton, startParams);
        summary.addView(actions, new LinearLayout.LayoutParams(-1, dp(58)));
        return summary;
    }

    private View buildConversationPanel() {
        LinearLayout panel = card();
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(24), dp(20), dp(24), dp(18));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        speakerText = text("尚未选择说话人", 18, Color.rgb(55, 65, 81), true);
        header.addView(speakerText, new LinearLayout.LayoutParams(0, -2, 1f));
        levelText = text("输入电平 0", 14, Color.rgb(107, 114, 128), false);
        header.addView(levelText);
        panel.addView(header);

        TextView originalLabel = text("原文", 14, Color.rgb(107, 114, 128), false);
        originalLabel.setPadding(0, dp(16), 0, dp(4));
        panel.addView(originalLabel);
        transcriptText = text(latestTranscript, 29, Color.rgb(17, 24, 39), true);
        transcriptText.setMinHeight(dp(88));
        panel.addView(transcriptText, matchWrap(0));

        TextView translationLabel = text("译文", 14, Color.rgb(107, 114, 128), false);
        translationLabel.setPadding(0, dp(14), 0, dp(4));
        panel.addView(translationLabel);
        translationText = text(latestTranslation, 27, Color.rgb(30, 64, 175), true);
        translationText.setMinHeight(dp(84));
        panel.addView(translationText, matchWrap(0));

        entitiesText = text("", 15, Color.rgb(146, 64, 14), true);
        entitiesText.setPadding(0, dp(10), 0, dp(8));
        panel.addView(entitiesText);

        TextView historyLabel = text("本次对话", 14, Color.rgb(107, 114, 128), false);
        historyLabel.setPadding(0, dp(8), 0, dp(6));
        panel.addView(historyLabel);
        ScrollView scroll = new ScrollView(this);
        historyText = text("暂无已完成对话", 16, Color.rgb(75, 85, 99), false);
        historyText.setLineSpacing(dp(4), 1f);
        scroll.addView(historyText, matchWrap(0));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        return panel;
    }

    private View buildStatusPanel() {
        LinearLayout panel = card();
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(16), dp(18), dp(14));
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(text("实时 Agent", 20, Color.rgb(17, 24, 39), true),
                new LinearLayout.LayoutParams(0, -2, 1f));
        heading.addView(badge("仅最终字幕", Color.rgb(30, 64, 175), Color.rgb(219, 234, 254)));
        panel.addView(heading);
        statusText = text("正在连接本地电脑…", 17, Color.rgb(55, 65, 81), true);
        statusText.setPadding(0, dp(8), 0, dp(8));
        statusText.setOnClickListener(view -> reconnect());
        panel.addView(statusText);

        TextView legend = text(
                "来源：患者诊前填写 / 患者原话 / 医生原话 / 医生确认",
                11, Color.rgb(75, 85, 99), false
        );
        legend.setPadding(0, 0, 0, dp(8));
        panel.addView(legend);

        ScrollView scroll = new ScrollView(this);
        LinearLayout sections = new LinearLayout(this);
        sections.setOrientation(LinearLayout.VERTICAL);
        agentComplaintHistoryText = addAgentSection(sections, "主诉与相关病史");
        agentObservationText = addAgentSection(sections, "检查观察");
        agentExplanationText = addAgentSection(sections, "医生原话 / 已解释");
        agentOptionsText = addAgentSection(sections, "方案 / 备选方案");
        agentEffectRiskFeeText = addAgentSection(sections, "效果 / 风险 / 费用");
        agentQuestionsText = addAgentSection(sections, "患者问题（待回答）");
        agentEntitiesText = addAgentSection(sections, "待确认关键实体");
        scroll.addView(sections, matchWrap(0));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        renderRealtimeAgentPanel();
        return panel;
    }

    private TextView addAgentSection(LinearLayout parent, String title) {
        TextView label = text(title, 13, Color.rgb(17, 24, 39), true);
        label.setPadding(0, dp(7), 0, dp(2));
        parent.addView(label);
        TextView value = text("—", 12, Color.rgb(55, 65, 81), false);
        value.setLineSpacing(dp(2), 1f);
        value.setPadding(dp(9), dp(6), dp(9), dp(6));
        value.setBackground(roundRect(Color.rgb(248, 250, 252), 8));
        parent.addView(value, matchWrap(0));
        return value;
    }

    private void renderRealtimeAgentPanel() {
        if (agentComplaintHistoryText == null) return;
        agentComplaintHistoryText.setText(
                realtimeAgentState.render(RealtimeAgentPanelState.Section.CHIEF_COMPLAINT)
                        + "\n"
                        + realtimeAgentState.render(RealtimeAgentPanelState.Section.RELEVANT_HISTORY)
        );
        agentObservationText.setText(realtimeAgentState.render(
                RealtimeAgentPanelState.Section.EXAMINATION_OBSERVATION));
        agentExplanationText.setText(realtimeAgentState.render(
                RealtimeAgentPanelState.Section.DOCTOR_EXPLANATION));
        agentOptionsText.setText(realtimeAgentState.render(
                RealtimeAgentPanelState.Section.DISCUSSED_OPTIONS));
        agentEffectRiskFeeText.setText(realtimeAgentState.render(
                RealtimeAgentPanelState.Section.EFFECT_RISK_FEE));
        agentQuestionsText.setText(realtimeAgentState.render(
                RealtimeAgentPanelState.Section.PATIENT_QUESTIONS));
        agentEntitiesText.setText(realtimeAgentState.render(
                RealtimeAgentPanelState.Section.PENDING_ENTITIES));
    }

    private View buildControls() {
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(dp(24), dp(12), dp(24), dp(12));
        controls.setBackgroundColor(Color.WHITE);

        doctorButton = actionButton("牙医说", Color.rgb(15, 118, 110), Color.WHITE);
        patientButton = actionButton("患者说", Color.rgb(37, 99, 235), Color.WHITE);
        repeatButton = actionButton("重说", Color.rgb(229, 231, 235), Color.rgb(31, 41, 55));
        pauseButton = actionButton("暂停", Color.rgb(229, 231, 235), Color.rgb(31, 41, 55));
        endButton = actionButton("结束并生成小结", Color.rgb(254, 226, 226), Color.rgb(153, 27, 27));

        doctorButton.setOnClickListener(view -> selectSpeaker(AgentController.Speaker.DOCTOR));
        patientButton.setOnClickListener(view -> selectSpeaker(AgentController.Speaker.PATIENT));
        repeatButton.setOnClickListener(view -> runAction(() -> controller.repeatUtterance()));
        pauseButton.setOnClickListener(view -> togglePause());
        endButton.setOnClickListener(view -> endSession());

        controls.addView(doctorButton, buttonParams(1.2f, 0));
        controls.addView(patientButton, buttonParams(1.2f, dp(12)));
        controls.addView(repeatButton, buttonParams(0.8f, dp(12)));
        controls.addView(pauseButton, buttonParams(0.8f, dp(12)));
        controls.addView(endButton, buttonParams(0.8f, dp(12)));
        setControlsEnabled(false);
        return controls;
    }

    private void setupServices() {
        mic = new TinycapMicStreamer(getCacheDir(), new TinycapMicStreamer.Listener() {
            @Override public void onStarted() {
                runOnUiThread(() -> statusText.setText("正在采音，请自然讲话"));
            }

            @Override public void onPcm(byte[] pcm16kMono) {
                try {
                    if (socket != null && socket.isConnected()) socket.sendAudio(pcm16kMono);
                } catch (Exception error) {
                    onServiceError(error);
                }
            }

            @Override public void onStopped() {}

            @Override public void onError(Exception error) {
                onServiceError(new Exception("麦克风启动失败：" + ErrorText.describe(error)));
            }
        });
        socket = createSocket();
        controller = new AgentController(
                visitId,
                deviceToken,
                json -> socket.sendJson(json),
                new AgentController.MicControl() {
                    @Override public void start() { mic.start(); }
                    @Override public void stop() { mic.stop(); }
                }
        );

        previsitClient = new PrevisitClient("http://127.0.0.1:8780", deviceToken);
        PrevisitCoordinator.Poller poller = new PrevisitCoordinator.Poller() {
            private Runnable scheduled;

            @Override public void start(Runnable action) {
                stop();
                scheduled = new Runnable() {
                    @Override public void run() {
                        action.run();
                        if (scheduled != null) mainHandler.postDelayed(this, 2000);
                    }
                };
                mainHandler.post(scheduled);
            }

            @Override public void stop() {
                if (scheduled != null) mainHandler.removeCallbacks(scheduled);
                scheduled = null;
            }
        };
        previsitCoordinator = new PrevisitCoordinator(
                visitId,
                previsitClient,
                poller,
                new PrevisitCoordinator.Listener() {
                    @Override public void onState(PrevisitState state) {
                        runOnUiThread(() -> renderPrevisitState(state));
                    }

                    @Override public void onQr(byte[] png) {
                        runOnUiThread(() -> renderPrevisitQr(png));
                    }

                    @Override public void onError(int statusCode, String message) {
                        runOnUiThread(() -> renderPrevisitError(statusCode));
                    }
                }
        );

        postvisitClient = new PostvisitClient("http://127.0.0.1:8780", deviceToken);
        PostvisitCoordinator.Poller postvisitPoller = new PostvisitCoordinator.Poller() {
            private Runnable scheduled;

            @Override public void start(Runnable action) {
                stop();
                scheduled = new Runnable() {
                    @Override public void run() {
                        action.run();
                        if (scheduled != null) mainHandler.postDelayed(this, 2000);
                    }
                };
                mainHandler.post(scheduled);
            }

            @Override public void stop() {
                if (scheduled != null) mainHandler.removeCallbacks(scheduled);
                scheduled = null;
            }
        };
        postvisitCoordinator = new PostvisitCoordinator(
                visitId,
                postvisitClient,
                postvisitPoller,
                new PostvisitCoordinator.Listener() {
                    @Override public void onState(PostvisitState state) {
                        runOnUiThread(() -> renderPostvisitState(state));
                    }

                    @Override public void onQr(byte[] png) {
                        runOnUiThread(() -> renderPostvisitQr(png));
                    }

                    @Override public void onError(int statusCode, String message) {
                        runOnUiThread(() -> renderPostvisitError(statusCode));
                    }
                }
        );
    }

    private FramedSocketClient createSocket() {
        return new FramedSocketClient("127.0.0.1", 8765, new FramedSocketClient.Listener() {
            @Override public void onConnected() {
                runOnUiThread(() -> {
                    connectionText.setText("● USB 已连接");
                    connectionText.setTextColor(Color.rgb(22, 101, 52));
                    connectionText.setBackground(roundRect(Color.rgb(220, 252, 231), 18));
                    statusText.setText("正在建立工程验证会话…");
                    applySelectedLanguages();
                    runAction(() -> controller.connect());
                });
            }

            @Override public void onJson(String json) {
                try {
                    ServerEvent event = ServerEvent.parse(json);
                    runOnUiThread(() -> handleServerEvent(event));
                } catch (Exception error) {
                    onServiceError(error);
                }
            }

            @Override public void onBinary(int type, byte[] payload) {
                if (type != ProtocolCodec.TYPE_TTS_PCM) return;
                runOnUiThread(() -> playTts(payload));
            }

            @Override public void onDisconnected() {
                runOnUiThread(() -> {
                    connectionText.setText("● 已断开 · 点击重连");
                    connectionText.setTextColor(Color.rgb(153, 27, 27));
                    connectionText.setBackground(roundRect(Color.rgb(254, 226, 226), 18));
                    statusText.setText("本地服务已断开，采音已停止");
                    controller.onDisconnected();
                    sessionReady = false;
                    consultationStarted = false;
                    updateConversationControls();
                });
            }

            @Override public void onError(Exception error) {
                onServiceError(error);
            }
        });
    }

    private void connectToLocalServer() {
        statusText.setText("正在连接本地电脑…");
        connectionText.setText("● 连接中");
        socket.connect();
    }

    private void reconnect() {
        if (socket != null && socket.isConnected()) return;
        socket = createSocket();
        connectToLocalServer();
    }

    private void handleServerEvent(ServerEvent event) {
        switch (event.name) {
            case "session.ready" -> {
                runAction(controller::onSessionReady);
                sessionReady = true;
                statusText.setText(ConsultationStatus.message(
                        true,
                        latestPrevisitState != null
                                && latestPrevisitState.type != PrevisitState.Type.PENDING,
                        latestPrevisitState != null && latestPrevisitState.allowsConsultation(),
                        consultationStarted
                ));
                updateConversationControls();
            }
            case "speaker.selected" -> statusText.setText("正在准备采音…");
            case "audio.level" -> levelText.setText("输入电平 " + event.rms);
            case "speech.start" -> statusText.setText("检测到语音，正在接收…");
            case "transcript.partial" -> transcriptText.setText("正在接收语音…");
            case "utterance.end" -> {
                runAction(controller::onUtteranceEnded);
                statusText.setText("正在识别和翻译…");
            }
            case "transcript.final" -> {
                latestTranscript = event.text;
                latestFinalSpeaker = event.speaker;
                transcriptText.setText(event.text);
                speakerText.setText(("doctor".equals(event.speaker) ? "牙医" : "患者")
                        + " · " + languageLabel(event.language));
                realtimeAgentState.applyFinalUtterance(event.speaker, event.text);
                renderRealtimeAgentPanel();
            }
            case "translation.final" -> {
                latestTranslation = event.text;
                translationText.setText(event.text);
                appendHistoryIfComplete();
            }
            case "entity.detected" -> {
                latestEntities = String.join("    ", event.entityLabels);
                entitiesText.setText(latestEntities);
                if (!latestFinalSpeaker.isEmpty()) {
                    realtimeAgentState.applyEntities(latestFinalSpeaker, event.entityLabels);
                    renderRealtimeAgentPanel();
                }
            }
            case "tts.start" -> {
                ttsSampleRate = event.sampleRate;
                ttsChannels = event.channels;
                runAction(controller::onTtsStarted);
                statusText.setText("正在生成并播放译文语音…");
            }
            case "tts.end" -> {
                // Binary PCM playback completion controls mic resume.
            }
            case "utterance.cancelled" -> statusText.setText("本句已废弃，请重新说");
            case "session.paused" -> statusText.setText("已暂停，当前不采音");
            case "session.ended" -> {
                statusText.setText("本次工程验证会话已结束");
                consultationEnded = true;
                if (postvisitCoordinator != null) postvisitCoordinator.start();
                styleStageTabs();
            }
            case "error" -> onServiceError(new Exception(event.message));
            default -> {
                // Unknown informational events do not change the session state.
            }
        }
        updateButtonState();
    }

    private void playTts(byte[] pcm) {
        if (ttsSampleRate <= 0 || ttsChannels <= 0) {
            onServiceError(new Exception("缺少 TTS 音频格式"));
            return;
        }
        player.play(
                ttsSampleRate,
                ttsChannels,
                pcm,
                () -> runOnUiThread(() -> {
                    runAction(controller::onTtsPlaybackFinished);
                    statusText.setText("播报完成，继续采音");
                    updateButtonState();
                }),
                this::onServiceError
        );
    }

    private void selectSpeaker(AgentController.Speaker speaker) {
        applySelectedLanguages();
        runAction(() -> controller.selectSpeaker(speaker));
        speakerText.setText(speaker == AgentController.Speaker.DOCTOR ? "牙医正在说" : "患者正在说");
        statusText.setText("正在启动麦克风…");
        updateButtonState();
    }

    private void applySelectedLanguages() {
        LanguagePairSelection pair = LanguagePairSelection.at(
                languagePairSpinner.getSelectedItemPosition()
        );
        controller.setPatientLanguage(pair.patientLanguage);
        controller.setDoctorLanguage(pair.doctorLanguage);
    }

    private void togglePause() {
        if (controller.state() == SessionState.Value.PAUSED) {
            runAction(controller::resume);
            pauseButton.setText("暂停");
        } else {
            runAction(controller::pause);
            pauseButton.setText("继续");
        }
        updateButtonState();
    }

    private void endSession() {
        new AlertDialog.Builder(this)
                .setTitle("结束本次沟通？")
                .setMessage("结束后将停止采音，并生成医生审核用的诊后草稿。")
                .setNegativeButton("继续沟通", null)
                .setPositiveButton("确认结束", (dialog, which) -> requestEndSession())
                .show();
    }

    private void requestEndSession() {
        deviceWorkflowClient.endConsultation(deviceToken, new PrevisitClient.Callback<>() {
            @Override public void onSuccess(String value) {
                runOnUiThread(() -> completeEndSession());
            }

            @Override public void onError(int statusCode, String message) {
                runOnUiThread(() -> onServiceError(new Exception(message)));
            }
        });
    }

    private void completeEndSession() {
        runAction(controller::end);
        consultationStarted = false;
        consultationEnded = true;
        statusText.setText("本次工程验证会话已结束");
        updateConversationControls();
        if (postvisitCoordinator != null) postvisitCoordinator.start();
        showStage(VisitStagePolicy.afterConsultationEnd().stage());
    }

    private void appendHistoryIfComplete() {
        if (latestTranscript.isEmpty() || latestTranslation.isEmpty()) return;
        history.add(latestTranscript + "\n↳ " + latestTranslation);
        if (history.size() > 4) history.remove(0);
        historyText.setText(String.join("\n\n", history));
    }

    private void showPrevisitQr() {
        qrOpenedWhilePending = latestPrevisitState != null
                && latestPrevisitState.type == PrevisitState.Type.PENDING;
        previsitDialog = new Dialog(
                this,
                android.R.style.Theme_Material_Light_NoActionBar_Fullscreen
        );
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(246, 248, 252));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(28), dp(14), dp(28), dp(14));
        top.setBackgroundColor(Color.rgb(17, 24, 39));
        top.addView(text("患者诊前登记", 25, Color.WHITE, true),
                new LinearLayout.LayoutParams(0, -2, 1f));
        Button back = actionButton("返回首页", Color.rgb(229, 231, 235), Color.rgb(31, 41, 55));
        back.setTextSize(15);
        back.setOnClickListener(view -> {
            previsitCoordinator.closeQr();
            previsitDialog.dismiss();
        });
        top.addView(back, new LinearLayout.LayoutParams(dp(150), dp(54)));
        root.addView(top, new LinearLayout.LayoutParams(-1, dp(84)));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setGravity(Gravity.CENTER);
        body.setPadding(dp(40), dp(22), dp(40), dp(22));

        previsitQrImage = new ImageView(this);
        previsitQrImage.setBackgroundColor(Color.WHITE);
        previsitQrImage.setPadding(dp(12), dp(12), dp(12), dp(12));
        previsitQrImage.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        body.addView(previsitQrImage, new LinearLayout.LayoutParams(dp(430), dp(430)));

        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setPadding(dp(42), 0, 0, 0);
        copy.addView(text("请患者使用手机扫码", 30, Color.rgb(17, 24, 39), true));
        TextView language = text(
                "选择 中文 · English · ไทย\n填写症状、病史、过敏、用药和授权",
                19,
                Color.rgb(75, 85, 99),
                false
        );
        language.setPadding(0, dp(16), 0, dp(18));
        copy.addView(language);
        copy.addView(badge(visitId, Color.rgb(30, 64, 175), Color.rgb(219, 234, 254)));
        previsitQrStatus = text("● 正在加载二维码…", 20, Color.rgb(22, 101, 52), true);
        previsitQrStatus.setPadding(0, dp(24), 0, dp(18));
        copy.addView(previsitQrStatus);
        Button refresh = actionButton("刷新状态", Color.rgb(37, 99, 235), Color.WHITE);
        refresh.setTextSize(16);
        refresh.setOnClickListener(view -> previsitCoordinator.refresh());
        copy.addView(refresh, new LinearLayout.LayoutParams(dp(170), dp(58)));
        body.addView(copy, new LinearLayout.LayoutParams(dp(650), -2));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));

        previsitDialog.setContentView(root);
        previsitDialog.setOnDismissListener(dialog -> {
            qrOpenedWhilePending = false;
            previsitCoordinator.closeQr();
        });
        previsitDialog.show();
        Window window = previsitDialog.getWindow();
        if (window != null) window.setLayout(-1, -1);
        previsitCoordinator.openQr();
    }

    private void renderPrevisitQr(byte[] png) {
        if (previsitQrImage == null || previsitDialog == null || !previsitDialog.isShowing()) {
            return;
        }
        if (!hasPngSignature(png)) {
            previsitQrStatus.setText("二维码数据无效 · 请点击刷新");
            previsitQrStatus.setTextColor(Color.rgb(153, 27, 27));
            return;
        }
        Bitmap bitmap = BitmapFactory.decodeByteArray(png, 0, png.length);
        if (bitmap == null) {
            previsitQrStatus.setText("二维码加载失败 · 请点击刷新");
            previsitQrStatus.setTextColor(Color.rgb(153, 27, 27));
            return;
        }
        previsitQrImage.setImageBitmap(bitmap);
        previsitQrStatus.setText("● 等待患者提交…");
        previsitQrStatus.setTextColor(Color.rgb(22, 101, 52));
    }

    private void renderPrevisitState(PrevisitState state) {
        latestPrevisitState = state;
        renderPrevisitDetails(state);
        styleStageTabs();
        showQrButton.setText("显示全屏二维码");
        showQrButton.setOnClickListener(view -> showPrevisitQr());
        showQrButton.setEnabled(true);

        if (state.type == PrevisitState.Type.PENDING) {
            controller.setPrevisitAuthorized(false);
            consultationStarted = false;
            previsitStatusText.setText("尚未提交 · " + state.visitId);
            previsitSummaryText.setText("请患者使用手机扫码填写诊前信息");
            previsitConsentText.setText("诊前登记完成前不启动采音");
            previsitConsentText.setTextColor(Color.rgb(146, 64, 14));
            statusText.setText(ConsultationStatus.message(
                    sessionReady,
                    false,
                    false,
                    consultationStarted
            ));
            startConsultationButton.setVisibility(View.GONE);
            if (previsitQrStatus != null && previsitDialog != null && previsitDialog.isShowing()) {
                previsitQrStatus.setText("● 等待患者提交…");
            }
            updateConversationControls();
            return;
        }

        previsitStatusText.setText("✓ 诊前信息已提交 · " + state.patientDisplayName);
        previsitSummaryText.setText(previsitSummary(state));
        realtimeAgentState.seedPrevisit(state.intakeDetails);
        renderRealtimeAgentPanel();
        if (state.type == PrevisitState.Type.SUBMITTED_READY
                || state.type == PrevisitState.Type.SUBMITTED_IDENTITY_REQUIRED) {
            previsitConsentText.setText("✓ AI 辅助与采音授权已确认");
            previsitConsentText.setTextColor(Color.rgb(22, 101, 52));
            if (!consultationStarted) {
                statusText.setText(ConsultationStatus.message(
                        sessionReady,
                        true,
                        true,
                        false
                ));
            }
            startConsultationButton.setText(state.type == PrevisitState.Type.SUBMITTED_READY
                    ? "开始诊中翻译" : "核对身份并开始");
            startConsultationButton.setVisibility(consultationStarted ? View.GONE : View.VISIBLE);
        } else {
            controller.setPrevisitAuthorized(false);
            consultationStarted = false;
            previsitConsentText.setText("患者未授权 AI 辅助或采音，请使用非 Agent 服务流程");
            previsitConsentText.setTextColor(Color.rgb(153, 27, 27));
            statusText.setText("患者未授权，当前不能启动 Agent 采音");
            startConsultationButton.setVisibility(View.GONE);
        }
        updateConversationControls();
        if (previsitDialog != null && previsitDialog.isShowing()) {
            previsitQrStatus.setText("✓ 诊前信息已提交");
            if (qrOpenedWhilePending) previsitDialog.dismiss();
        }
    }

    private void renderPrevisitError(int statusCode) {
        controller.setPrevisitAuthorized(false);
        consultationStarted = false;
        startConsultationButton.setVisibility(View.GONE);
        showQrButton.setText("刷新诊前状态");
        showQrButton.setOnClickListener(view -> previsitCoordinator.start());
        if (statusCode == 404) {
            previsitStatusText.setText("未找到本次就诊");
            previsitSummaryText.setText("请先在管理员页面创建并配对就诊");
        } else {
            previsitStatusText.setText("无法读取诊前状态");
            previsitSummaryText.setText("请检查电脑服务和 8780 端口映射");
        }
        previsitConsentText.setText("当前不允许启动采音");
        previsitConsentText.setTextColor(Color.rgb(153, 27, 27));
        if (previsitQrStatus != null && previsitDialog != null && previsitDialog.isShowing()) {
            previsitQrStatus.setText("无法加载二维码 · 请检查服务后刷新");
            previsitQrStatus.setTextColor(Color.rgb(153, 27, 27));
        }
        updateConversationControls();
    }

    private void renderPostvisitState(PostvisitState state) {
        latestPostvisitState = state;
        styleStageTabs();
        postvisitQrButton.setVisibility(View.GONE);
        switch (state.type) {
            case NOT_READY -> {
                postvisitStatusText.setText(consultationEnded
                        ? "正在生成患者小结…" : "沟通尚未结束，暂无诊后小结");
                postvisitStatusText.setTextColor(Color.rgb(146, 64, 14));
                postvisitSummaryText.setText("医生完整记录请在 Web 查看。患者版内容经医生确认后才会显示。");
            }
            case PENDING_APPROVAL -> {
                postvisitStatusText.setText("患者小结待医生在 Web 确认");
                postvisitStatusText.setTextColor(Color.rgb(146, 64, 14));
                postvisitSummaryText.setText("当前草稿不向患者或翻译机展示。请医生在 Web 核对并发布。");
            }
            case PUBLISHED -> {
                postvisitStatusText.setText("✓ 医生已确认 · v" + state.summaryVersion);
                postvisitStatusText.setTextColor(Color.rgb(22, 101, 52));
                postvisitSummaryText.setText(postvisitSummary(state));
                postvisitQrButton.setVisibility(View.VISIBLE);
            }
            case REVOKED -> {
                postvisitStatusText.setText("患者访问已撤销");
                postvisitStatusText.setTextColor(Color.rgb(153, 27, 27));
                postvisitSummaryText.setText("已批准内容和患者二维码当前不可查看，请联系门诊管理员。");
            }
        }
    }

    private void renderPostvisitError(int statusCode) {
        postvisitStatusText.setText(statusCode == 404
                ? "未找到本次就诊" : "无法读取诊后状态");
        postvisitStatusText.setTextColor(Color.rgb(153, 27, 27));
        postvisitSummaryText.setText("请检查电脑服务和 8780 端口映射后刷新。");
        postvisitQrButton.setVisibility(View.GONE);
        if (postvisitQrStatus != null && postvisitDialog != null && postvisitDialog.isShowing()) {
            postvisitQrStatus.setText("无法加载患者二维码");
            postvisitQrStatus.setTextColor(Color.rgb(153, 27, 27));
        }
    }

    private void showPostvisitQr() {
        if (latestPostvisitState == null
                || latestPostvisitState.type != PostvisitState.Type.PUBLISHED) return;
        postvisitDialog = new Dialog(
                this, android.R.style.Theme_Material_Light_NoActionBar_Fullscreen);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(246, 248, 252));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(28), dp(14), dp(28), dp(14));
        top.setBackgroundColor(Color.rgb(17, 24, 39));
        top.addView(text("患者手机查看", 25, Color.WHITE, true),
                new LinearLayout.LayoutParams(0, -2, 1f));
        Button back = actionButton("返回诊后", Color.rgb(229, 231, 235), Color.rgb(31, 41, 55));
        back.setOnClickListener(view -> postvisitDialog.dismiss());
        top.addView(back, new LinearLayout.LayoutParams(dp(160), dp(54)));
        root.addView(top, new LinearLayout.LayoutParams(-1, dp(84)));
        LinearLayout body = new LinearLayout(this);
        body.setGravity(Gravity.CENTER);
        postvisitQrImage = new ImageView(this);
        postvisitQrImage.setBackgroundColor(Color.WHITE);
        postvisitQrImage.setPadding(dp(12), dp(12), dp(12), dp(12));
        postvisitQrImage.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        body.addView(postvisitQrImage, new LinearLayout.LayoutParams(dp(430), dp(430)));
        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setPadding(dp(42), 0, 0, 0);
        copy.addView(text("请患者使用手机扫码", 30, Color.rgb(17, 24, 39), true));
        copy.addView(text("查看医生已确认的最新患者版小结", 19,
                Color.rgb(75, 85, 99), false));
        postvisitQrStatus = text("● 正在加载二维码…", 20,
                Color.rgb(22, 101, 52), true);
        postvisitQrStatus.setPadding(0, dp(24), 0, dp(18));
        copy.addView(postvisitQrStatus);
        Button refresh = actionButton("刷新二维码", Color.rgb(37, 99, 235), Color.WHITE);
        refresh.setOnClickListener(view -> postvisitCoordinator.openQr());
        copy.addView(refresh, new LinearLayout.LayoutParams(dp(180), dp(58)));
        body.addView(copy, new LinearLayout.LayoutParams(dp(650), -2));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        postvisitDialog.setContentView(root);
        postvisitDialog.setOnDismissListener(dialog -> postvisitCoordinator.closeQr());
        postvisitDialog.show();
        Window window = postvisitDialog.getWindow();
        if (window != null) window.setLayout(-1, -1);
        postvisitCoordinator.openQr();
    }

    private void renderPostvisitQr(byte[] png) {
        if (postvisitQrImage == null || postvisitDialog == null || !postvisitDialog.isShowing()) return;
        if (!hasPngSignature(png)) {
            postvisitQrStatus.setText("二维码数据无效 · 请点击刷新");
            postvisitQrStatus.setTextColor(Color.rgb(153, 27, 27));
            return;
        }
        Bitmap bitmap = BitmapFactory.decodeByteArray(png, 0, png.length);
        if (bitmap == null) {
            postvisitQrStatus.setText("二维码加载失败 · 请点击刷新");
            postvisitQrStatus.setTextColor(Color.rgb(153, 27, 27));
            return;
        }
        postvisitQrImage.setImageBitmap(bitmap);
        postvisitQrStatus.setText("✓ 已加载医生批准版本");
        postvisitQrStatus.setTextColor(Color.rgb(22, 101, 52));
    }

    private static String postvisitSummary(PostvisitState state) {
        return "本次讨论：" + valueOrDash(state.summary.get("discussion")) + "\n\n"
                + "医生确认的下一步：" + valueOrDash(state.summary.get("plan")) + "\n\n"
                + "费用：" + valueOrDash(state.summary.get("fees")) + "\n\n"
                + "注意事项：" + valueOrDash(state.summary.get("instructions")) + "\n\n"
                + "需要联系门诊的情况：" + valueOrDash(state.summary.get("warningSigns")) + "\n\n"
                + "复诊：" + valueOrDash(state.summary.get("followUp")) + "\n\n"
                + "理解确认：\n" + valueOrDash(state.summary.get("teachBackQuestions"));
    }

    private void beginConsultation() {
        if (latestPrevisitState == null
                || (latestPrevisitState.type != PrevisitState.Type.SUBMITTED_READY
                && latestPrevisitState.type != PrevisitState.Type.SUBMITTED_IDENTITY_REQUIRED)) {
            renderPrevisitError(-1);
            return;
        }
        runAction(() -> {
            controller.setPrevisitAuthorized(true);
            controller.beginConsultation();
            consultationStarted = true;
        });
        startConsultationButton.setVisibility(View.GONE);
        statusText.setText(sessionReady
                ? "诊前信息已确认，请选择当前说话人"
                : "授权已确认，正在等待本地翻译服务");
        updateConversationControls();
        showStage(VisitStagePolicy.afterConsultationBegin().stage());
    }

    private void confirmIdentityAndBegin() {
        if (deviceBinding == null || latestPrevisitState == null) return;
        String message = "患者：" + deviceBinding.patientDisplayName
                + "\n牙医：" + deviceBinding.dentistName
                + "\n语言：" + deviceBinding.patientLanguage + " ↔ "
                + deviceBinding.doctorLanguage
                + "\n\n请与患者共同核对以上信息。";
        new AlertDialog.Builder(this)
                .setTitle("核对身份与语言")
                .setMessage(message)
                .setNegativeButton("返回核对", null)
                .setPositiveButton("信息正确", (dialog, which) -> {
                    statusText.setText("正在确认身份...");
                    deviceWorkflowClient.confirmIdentity(deviceToken, new PrevisitClient.Callback<>() {
                        @Override public void onSuccess(String value) {
                            deviceWorkflowClient.beginConsultation(
                                    deviceToken, new PrevisitClient.Callback<>() {
                                        @Override public void onSuccess(String ignored) {
                                            runOnUiThread(() -> {
                                                connectToLocalServer();
                                                beginConsultation();
                                            });
                                        }

                                        @Override public void onError(int code, String error) {
                                            runOnUiThread(() -> onServiceError(new Exception(error)));
                                        }
                                    });
                        }

                        @Override public void onError(int code, String error) {
                            runOnUiThread(() -> onServiceError(new Exception(error)));
                        }
                    });
                })
                .show();
    }

    private static boolean hasPngSignature(byte[] value) {
        byte[] signature = new byte[] {
                (byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a
        };
        if (value == null || value.length < signature.length) return false;
        for (int i = 0; i < signature.length; i++) {
            if (value[i] != signature[i]) return false;
        }
        return true;
    }

    private static String previsitSummary(PrevisitState state) {
        return "目标：" + valueOrDash(state.summary.get("goal"))
                + "    症状：" + valueOrDash(state.summary.get("concerns")) + "\n"
                + "过敏：" + valueOrDash(state.summary.get("allergies"))
                + "    用药：" + valueOrDash(state.summary.get("medications"))
                + "    麻醉：" + valueOrDash(state.summary.get("anesthesiaIssues"))
                + "    出血：" + valueOrDash(state.summary.get("bleedingRisk"));
    }

    private static String valueOrDash(String value) {
        return value == null || value.trim().isEmpty() ? "—" : value.trim();
    }

    private void onServiceError(Exception error) {
        Log.e(LOG_TAG, "engineering validation error", error);
        String message = ErrorText.describe(error);
        runOnUiThread(() -> {
            statusText.setText("错误：" + message);
            connectionText.setText("● 需要检查");
            connectionText.setTextColor(Color.rgb(153, 27, 27));
            connectionText.setBackground(roundRect(Color.rgb(254, 226, 226), 18));
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        });
    }

    private void runAction(Runnable action) {
        try {
            action.run();
        } catch (Exception error) {
            onServiceError(error);
        }
    }

    private void updateButtonState() {
        if (!sessionReady || !consultationStarted) {
            setControlsEnabled(false);
            return;
        }
        SessionState.Value state = controller.state();
        boolean canSelect = state == SessionState.Value.READY || state == SessionState.Value.LISTENING;
        doctorButton.setEnabled(canSelect);
        patientButton.setEnabled(canSelect);
        repeatButton.setEnabled(state == SessionState.Value.LISTENING);
        pauseButton.setEnabled(state != SessionState.Value.ENDED && state != SessionState.Value.ERROR);
        endButton.setEnabled(state != SessionState.Value.ENDED);
        boolean doctorActive = controller.selectedSpeaker() == AgentController.Speaker.DOCTOR
                && state == SessionState.Value.LISTENING;
        boolean patientActive = controller.selectedSpeaker() == AgentController.Speaker.PATIENT
                && state == SessionState.Value.LISTENING;
        doctorButton.setText(doctorActive ? "● 牙医说" : "牙医说");
        patientButton.setText(patientActive ? "● 患者说" : "患者说");
    }

    private void updateConversationControls() {
        if (sessionReady && consultationStarted) updateButtonState();
        else setControlsEnabled(false);
    }

    private void setControlsEnabled(boolean enabled) {
        doctorButton.setEnabled(enabled);
        patientButton.setEnabled(enabled);
        repeatButton.setEnabled(false);
        pauseButton.setEnabled(enabled);
        endButton.setEnabled(enabled);
    }

    private View step(String number, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(9), 0, dp(9));
        TextView index = badge(number, Color.WHITE, Color.rgb(37, 99, 235));
        index.setGravity(Gravity.CENTER);
        row.addView(index, new LinearLayout.LayoutParams(dp(34), dp(34)));
        TextView label = text(value, 16, Color.rgb(55, 65, 81), false);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
        label.setPadding(dp(12), 0, 0, 0);
        return row;
    }

    private LinearLayout card() {
        LinearLayout panel = new LinearLayout(this);
        panel.setBackground(roundRect(Color.WHITE, 18));
        panel.setElevation(dp(2));
        return panel;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private TextView badge(String value, int foreground, int background) {
        TextView view = text(value, 14, foreground, true);
        view.setPadding(dp(13), dp(7), dp(13), dp(7));
        view.setBackground(roundRect(background, 18));
        return view;
    }

    private Button actionButton(String label, int background, int foreground) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(18);
        button.setTextColor(foreground);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setBackground(roundRect(background, 14));
        button.setAllCaps(false);
        return button;
    }

    private GradientDrawable roundRect(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private LinearLayout.LayoutParams buttonParams(float weight, int marginStart) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(72), weight);
        params.setMarginStart(marginStart);
        return params;
    }

    private LinearLayout.LayoutParams matchWrap(int height) {
        return new LinearLayout.LayoutParams(-1, height == 0 ? -2 : dp(height));
    }

    private LinearLayout.LayoutParams wrapWrap(int marginStart, int marginEnd) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMarginStart(marginStart);
        params.setMarginEnd(marginEnd);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String languageLabel(String code) {
        return switch (code) {
            case "zh" -> "中文";
            case "en" -> "English";
            case "th" -> "ไทย";
            default -> code;
        };
    }

    private static final class SpaceView extends FrameLayout {
        SpaceView(Activity context) {
            super(context);
        }
    }
}

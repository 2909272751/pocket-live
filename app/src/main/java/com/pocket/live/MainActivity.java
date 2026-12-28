package com.pocket.live;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Rational;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;

/**
 * 掌上直播 PocketLive v2.4 —— 极简但完整的手机 IPTV 直播 App。
 *
 * 设计语言对齐「聚合音乐」：墨黑底 + 琥珀暖光环境背景、液态玻璃面板、弹簧按压缩放、
 * 入场淡入上移、发丝线分隔。功能：全屏/手势/EPG 节目单/画质三档/多订阅/隐藏与置顶/
 * 最近播放/搜索历史/画中画/遥控器按键/错误分级/日志导出/检查更新。
 */
public class MainActivity extends Activity implements Player.Listener {
    static final String APP_VERSION = "2.4.1";
    private static final String RELEASE_API = "https://gitee.com/api/v5/repos/liuhaobin8/pocket-live/releases/latest";
    private static final String RELEASE_PAGE = "https://gitee.com/liuhaobin8/pocket-live/releases/latest";
    private static final String RELEASE_API_GH = "https://api.github.com/repos/2909272751/pocket-live/releases/latest";
    private static final String RELEASE_PAGE_GH = "https://github.com/2909272751/pocket-live/releases/latest";

    private static final long CACHE_TTL = 10 * 60 * 1000L;
    private static final String ALL_GROUP = "全部";
    private static final String FAV_GROUP = "收藏";
    private static final String RECENT_GROUP = "最近";
    private static final String ALL_KEY = "__all__";
    private static final String FAV_KEY = "__fav__";
    private static final String RECENT_KEY = "__recent__";

    private static final int ERR_NET = 1, ERR_SRC = 2, ERR_DEC = 3, ERR_OTHER = 4;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService epgIo = Executors.newSingleThreadExecutor();

    private SharedPreferences prefs;
    private ExoPlayer player;
    private AudioManager audioManager;
    private int maxVolume;
    private android.media.AudioFocusRequest audioFocusRequest;
    private boolean hasAudioFocus;

    // 数据
    private final List<Channel> allChannels = new ArrayList<>();
    private final List<Channel> shownChannels = new ArrayList<>();
    private final Set<String> favs = new LinkedHashSet<>();
    private final Set<String> hidden = new LinkedHashSet<>();
    private final Set<String> pinned = new LinkedHashSet<>();
    private final List<String> history = new ArrayList<>();
    private final List<String> searchHistory = new ArrayList<>();
    private final List<String> groups = new ArrayList<>();     // 显示名
    private final Map<String, String> groupKeys = new LinkedHashMap<>(); // 显示名 -> 分组 key
    private String curGroupKey = ALL_KEY;
    private String query = "";
    private Epg epg;
    private String qualityTier = "auto";   // auto / hd / shd / fhd
    private boolean useDeviceBk = false;
    private boolean pipEnabled = true;
    private List<String> subUrls = new ArrayList<>();
    private String subscribeUrl;
    private volatile BkSession bkSession;
    private volatile boolean bkFallbackToGateway;
    private boolean forceGatewayOnce;
    private boolean publicFallbackOnce;
    private int currentIndex = -1;
    private boolean retryScheduled;
    private int retryCount;
    private boolean loaded;
    private PlaybackException lastError;
    private long playStartAt;

    // 视图
    private FrameLayout rootFrame;
    private LinearLayout contentRoot;
    private LinearLayout channelPanel;
    private FrameLayout videoBox;
    private SurfaceView surfaceView;
    private LinearLayout topBar;
    private LinearLayout bottomBar;
    private LinearLayout centerHint;
    private ProgressBar loadingSpinner;
    private ImageView playPauseIcon;
    private ImageView favIcon;
    private TextView titleView;
    private TextView epgNowView;
    private TextView epgNextView;
    private TextView loadingView;
    private TextView errorView;
    private TextView gestureHint;
    private ImageView bigPlayView;
    private TextView retryBtnView;
    private TextView nextBtnView;
    private ImageView fsIcon;
    private ImageView pipIcon;
    private SeekBar volumeBar;
    private LinearLayout volPanel;
    private TextView qualityBtn;
    private ImageView fsIconBottom;
    private ImageView pipIconBottom;
    private TextView countView;
    private LinearLayout groupBar;
    private LinearLayout searchHistoryRow;
    private EditText searchBox;
    private ImageView searchClear;
    private ChannelAdapter adapter;
    private final Handler uiTick = new Handler(Looper.getMainLooper());
    private final Runnable epgTick = new Runnable() {
        @Override public void run() {
            refreshEpgNow();
            uiTick.postDelayed(this, 30000);
        }
    };

    // =====================================================================
    // 生命周期
    // =====================================================================
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = Prefs.get(this);
        subUrls = Prefs.urls(prefs);
        subscribeUrl = subUrls.isEmpty() ? "" : subUrls.get(0);
        qualityTier = prefs.getString(Prefs.KEY_QUALITY, "auto");
        if (!"auto".equals(qualityTier) && !"hd".equals(qualityTier) && !"shd".equals(qualityTier) && !"fhd".equals(qualityTier)) {
            qualityTier = "auto";
        }
        // v2.3.1：设备直连 BK 默认关闭（服务器网关更快更稳）；旧版用户一次性迁移为关闭
        if (!prefs.getBoolean(Prefs.KEY_DEVICE_BK_MIGRATED, false)) {
            prefs.edit().putBoolean(Prefs.KEY_DEVICE_BK, false).putBoolean(Prefs.KEY_DEVICE_BK_MIGRATED, true).apply();
        }
        useDeviceBk = prefs.getBoolean(Prefs.KEY_DEVICE_BK, false);
        pipEnabled = prefs.getBoolean(Prefs.KEY_PIP, true);
        favs.addAll(Prefs.set(prefs, Prefs.KEY_FAV));
        if (favs.isEmpty()) {
            // 旧版收藏是换行分隔的字符串（key=favs），迁移到新的 favs_v2 集合
            String legacy = prefs.getString(Prefs.KEY_FAV_LEGACY, "");
            if (legacy != null) {
                for (String l : legacy.split("\n")) if (!l.trim().isEmpty()) favs.add(l.trim());
                if (!favs.isEmpty()) Prefs.saveSet(prefs, Prefs.KEY_FAV, favs);
            }
        }
        hidden.addAll(Prefs.set(prefs, Prefs.KEY_HIDDEN));
        pinned.addAll(Prefs.set(prefs, Prefs.KEY_PINNED));
        history.addAll(Prefs.list(prefs, Prefs.KEY_HISTORY));
        searchHistory.addAll(Prefs.list(prefs, Prefs.KEY_SEARCH_HISTORY));
        Logs.add("app", "start v" + APP_VERSION + " sub=" + subscribeUrl);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        audioFocusRequest = new android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build())
                .setOnAudioFocusChangeListener(focusChange -> main.post(() -> {
                    if (focusChange == AudioManager.AUDIOFOCUS_LOSS || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        if (player != null && player.isPlaying()) {
                            player.pause();
                            playPauseIcon.setImageResource(R.drawable.ic_play);
                        }
                    }
                }))
                .build();
        setContentView(buildUi());
        setupPlayer();
        if (subscribeUrl.isEmpty()) {
            showLoading("还没有订阅地址，点「订阅」填写");
            main.postDelayed(this::showSettingsSheet, 350);
        } else {
            loadPlaylist(subscribeUrl, true);
        }
        maybeCheckUpdate(false);
    }

    private int dp(float v) { return Ui.dp(this, v); }

    /** 底栏图标按钮：固定 44dp 高触控区，图标居中 */
    private ImageView bottomIcon(int res, int sizeDp, String desc, View.OnClickListener click) {
        ImageView iv = icon(res, sizeDp, Ui.TEXT);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setContentDescription(desc);
        iv.setOnClickListener(click);
        Ui.press(iv, 0.86f, false);
        return iv;
    }

    /** 顶栏图标按钮：40dp 触控区 + 24dp 图标，右侧 2dp 间距 */
    private ImageView topIcon(int res, String desc, View.OnClickListener click) {
        ImageView iv = icon(res, 24, Ui.TEXT);
        iv.setPadding(dp(8), dp(8), dp(8), dp(8));
        iv.setContentDescription(desc);
        iv.setOnClickListener(click);
        Ui.press(iv, 0.88f, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40));
        iv.setLayoutParams(lp);
        return iv;
    }

    private ImageView icon(int res, int sizeDp, int color) {
        return Ui.icon(this, res, sizeDp, color);
    }

    // =====================================================================
    // UI 构建（玻璃质感 + 聚合音乐设计语言）
    // =====================================================================
    private View buildUi() {
        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(Ui.BG);

        // 环境背景：墨黑底 + 琥珀暖光 + 胶片颗粒
        AmbientBgView bg = new AmbientBgView(this);
        rootFrame.addView(bg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        contentRoot = new LinearLayout(this);
        contentRoot.setOrientation(LinearLayout.VERTICAL);
        rootFrame.addView(contentRoot, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---------- 视频区 ----------
        videoBox = new FrameLayout(this);
        videoBox.setBackgroundColor(Color.BLACK);
        surfaceView = new SurfaceView(this);
        videoBox.addView(surfaceView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 顶部控制条：标题 + 画质 + 节目单 + 画中画 + 全屏
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(8), dp(6), dp(6), dp(6));
        Ui.glassDark(topBar, 18);

        titleView = Ui.text(this, "掌上直播", 15, Ui.TEXT, true);
        titleView.setShadowLayer(4, 0, 1, 0xCC000000);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(8);
        topBar.addView(titleView, tlp);

        qualityBtn = Ui.chipSmall(this, "自动", false);
        qualityBtn.setOnClickListener(v -> showQualitySheet());
        qualityBtn.setContentDescription("画质切换");
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.rightMargin = dp(2);
        topBar.addView(qualityBtn, qlp);

        ImageView epgIcon = topIcon(R.drawable.ic_list, "全部节目单", v -> showAllEpgSheet());
        topBar.addView(epgIcon);

        pipIcon = topIcon(R.drawable.ic_pip, "画中画", v -> enterPip());
        topBar.addView(pipIcon);

        ImageView moreIcon = topIcon(R.drawable.ic_more, "更多操作", v -> showMoreSheet());
        topBar.addView(moreIcon);

        fsIcon = topIcon(R.drawable.ic_fullscreen, "全屏", v -> toggleFullscreen());
        topBar.addView(fsIcon);
        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        topLp.setMargins(dp(8), dp(8), dp(8), 0);
        videoBox.addView(topBar, topLp);

        // 中央提示（加载/错误/暂停）
        centerHint = new LinearLayout(this);
        centerHint.setOrientation(LinearLayout.VERTICAL);
        centerHint.setGravity(Gravity.CENTER);
        centerHint.setPadding(dp(18), dp(14), dp(18), dp(14));
        loadingSpinner = new ProgressBar(this);
        loadingSpinner.setIndeterminate(true);
        loadingSpinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        centerHint.addView(loadingSpinner, new LinearLayout.LayoutParams(dp(34), dp(34)));
        loadingView = Ui.text(this, "", 13.5f, Ui.TEXT, false);
        loadingView.setGravity(Gravity.CENTER);
        loadingView.setShadowLayer(4, 0, 1, 0xCC000000);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(8);
        centerHint.addView(loadingView, llp);
        bigPlayView = icon(R.drawable.ic_play, 56, 0xCCFFFFFF);
        bigPlayView.setContentDescription("播放");
        bigPlayView.setOnClickListener(v -> {
            if (player != null && !player.isPlaying()) {
                if (lastError != null && currentIndex >= 0) { playIndex(currentIndex); }
                else { player.play(); }
                hideCenter();
            }
        });
        Ui.press(bigPlayView, 0.9f, false);
        centerHint.addView(bigPlayView, new LinearLayout.LayoutParams(dp(64), dp(64)));
        errorView = Ui.text(this, "", 13, Ui.BAD, false);
        errorView.setGravity(Gravity.CENTER);
        errorView.setVisibility(View.GONE);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = dp(4);
        centerHint.addView(errorView, elp);

        LinearLayout errBtns = new LinearLayout(this);
        errBtns.setOrientation(LinearLayout.HORIZONTAL);
        errBtns.setGravity(Gravity.CENTER);
        retryBtnView = Ui.gradientButton(this, "重试", false);
        retryBtnView.setOnClickListener(v -> { if (currentIndex >= 0) playIndex(currentIndex); });
        errBtns.addView(retryBtnView);
        nextBtnView = Ui.ghostButton(this, "下一台");
        nextBtnView.setOnClickListener(v -> stepChannel(1));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.leftMargin = dp(10);
        errBtns.addView(nextBtnView, nlp);
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp2.topMargin = dp(8);
        centerHint.addView(errBtns, blp2);
        videoBox.addView(centerHint, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // 手势提示浮层
        gestureHint = Ui.text(this, "", 14, Ui.TEXT, true);
        gestureHint.setPadding(dp(14), dp(7), dp(14), dp(7));
        Ui.glassDark(gestureHint, 18);
        gestureHint.setVisibility(View.GONE);
        videoBox.addView(gestureHint, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // 底部控制条：EPG 两行（点击开节目单）+ 控制行
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setPadding(dp(12), dp(8), dp(12), dp(8));
        Ui.glassDark(bottomBar, 18);
        bottomBar.setOnClickListener(v -> showAllEpgSheet());
        bottomBar.setOnLongClickListener(v -> { showEpgSheet(); return true; });

        epgNowView = Ui.text(this, " ", 13, Ui.TEXT, true);
        epgNowView.setSingleLine(true);
        epgNowView.setEllipsize(TextUtils.TruncateAt.END);
        epgNowView.setShadowLayer(4, 0, 1, 0xCC000000);
        bottomBar.addView(epgNowView);
        epgNextView = Ui.text(this, " ", 12, Ui.TEXT2, false);
        epgNextView.setSingleLine(true);
        epgNextView.setEllipsize(TextUtils.TruncateAt.END);
        bottomBar.addView(epgNextView);

        LinearLayout ctrl = new LinearLayout(this);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER_VERTICAL);
        ctrl.setPadding(0, dp(6), 0, 0);

        ImageView prev = bottomIcon(R.drawable.ic_skip_prev, 26, "上一台", v -> stepChannel(-1));
        ctrl.addView(prev, new LinearLayout.LayoutParams(0, dp(44), 1f));
        playPauseIcon = bottomIcon(R.drawable.ic_pause, 30, "播放暂停", v -> togglePlayPause());
        ctrl.addView(playPauseIcon, new LinearLayout.LayoutParams(0, dp(44), 1f));
        ImageView next = bottomIcon(R.drawable.ic_skip_next, 26, "下一台", v -> stepChannel(1));
        ctrl.addView(next, new LinearLayout.LayoutParams(0, dp(44), 1f));
        favIcon = bottomIcon(R.drawable.ic_star_outline, 26, "收藏", v -> toggleFav());
        ctrl.addView(favIcon, new LinearLayout.LayoutParams(0, dp(44), 1f));
        ImageView volIcon = bottomIcon(R.drawable.ic_volume_on, 26, "音量", v -> showVolumePanel());
        ctrl.addView(volIcon, new LinearLayout.LayoutParams(0, dp(44), 1f));
        pipIconBottom = bottomIcon(R.drawable.ic_pip, 25, "画中画", v -> enterPip());
        ctrl.addView(pipIconBottom, new LinearLayout.LayoutParams(0, dp(44), 1f));
        ImageView epgBottom = bottomIcon(R.drawable.ic_list, 25, "全部节目单", v -> showAllEpgSheet());
        ctrl.addView(epgBottom, new LinearLayout.LayoutParams(0, dp(44), 1f));
        fsIconBottom = bottomIcon(R.drawable.ic_fullscreen, 26, "全屏", v -> toggleFullscreen());
        ctrl.addView(fsIconBottom, new LinearLayout.LayoutParams(0, dp(44), 1f));
        bottomBar.addView(ctrl);

        // 音量面板
        volPanel = new LinearLayout(this);
        volPanel.setOrientation(LinearLayout.HORIZONTAL);
        volPanel.setGravity(Gravity.CENTER_VERTICAL);
        volPanel.setVisibility(View.GONE);
        volPanel.setPadding(dp(4), dp(2), dp(4), 0);
        volPanel.addView(icon(R.drawable.ic_volume_off, 18, Ui.TEXT2));
        volumeBar = new SeekBar(this);
        volumeBar.setMax(maxVolume);
        volumeBar.setProgress(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC));
        volumeBar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        volumeBar.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT2));
        volumeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        volPanel.addView(volumeBar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        volPanel.addView(icon(R.drawable.ic_volume_on, 18, Ui.TEXT2));
        bottomBar.addView(volPanel);

        FrameLayout.LayoutParams botLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        botLp.setMargins(dp(8), 0, dp(8), dp(8));
        videoBox.addView(bottomBar, botLp);
        setupVideoGestures();

        videoBox.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(210)));
        contentRoot.addView(videoBox);
        contentRoot.addView(Ui.spacer(this, 2));

        // ---------- 频道区 ----------
        channelPanel = new LinearLayout(this);
        channelPanel.setOrientation(LinearLayout.VERTICAL);

        // 标题行：App 名 + 订阅 + 设置
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(8), dp(12), dp(2));
        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView appTitle = Ui.text(this, "掌上直播", 18, Ui.TEXT, true);
        titleCol.addView(appTitle);
        TextView appSub = Ui.text(this, "PocketLive · v" + APP_VERSION, 10.5f, Ui.TEXT3, false);
        titleCol.addView(appSub);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView subBtn = Ui.chip(this, "订阅", false);
        subBtn.setPadding(dp(14), dp(6), dp(14), dp(6));
        subBtn.setOnClickListener(v -> showSettingsSheet());
        subBtn.setContentDescription("订阅设置");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.rightMargin = dp(6);
        header.addView(subBtn, slp);
        ImageView setIcon = Ui.roundIcon(this, R.drawable.ic_settings, 34, Ui.TEXT);
        setIcon.setContentDescription("设置");
        setIcon.setOnClickListener(v -> showSettingsSheet());
        header.addView(setIcon);
        channelPanel.addView(header);

        // 搜索行：玻璃搜索框 + 计数
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(dp(12), dp(8), dp(12), dp(4));
        LinearLayout searchWrap = new LinearLayout(this);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setPadding(dp(12), dp(2), dp(6), dp(2));
        Ui.glassPanel(searchWrap, 20);
        ImageView sIcon = icon(R.drawable.ic_search, 18, Ui.TEXT2);
        searchWrap.addView(sIcon);
        searchBox = new EditText(this);
        searchBox.setHint("搜索频道…");
        searchBox.setHintTextColor(Ui.TEXT3);
        searchBox.setTextColor(Ui.TEXT);
        searchBox.setTextSize(14);
        searchBox.setSingleLine(true);
        searchBox.setBackground(null);
        searchBox.setPadding(dp(8), dp(8), dp(4), dp(8));
        searchBox.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchBox.setInputType(InputType.TYPE_CLASS_TEXT);
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                query = s.toString().trim();
                searchClear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                updateSearchHistoryRow();
                applyFilter();
            }
        });
        searchBox.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                saveSearchHistory(query);
                hideKeyboard();
                searchBox.clearFocus();
                return true;
            }
            return false;
        });
        searchBox.setOnFocusChangeListener((v, hasFocus) -> updateSearchHistoryRow());
        searchWrap.addView(searchBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        searchClear = icon(R.drawable.ic_close, 16, Ui.TEXT2);
        searchClear.setPadding(dp(6), dp(6), dp(6), dp(6));
        searchClear.setVisibility(View.GONE);
        searchClear.setContentDescription("清空搜索");
        searchClear.setOnClickListener(v -> searchBox.setText(""));
        searchWrap.addView(searchClear);
        searchRow.addView(searchWrap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        countView = Ui.text(this, "", 11.5f, Ui.TEXT3, false);
        countView.setPadding(dp(10), 0, dp(2), 0);
        searchRow.addView(countView);
        channelPanel.addView(searchRow);

        // 搜索历史行（聚焦且为空时显示）
        HorizontalScrollView shScroll = new HorizontalScrollView(this);
        shScroll.setHorizontalScrollBarEnabled(false);
        searchHistoryRow = new LinearLayout(this);
        searchHistoryRow.setOrientation(LinearLayout.HORIZONTAL);
        searchHistoryRow.setPadding(dp(12), dp(2), dp(12), dp(4));
        searchHistoryRow.setVisibility(View.GONE);
        shScroll.addView(searchHistoryRow);
        channelPanel.addView(shScroll);

        // 分组条
        HorizontalScrollView gsv = new HorizontalScrollView(this);
        gsv.setHorizontalScrollBarEnabled(false);
        groupBar = new LinearLayout(this);
        groupBar.setOrientation(LinearLayout.HORIZONTAL);
        groupBar.setPadding(dp(12), dp(4), dp(12), dp(6));
        gsv.addView(groupBar);
        channelPanel.addView(gsv);

        // 频道网格
        GridView grid = new GridView(this);
        grid.setNumColumns(2);
        grid.setHorizontalSpacing(dp(10));
        grid.setVerticalSpacing(dp(10));
        grid.setPadding(dp(12), dp(4), dp(12), dp(12));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalScrollBarEnabled(false);
        grid.setClipToPadding(false);
        adapter = new ChannelAdapter(this::onChannelTapped, getResources().getDisplayMetrics().densityDpi / 160);
        adapter.setFavs(favs);
        adapter.setOnLongPress(this::onChannelLongPress);
        grid.setAdapter(adapter);
        channelPanel.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        contentRoot.addView(channelPanel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        updateQualityChip();
        return rootFrame;
    }

    // =====================================================================
    // 视频区手势：单击显隐控制层 / 双击播放暂停 / 左右滑切台 / 上下滑音量亮度
    // =====================================================================
    @SuppressLint("ClickableViewAccessibility")
    private void setupVideoGestures() {
        final int slop = dp(8);
        videoBox.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            long downTime;
            int mode = 0; // 0 未定 1 横滑 2 竖左(亮度) 3 竖右(音量)
            float startBrightness;
            int startVol;
            boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getX(); downY = e.getY(); downTime = System.currentTimeMillis();
                        mode = 0; moved = false;
                        startBrightness = getWindow().getAttributes().screenBrightness;
                        if (startBrightness < 0) {
                            startBrightness = android.provider.Settings.System.getInt(getContentResolver(),
                                    android.provider.Settings.System.SCREEN_BRIGHTNESS, 128) / 255f;
                        }
                        startVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getX() - downX, dy = e.getY() - downY;
                        if (!moved && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                            moved = true;
                            if (Math.abs(dx) > Math.abs(dy)) mode = 1;
                            else mode = (downX < videoBox.getWidth() / 2f) ? 2 : 3;
                        }
                        if (mode == 1) {
                            gestureHint.setVisibility(View.VISIBLE);
                            gestureHint.setText(dx > 0 ? "向右滑 → 上一个频道" : "向左滑 → 下一个频道");
                        } else if (mode == 2) {
                            float delta = -dy / Math.max(1, videoBox.getHeight() * 0.6f);
                            float b = Math.max(0.02f, Math.min(1f, startBrightness + delta));
                            WindowManager.LayoutParams lp = getWindow().getAttributes();
                            lp.screenBrightness = b;
                            getWindow().setAttributes(lp);
                            gestureHint.setVisibility(View.VISIBLE);
                            gestureHint.setText("亮度 " + Math.round(b * 100) + "%");
                        } else if (mode == 3) {
                            float delta = -dy / Math.max(1, videoBox.getHeight() * 0.6f);
                            int vol = Math.max(0, Math.min(maxVolume, startVol + Math.round(delta * maxVolume)));
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0);
                            volumeBar.setProgress(vol);
                            gestureHint.setVisibility(View.VISIBLE);
                            gestureHint.setText("音量 " + vol + "/" + maxVolume);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        gestureHint.setVisibility(View.GONE);
                        if (mode == 1 && Math.abs(e.getX() - downX) > dp(48)) {
                            stepChannel(e.getX() - downX > 0 ? -1 : 1);
                        } else if (!moved && System.currentTimeMillis() - downTime < 300) {
                            long now = System.currentTimeMillis();
                            if (now - lastTapTime < 280) {
                                lastTapTime = 0;
                                togglePlayPause();
                            } else {
                                lastTapTime = now;
                                main.postDelayed(() -> {
                                    if (lastTapTime != 0) {
                                        lastTapTime = 0;
                                        toggleControls();
                                    }
                                }, 280);
                            }
                        }
                        return true;
                }
                return false;
            }
        });
    }
    private long lastTapTime = 0;
    private long lastBackTime = 0;

    // =====================================================================
    // 控制层显隐 / 全屏 / 画中画
    // =====================================================================
    private boolean controlsVisible = true;
    private boolean fullscreen = false;
    private boolean tvMode = false;
    private boolean inPip = false;

    private void toggleControls() {
        controlsVisible = !controlsVisible;
        animateBar(topBar, controlsVisible);
        animateBar(bottomBar, controlsVisible);
        if (!controlsVisible) {
            centerHint.setVisibility(View.GONE);
            volPanel.setVisibility(View.GONE);
        } else {
            updateCenter();
        }
    }

    private void animateBar(View bar, boolean show) {
        if (show) {
            if (bar.getVisibility() != View.VISIBLE) {
                bar.setVisibility(View.VISIBLE);
                bar.setAlpha(0f);
                bar.setTranslationY(show && bar == topBar ? -dp(8) : dp(8));
            }
            bar.animate().alpha(1f).translationY(0f).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();
        } else {
            if (bar.getVisibility() != View.VISIBLE) return;
            bar.animate().alpha(0f).translationY(bar == topBar ? -dp(8) : dp(8))
                    .setDuration(150).setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> { if (bar.getAlpha() < 0.05f) bar.setVisibility(View.GONE); }).start();
        }
    }

    private void updateLayoutMode() {
        if (inPip) return;
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        boolean immersive = fullscreen || landscape || tvMode;
        ViewGroup.LayoutParams lp = videoBox.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams vlp = (LinearLayout.LayoutParams) lp;
            if (immersive) {
                vlp.height = 0;
                vlp.weight = 1f;
                vlp.setMargins(0, 0, 0, 0);
                channelPanel.setVisibility(View.GONE);
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                setSystemBars(true);
                fsIcon.setImageResource(R.drawable.ic_fullscreen_exit);
                fsIconBottom.setImageResource(R.drawable.ic_fullscreen_exit);
                fsIcon.setContentDescription("退出全屏");
                fsIconBottom.setContentDescription("退出全屏");
            } else {
                vlp.height = dp(210);
                vlp.weight = 0f;
                vlp.setMargins(dp(10), dp(8), dp(10), 0);
                channelPanel.setVisibility(View.VISIBLE);
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                setSystemBars(false);
                fsIcon.setImageResource(R.drawable.ic_fullscreen);
                fsIconBottom.setImageResource(R.drawable.ic_fullscreen);
                fsIcon.setContentDescription("全屏");
                fsIconBottom.setContentDescription("全屏");
            }
            videoBox.setLayoutParams(vlp);
        }
    }

    @SuppressWarnings("deprecation")
    private void setSystemBars(boolean hide) {
        View decor = getWindow().getDecorView();
        if (hide) {
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        } else {
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
    }

    private void toggleFullscreen() {
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            fullscreen = false;
            tvMode = false;
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        } else if (!fullscreen && !tvMode) {
            fullscreen = true;
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        } else {
            fullscreen = false;
            tvMode = false;
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
    }

    private void enterPip() {
        if (Build.VERSION.SDK_INT < 26) {
            toast("Android 8.0 以上支持画中画");
            return;
        }
        if (!pipEnabled) {
            toast("画中画已在设置中关闭");
            return;
        }
        try {
            PictureInPictureParams.Builder b = new PictureInPictureParams.Builder();
            b.setAspectRatio(new Rational(16, 9));
            enterPictureInPictureMode(b.build());
        } catch (Exception e) {
            toast("此设备不支持画中画");
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        inPip = isInPictureInPictureMode;
        if (inPip) {
            topBar.setVisibility(View.GONE);
            bottomBar.setVisibility(View.GONE);
            centerHint.setVisibility(View.GONE);
            gestureHint.setVisibility(View.GONE);
            channelPanel.setVisibility(View.GONE);
            ViewGroup.LayoutParams lp = videoBox.getLayoutParams();
            if (lp instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams vlp = (LinearLayout.LayoutParams) lp;
                vlp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                vlp.weight = 1f;
                vlp.setMargins(0, 0, 0, 0);
                videoBox.setLayoutParams(vlp);
            }
            Logs.add("pip", "enter");
        } else {
            controlsVisible = true;
            topBar.setVisibility(View.VISIBLE);
            bottomBar.setVisibility(View.VISIBLE);
            topBar.setAlpha(1f);
            bottomBar.setAlpha(1f);
            channelPanel.setVisibility(View.VISIBLE);
            updateLayoutMode();
            Logs.add("pip", "exit");
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT >= 26 && pipEnabled && !inPip && player != null && player.isPlaying()) {
            enterPip();
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateLayoutMode();
        videoBox.post(this::updateLayoutMode);
    }

    @Override
    public void onBackPressed() {
        if (searchBox != null && searchBox.hasFocus()) {
            searchBox.clearFocus();
            hideKeyboard();
            return;
        }
        if (fullscreen || tvMode || getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            fullscreen = false;
            tvMode = false;
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            return;
        }
        if (!controlsVisible) {
            toggleControls();
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastBackTime < 2000) {
            super.onBackPressed();
        } else {
            lastBackTime = now;
            toast("再按一次退出");
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && searchBox != null) imm.hideSoftInputFromWindow(searchBox.getWindowToken(), 0);
    }

    // =====================================================================
    // 播放器
    // =====================================================================
    private void setupPlayer() {
        AppDataSourceFactory dsFactory = new AppDataSourceFactory(this, () -> bkSession);
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(dsFactory))
                .setLoadControl(new androidx.media3.exoplayer.DefaultLoadControl.Builder()
                        .setBufferDurationsMs(15000, 45000, 800, 1600)
                        .build())
                .build();
        player.addListener(this);
        player.setVideoSurfaceView(surfaceView);
        player.setHandleAudioBecomingNoisy(true);
    }

    private void togglePlayPause() {
        if (player == null) return;
        if (lastError != null) {
            if (currentIndex >= 0) playIndex(currentIndex);
            return;
        }
        if (player.isPlaying()) {
            player.pause();
            playPauseIcon.setImageResource(R.drawable.ic_play);
            loadingSpinner.setVisibility(View.GONE);
            loadingView.setText("已暂停");
            errorView.setVisibility(View.GONE);
            retryBtnView.setVisibility(View.GONE);
            nextBtnView.setVisibility(View.GONE);
            bigPlayView.setVisibility(View.VISIBLE);
            centerHint.setVisibility(View.VISIBLE);
        } else {
            requestAudioFocus();
            player.play();
            playPauseIcon.setImageResource(R.drawable.ic_pause);
            hideCenter();
        }
    }

    private void requestAudioFocus() {
        if (hasAudioFocus || audioFocusRequest == null) return;
        int r = audioManager.requestAudioFocus(audioFocusRequest);
        hasAudioFocus = (r == AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
    }

    private void abandonAudioFocus() {
        if (!hasAudioFocus || audioFocusRequest == null) return;
        audioManager.abandonAudioFocusRequest(audioFocusRequest);
        hasAudioFocus = false;
    }

    private void hideCenter() {
        loadingSpinner.setVisibility(View.GONE);
        loadingView.setText("");
        errorView.setVisibility(View.GONE);
        bigPlayView.setVisibility(View.GONE);
        retryBtnView.setVisibility(View.GONE);
        nextBtnView.setVisibility(View.GONE);
        centerHint.setVisibility(View.GONE);
    }

    private void showLoading(String text) {
        errorView.setVisibility(View.GONE);
        bigPlayView.setVisibility(View.GONE);
        retryBtnView.setVisibility(View.GONE);
        nextBtnView.setVisibility(View.GONE);
        loadingSpinner.setVisibility(View.VISIBLE);
        loadingView.setText(text);
        centerHint.setVisibility(View.VISIBLE);
    }

    private void updateCenter() {
        if (!controlsVisible) {
            centerHint.setVisibility(View.GONE);
            return;
        }
        boolean hasError = errorView.getVisibility() == View.VISIBLE;
        boolean paused = player != null && player.getPlaybackState() == Player.STATE_IDLE && currentIndex >= 0 && bigPlayView.getVisibility() == View.VISIBLE;
        centerHint.setVisibility(hasError || paused ? View.VISIBLE : View.GONE);
    }

    // ---------------------------------------------------------------------
    // 画质档：auto / hd(540p) / shd(720p) / fhd(1080p)
    // ---------------------------------------------------------------------
    private void updateQualityChip() {
        String label;
        switch (qualityTier) {
            case "hd": label = "540p"; break;
            case "shd": label = "720p"; break;
            case "fhd": label = "1080p"; break;
            default: label = "自动"; break;
        }
        qualityBtn.setText(label);
        boolean on = !"auto".equals(qualityTier);
        qualityBtn.setTextColor(on ? 0xFF1A0D00 : 0xFFE8E4DC);
        if (on) Ui.glassTint(qualityBtn, 18, Ui.ACCENT);
        else Ui.glassPanel(qualityBtn, 18);
    }

    private void setQualityTier(String tier) {
        qualityTier = tier;
        prefs.edit().putString(Prefs.KEY_QUALITY, tier).apply();
        updateQualityChip();
        if (currentIndex >= 0) playIndex(currentIndex);
    }

    private void showQualitySheet() {
        LinearLayout box = Ui.sheetBox(this);
        TextView title = Ui.text(this, "画质", 16, Ui.TEXT, true);
        box.addView(title);
        TextView tip = Ui.text(this, "「自动」= 局域网 1080p / 外网 720p（由服务器判断）；手动档对官方 CCTV 网关生效。", 11.5f, Ui.TEXT2, false);
        tip.setPadding(0, dp(4), 0, dp(10));
        box.addView(tip);
        String[][] opts = {{"auto", "自动（推荐）"}, {"fhd", "1080p 高清"}, {"shd", "720p 流畅"}, {"hd", "540p 省流"}};
        for (String[] o : opts) {
            final String key = o[0];
            boolean sel = key.equals(qualityTier);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            Ui.glassPanel(row, 14);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(8);
            row.setLayoutParams(rlp);
            TextView t = Ui.text(this, o[1], 14, sel ? 0xFFFFD9B0 : Ui.TEXT, sel);
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (sel) {
                ImageView ck = icon(R.drawable.ic_check, 20, Ui.ACCENT);
                row.addView(ck);
            }
            row.setOnClickListener(v -> { setQualityTier(key); toast("画质：" + o[1]); });
            Ui.press(row, 0.97f, true);
            box.addView(row);
        }
        AlertDialog d = Ui.dialog(this, wrapScroll(box), "画质");
        d.show();
    }

    private View wrapScroll(View content) {
        ScrollView sv = new ScrollView(this);
        sv.addView(content);
        return sv;
    }

    /** 是否是支持画质参数/公共源兜底的网关 .ts 地址：.ts 结尾且为官方 CCTV 频道（或已带 q= 参数）。 */
    private boolean isGatewayTs(String url) {
        if (url == null) return false;
        String base = url;
        int q = base.indexOf('?');
        boolean hasQ = q >= 0 && base.contains("q=");
        if (q >= 0) base = base.substring(0, q);
        if (!base.endsWith(".ts")) return false;
        return hasQ || BkClient.slugOf(base) != null;
    }

    private String urlFor(Channel c) {
        String u = c.url;
        if (isGatewayTs(u) && !"auto".equals(qualityTier)) {
            u = u + (u.contains("?") ? "&" : "?") + "q=" + qualityTier;
        }
        if (publicFallbackOnce && isGatewayTs(u)) {
            u = u + (u.contains("?") ? "&" : "?") + "src=public";
        }
        return u;
    }

    // =====================================================================
    // 订阅加载（多订阅 + 本地缓存 + 失败回退缓存）
    // =====================================================================
    private void loadPlaylist(String url, boolean allowCache) {
        if (url == null || url.trim().isEmpty()) {
            showLoading("还没有订阅地址，点「订阅」填写");
            return;
        }
        showLoading("正在加载订阅…");
        final String cachedM3u = prefs.getString(Prefs.KEY_CACHE_M3U, "");
        final String cachedEpg = prefs.getString(Prefs.KEY_CACHE_EPG, "");
        final boolean cacheFresh = allowCache && !cachedM3u.isEmpty()
                && System.currentTimeMillis() - prefs.getLong(Prefs.KEY_CACHE_AT, 0) < CACHE_TTL
                && url.equals(prefs.getString(Prefs.KEY_CACHE_URL, ""));
        io.execute(() -> {
            String body = null;
            String err = null;
            boolean netOk = false;
            if (cacheFresh) {
                body = cachedM3u;
            } else {
                try {
                    body = httpGet(url, 12000);
                    netOk = true;
                } catch (Exception e) {
                    err = e.getClass().getSimpleName();
                    Logs.add("sub", "load fail " + err + " " + url);
                }
            }
            final String netBody = body;
            final String netErr = err;
            final boolean fromNet = netOk;
            main.post(() -> {
                String text;
                if (netBody != null) {
                    text = netBody;
                    if (fromNet) {
                        prefs.edit().putString(Prefs.KEY_CACHE_M3U, netBody).putLong(Prefs.KEY_CACHE_AT, System.currentTimeMillis())
                                .putString(Prefs.KEY_CACHE_URL, url).apply();
                    }
                } else if (!cachedM3u.isEmpty()) {
                    text = cachedM3u;
                    toast("订阅加载失败（" + netErr + "），已使用上次缓存的频道列表");
                } else {
                    showError("订阅加载失败：" + netErr, false);
                    return;
                }
                applyPlaylist(PlaylistParser.parsePlaylist(text), cachedEpg, fromNet);
            });
        });
    }

    private void applyPlaylist(PlaylistParser.Playlist pl, String cachedEpg, boolean fromNet) {
        if (pl.channels.isEmpty()) {
            showError("订阅里没有解析到频道，请检查订阅地址", false);
            return;
        }
        String prevId = currentId();
        allChannels.clear();
        allChannels.addAll(pl.channels);
        loaded = true;
        rebuildGroups();
        if (cachedEpg != null && !cachedEpg.isEmpty()) epg = Epg.parse(cachedEpg);
        String epgUrl = pl.epgUrl;
        if (epgUrl.isEmpty()) epgUrl = prefs.getString(Prefs.KEY_EPG_URL, "");
        if (!epgUrl.isEmpty()) {
            prefs.edit().putString(Prefs.KEY_EPG_URL, epgUrl).apply();
            fetchEpg(epgUrl);
        }
        int idx = 0;
        String lastId = prefs.getString(Prefs.KEY_LAST_ID, "");
        if (!lastId.isEmpty()) {
            for (int i = 0; i < allChannels.size(); i++) {
                if (lastId.equals(keyOf(allChannels.get(i)))) { idx = i; break; }
            }
        }
        if (lastId.isEmpty()) idx = Math.min(prefs.getInt(Prefs.KEY_LAST_INDEX, 0), allChannels.size() - 1);
        applyFilter();
        if (prevId.isEmpty() || fromNet) playIndex(idx);
    }

    private void fetchEpg(String epgUrl) {
        epgIo.execute(() -> {
            try {
                String xml = httpGet(epgUrl, 15000, true);
                if (xml != null && xml.contains("<programme")) {
                    Epg parsed = Epg.parse(xml);
                    prefs.edit().putString(Prefs.KEY_CACHE_EPG, xml).apply();
                    main.post(() -> {
                        epg = parsed;
                        refreshEpgNow();
                    });
                }
            } catch (Exception e) {
                Logs.add("epg", "fetch fail " + e.getClass().getSimpleName());
            }
        });
    }

    private String httpGet(String urlStr, int timeoutMs) throws Exception {
        return httpGet(urlStr, timeoutMs, false);
    }

    private String httpGet(String urlStr, int timeoutMs, boolean gzip) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(timeoutMs);
        conn.setRequestProperty("User-Agent", "PocketLive/" + APP_VERSION);
        conn.setRequestProperty("Accept-Encoding", "identity");
        conn.connect();
        try (InputStream raw = conn.getInputStream();
             InputStream in = gzip ? new GZIPInputStream(raw) : raw;
             BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }

    // =====================================================================
    // 频道筛选 / 分组 / 搜索 / 收藏 / 最近 / 置顶 / 隐藏
    // =====================================================================
    private void rebuildGroups() {
        groups.clear();
        groupKeys.clear();
        groups.add(ALL_GROUP); groupKeys.put(ALL_GROUP, ALL_KEY);
        groups.add(FAV_GROUP); groupKeys.put(FAV_GROUP, FAV_KEY);
        groups.add(RECENT_GROUP); groupKeys.put(RECENT_GROUP, RECENT_KEY);
        LinkedHashSet<String> gs = new LinkedHashSet<>();
        for (Channel c : allChannels) {
            if (!c.group.isEmpty()) gs.add(c.group);
        }
        for (String g : gs) {
            groups.add(g);
            groupKeys.put(g, "g:" + g);
        }
        if (!groupKeys.containsValue(curGroupKey)) curGroupKey = ALL_KEY;
        buildGroupChips();
    }

    private void buildGroupChips() {
        groupBar.removeAllViews();
        for (String g : groups) {
            String key = groupKeys.get(g);
            boolean on = key != null && key.equals(curGroupKey);
            String label = g.equals(ALL_GROUP) ? "全部" : g.equals(FAV_GROUP) ? "★ 收藏" : g.equals(RECENT_GROUP) ? "🕘 最近" : shortGroup(g);
            TextView tv = Ui.chip(this, label, on);
            tv.setContentDescription("分组 " + label);
            tv.setOnClickListener(v -> {
                curGroupKey = key;
                buildGroupChips();
                applyFilter();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(7);
            groupBar.addView(tv, lp);
        }
    }

    private String shortGroup(String g) {
        String s = g.replaceAll("[\\p{So}\\p{Cn}\\uFE0F]", "").trim();
        return s.isEmpty() ? g : s;
    }

    private void applyFilter() {
        shownChannels.clear();
        List<Channel> normal = new ArrayList<>();
        List<Channel> pin = new ArrayList<>();
        for (Channel c : allChannels) {
            String k = keyOf(c);
            if (hidden.contains(k)) continue;
            if (FAV_KEY.equals(curGroupKey)) {
                if (!favs.contains(k)) continue;
            } else if (RECENT_KEY.equals(curGroupKey)) {
                if (!history.contains(k)) continue;
            } else if (curGroupKey.startsWith("g:")) {
                if (!c.group.equals(curGroupKey.substring(2))) continue;
            }
            if (!query.isEmpty() && !norm(c.name).contains(norm(query)) && !norm(c.id).contains(norm(query))) continue;
            if (pinned.contains(k)) pin.add(c); else normal.add(c);
        }
        if (RECENT_KEY.equals(curGroupKey)) {
            // 按最近播放顺序
            for (String hk : history) {
                for (Channel c : allChannels) {
                    if (keyOf(c).equals(hk) && !hidden.contains(hk)) {
                        if (query.isEmpty() || norm(c.name).contains(norm(query))) shownChannels.add(c);
                        break;
                    }
                }
            }
        } else {
            shownChannels.addAll(pin);
            shownChannels.addAll(normal);
        }
        adapter.setItems(shownChannels);
        adapter.setPlaying(shownIndex());
        countView.setText("共 " + shownChannels.size() + " 个");
        if (shownChannels.isEmpty() && !allChannels.isEmpty()) {
            if (FAV_KEY.equals(curGroupKey)) adapter.setEmptyHint("还没有收藏频道\n播放时点 ★ 即可收藏");
            else if (RECENT_KEY.equals(curGroupKey)) adapter.setEmptyHint("还没有播放记录");
            else adapter.setEmptyHint("没有匹配的频道");
        } else {
            adapter.setEmptyHint("");
        }
    }

    private int shownIndex() {
        if (currentIndex < 0 || currentIndex >= allChannels.size()) return -1;
        return shownChannels.indexOf(allChannels.get(currentIndex));
    }

    private static String norm(String s) {
        return s.toLowerCase().replace("-", "").replace(" ", "").replace("·", "");
    }

    private String keyOf(Channel c) {
        return (c.id.isEmpty() ? c.name : c.id) + "|" + c.name;
    }

    private String currentId() {
        if (currentIndex < 0 || currentIndex >= allChannels.size()) return "";
        return keyOf(allChannels.get(currentIndex));
    }

    private void onChannelTapped(int shownPos) {
        if (shownPos < 0 || shownPos >= shownChannels.size()) return;
        Channel c = shownChannels.get(shownPos);
        int idx = allChannels.indexOf(c);
        if (idx >= 0) {
            controlsVisible = true;
            topBar.setVisibility(View.VISIBLE);
            bottomBar.setVisibility(View.VISIBLE);
            topBar.setAlpha(1f);
            bottomBar.setAlpha(1f);
            playIndex(idx);
        }
    }

    private void stepChannel(int delta) {
        if (shownChannels.isEmpty()) return;
        int si = shownIndex();
        int next = (si < 0) ? 0 : Math.floorMod(si + delta, shownChannels.size());
        onChannelTapped(next);
    }

    private void toggleFav() {
        if (currentIndex < 0) return;
        String k = keyOf(allChannels.get(currentIndex));
        if (favs.contains(k)) {
            favs.remove(k);
            toast("已取消收藏");
        } else {
            favs.add(k);
            toast("已收藏，可在「收藏」分组查看");
        }
        Prefs.saveSet(prefs, Prefs.KEY_FAV, favs);
        adapter.setFavs(favs);
        updateFavIcon();
        if (FAV_KEY.equals(curGroupKey)) applyFilter();
    }

    private void updateFavIcon() {
        boolean fav = currentIndex >= 0 && favs.contains(keyOf(allChannels.get(currentIndex)));
        favIcon.setImageResource(fav ? R.drawable.ic_star : R.drawable.ic_star_outline);
        favIcon.setColorFilter(fav ? Ui.GOLD : Ui.TEXT);
    }

    private void recordHistory(Channel c) {
        String k = keyOf(c);
        history.remove(k);
        history.add(0, k);
        while (history.size() > 12) history.remove(history.size() - 1);
        Prefs.saveList(prefs, Prefs.KEY_HISTORY, history);
    }

    private void onChannelLongPress(int shownPos, View anchor) {
        if (shownPos < 0 || shownPos >= shownChannels.size()) return;
        final Channel c = shownChannels.get(shownPos);
        final String k = keyOf(c);
        boolean isFav = favs.contains(k);
        boolean isPin = pinned.contains(k);
        String[] items = {
                isFav ? "取消收藏" : "收藏频道",
                isPin ? "取消置顶" : "置顶频道",
                "隐藏此频道",
                "复制播放地址"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setTitle(c.name)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        if (isFav) { favs.remove(k); toast("已取消收藏"); }
                        else { favs.add(k); toast("已收藏"); }
                        Prefs.saveSet(prefs, Prefs.KEY_FAV, favs);
                        adapter.setFavs(favs);
                        updateFavIcon();
                        applyFilter();
                    } else if (which == 1) {
                        if (isPin) { pinned.remove(k); toast("已取消置顶"); }
                        else { pinned.add(k); toast("已置顶"); }
                        Prefs.saveSet(prefs, Prefs.KEY_PINNED, pinned);
                        applyFilter();
                    } else if (which == 2) {
                        hidden.add(k);
                        Prefs.saveSet(prefs, Prefs.KEY_HIDDEN, hidden);
                        toast("已隐藏，可在「设置 → 已隐藏频道」恢复");
                        applyFilter();
                    } else if (which == 3) {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("url", c.url));
                            toast("已复制地址");
                        }
                    }
                }).show();
    }

    // 搜索历史
    private void saveSearchHistory(String q) {
        if (q == null || q.trim().isEmpty()) return;
        q = q.trim();
        searchHistory.remove(q);
        searchHistory.add(0, q);
        while (searchHistory.size() > 8) searchHistory.remove(searchHistory.size() - 1);
        Prefs.saveList(prefs, Prefs.KEY_SEARCH_HISTORY, searchHistory);
        updateSearchHistoryRow();
    }

    private void updateSearchHistoryRow() {
        boolean show = searchBox != null && searchBox.hasFocus() && query.isEmpty() && !searchHistory.isEmpty();
        if (!show) {
            searchHistoryRow.setVisibility(View.GONE);
            return;
        }
        searchHistoryRow.removeAllViews();
        searchHistoryRow.setVisibility(View.VISIBLE);
        TextView label = Ui.text(this, "最近搜索", 11.5f, Ui.TEXT3, false);
        label.setPadding(0, dp(6), dp(6), 0);
        searchHistoryRow.addView(label);
        for (String h : searchHistory) {
            TextView chip = Ui.chipSmall(this, h, false);
            chip.setOnClickListener(v -> {
                searchBox.setText(h);
                searchBox.setSelection(h.length());
                hideKeyboard();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(6);
            searchHistoryRow.addView(chip, lp);
        }
        TextView clear = Ui.chipSmall(this, "清空", false);
        clear.setOnClickListener(v -> {
            searchHistory.clear();
            Prefs.saveList(prefs, Prefs.KEY_SEARCH_HISTORY, searchHistory);
            updateSearchHistoryRow();
        });
        searchHistoryRow.addView(clear);
    }

    // =====================================================================
    // 播放（错误分级 + 源回退）
    // =====================================================================
    private void playIndex(int index) { playIndex(index, false); }

    private void playIndex(int index, boolean isRetry) {
        if (index < 0 || index >= allChannels.size() || player == null) return;
        currentIndex = index;
        retryScheduled = false;
        lastError = null;
        if (!isRetry) { retryCount = 0; publicFallbackOnce = false; }
        Channel c = allChannels.get(index);
        recordHistory(c);
        prefs.edit().putString(Prefs.KEY_LAST_ID, keyOf(c)).putInt(Prefs.KEY_LAST_INDEX, index).apply();
        adapter.setPlaying(shownIndex());
        titleView.setText(c.name);
        updateFavIcon();
        String url = urlFor(c);
        Uri playUri = Uri.parse(url);
        bkSession = null;
        bkFallbackToGateway = false;
        boolean allowBk = useDeviceBk && !forceGatewayOnce;
        forceGatewayOnce = false;
        String bkSlug = allowBk ? BkClient.slugOf(c.url) : null;
        if (bkSlug != null) {
            bkSession = new BkSession(bkSlug, "fhd".equals(qualityTier));
            playUri = BkDataSource.playlistUri(bkSlug);
        }
        showLoading(bkSlug != null ? "正在连接央视 CDN（设备直连）…" : "正在连接…");
        playStartAt = System.currentTimeMillis();
        Logs.add("play", c.name + " -> " + (bkSlug != null ? "bk://" + bkSlug : url));
        try {
            player.stop();
            player.setMediaItem(MediaItem.fromUri(playUri));
            player.prepare();
            requestAudioFocus();
            player.setPlayWhenReady(true);
            playPauseIcon.setImageResource(R.drawable.ic_pause);
        } catch (Exception e) {
            showError("播放失败：" + e.getMessage(), false);
        }
        refreshEpgNow();
        if (RECENT_KEY.equals(curGroupKey)) applyFilter();
    }

    private void showError(String msg, boolean canRetry) {
        loadingSpinner.setVisibility(View.GONE);
        loadingView.setText("");
        bigPlayView.setVisibility(View.GONE);
        errorView.setText(msg);
        errorView.setVisibility(View.VISIBLE);
        retryBtnView.setVisibility(canRetry ? View.VISIBLE : View.GONE);
        nextBtnView.setVisibility(View.VISIBLE);
        centerHint.setVisibility(View.VISIBLE);
    }

    @Override
    public void onPlaybackStateChanged(int state) {
        if (state == Player.STATE_READY) {
            if (player != null && player.isPlaying()) {
                hideCenter();
                long ms = System.currentTimeMillis() - playStartAt;
                if (ms < 15000) Logs.add("play", "ready in " + ms + "ms");
            }
        } else if (state == Player.STATE_BUFFERING) {
            if (player != null && lastError == null && player.getPlayWhenReady()) {
                loadingSpinner.setVisibility(View.VISIBLE);
                loadingView.setText("缓冲中…");
                bigPlayView.setVisibility(View.GONE);
                retryBtnView.setVisibility(View.GONE);
                nextBtnView.setVisibility(View.GONE);
                errorView.setVisibility(View.GONE);
                centerHint.setVisibility(View.VISIBLE);
            }
        } else if (state == Player.STATE_ENDED) {
            loadingSpinner.setVisibility(View.GONE);
            loadingView.setText("播放结束");
            centerHint.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onIsPlayingChanged(boolean isPlaying) {
        playPauseIcon.setImageResource(isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        if (isPlaying) hideCenter();
    }

    private int classifyError(PlaybackException e) {
        int c = e.errorCode;
        if (c == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                || c == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                || c == PlaybackException.ERROR_CODE_IO_UNSPECIFIED
                || c == PlaybackException.ERROR_CODE_TIMEOUT) return ERR_NET;
        if (c == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                || c == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
                || c == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE
                || c == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                || c == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED) return ERR_SRC;
        if (c == PlaybackException.ERROR_CODE_DECODING_FAILED
                || c == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
                || c == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
                || c == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES) return ERR_DEC;
        return ERR_OTHER;
    }

    @Override
    public void onPlayerError(PlaybackException error) {
        // 设备端 BK 失败 → 自动回退服务器网关
        if (bkSession != null && !bkFallbackToGateway && currentIndex >= 0) {
            bkFallbackToGateway = true;
            bkSession = null;
            forceGatewayOnce = true;
            Logs.add("play", "device bk failed -> gateway: " + error.errorCode);
            toast("设备直连失败，切换服务器线路");
            playIndex(currentIndex);
            return;
        }
        int kind = classifyError(error);
        String detail = error.getCause() != null ? error.getCause().getClass().getSimpleName() : "";
        Logs.add("err", "kind=" + kind + " code=E" + error.errorCode + " " + detail + " ch=" + (currentIndex >= 0 ? allChannels.get(currentIndex).name : "?"));
        // 源错误：先试网关公共源兜底（一次）
        if (kind == ERR_SRC && currentIndex >= 0 && !publicFallbackOnce && isGatewayTs(allChannels.get(currentIndex).url)) {
            publicFallbackOnce = true;
            Logs.add("play", "source error -> retry ?src=public");
            playIndex(currentIndex, true);
            return;
        }
        lastError = error;
        if (kind == ERR_NET) {
            showError("网络异常，正在重试…", false);
            if (currentIndex < 0 || retryScheduled) return;
            retryScheduled = true;
            retryCount = Math.min(retryCount + 1, 3);
            long delay = 2000L << (retryCount - 1);   // 2s / 4s / 8s
            main.postDelayed(() -> {
                retryScheduled = false;
                if (currentIndex >= 0) playIndex(currentIndex, true);
            }, delay);
        } else if (kind == ERR_SRC) {
            showError("源暂时不可用（" + detail + "），可点「下一台」换台", true);
        } else if (kind == ERR_DEC) {
            showError("解码失败（" + detail + "），试试其他频道", true);
        } else {
            showError("播放出错（E" + error.errorCode + "）", true);
        }
    }

    // =====================================================================
    // EPG 当前/下一节目 + 节目单
    // =====================================================================
    private void refreshEpgNow() {
        if (currentIndex < 0 || currentIndex >= allChannels.size()) return;
        Channel c = allChannels.get(currentIndex);
        if (epg == null) {
            epgNowView.setText("正在播出 · 节目单加载中…");
            epgNextView.setText("点此查看全部频道节目单");
            return;
        }
        long now = System.currentTimeMillis();
        Epg.Program cur = epg.current(c.id, now);
        if (cur == null) cur = epg.current(c.name, now);
        Epg.Program nxt = epg.next(c.id, now);
        if (nxt == null) nxt = epg.next(c.name, now);
        if (cur != null) {
            epgNowView.setText("正在播出 · " + cur.title);
        } else {
            epgNowView.setText("正在播出 · 暂无节目单");
        }
        if (nxt != null) {
            long mins = Math.max(0, (nxt.start - now) / 60000);
            epgNextView.setText("下一档 · " + hm(nxt.start) + " " + nxt.title + "（" + mins + " 分钟后）· 点此看全部节目单");
        } else if (cur != null) {
            epgNextView.setText("点此查看全部频道节目单");
        } else {
            epgNextView.setText("该频道暂无 EPG 数据 · 点此看其他频道节目单");
        }
    }

    private String hm(long ms) {
        return new java.text.SimpleDateFormat("HH:mm", Locale.CHINA).format(new java.util.Date(ms));
    }

    private void showEpgSheet() {
        if (currentIndex < 0 || currentIndex >= allChannels.size()) return;
        final Channel c = allChannels.get(currentIndex);
        LinearLayout box = Ui.sheetBox(this);
        TextView title = Ui.text(this, c.name + " · 节目单", 16, Ui.TEXT, true);
        box.addView(title);
        List<Epg.Program> list = new ArrayList<>();
        if (epg != null) {
            long now = System.currentTimeMillis();
            list = epg.programs(c.id, now);
            if (list.isEmpty()) list = epg.programs(c.name, now);
        }
        if (list.isEmpty()) {
            TextView empty = Ui.text(this, epg == null
                    ? "节目单加载中，请稍候…"
                    : "该频道暂无 EPG 数据（节目单源未收录此频道）", 13, Ui.TEXT2, false);
            empty.setPadding(0, dp(14), 0, dp(8));
            box.addView(empty);
            TextView other = Ui.ghostButton(this, "看全部频道节目单");
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            olp.topMargin = dp(8);
            final AlertDialog tmp = Ui.dialog(this, box, "节目单");
            other.setOnClickListener(v -> { tmp.dismiss(); main.postDelayed(this::showAllEpgSheet, 150); });
            box.addView(other, olp);
        } else {
            long now = System.currentTimeMillis();
            ScrollView sv = new ScrollView(this);
            LinearLayout rows = new LinearLayout(this);
            rows.setOrientation(LinearLayout.VERTICAL);
            rows.setPadding(0, dp(8), 0, 0);
            int shownCount = 0;
            for (final Epg.Program p : list) {
                if (p.stop < now - 3600_000L) continue;
                if (shownCount++ > 40) break;
                rows.addView(programRow(p, now, null));
            }
            sv.addView(rows);
            box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(360)));
        }
        TextView close = Ui.ghostButton(this, "关闭");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);
        AlertDialog d = Ui.dialog(this, box, "节目单");
        close.setOnClickListener(v -> d.dismiss());
        box.addView(close, clp);
        d.show();
    }

    /** 全部节目单：所有频道当前节目 + 下一档；点击某频道切换并打开该频道节目单。 */
    private void showAllEpgSheet() {
        LinearLayout box = Ui.sheetBox(this);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(this, "全部节目单", 16, Ui.TEXT, true);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final String[] mode = {"now"};   // now=当前/下一档, all=当前频道全天
        final TextView nowChip = Ui.chipSmall(this, "当前/下一档", true);
        final TextView dayChip = Ui.chipSmall(this, "当前频道全天", false);
        head.addView(nowChip);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.leftMargin = dp(6);
        head.addView(dayChip, hlp);
        box.addView(head);

        ScrollView sv = new ScrollView(this);
        final LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(0, dp(8), 0, 0);
        sv.addView(rows);
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(430)));

        final AlertDialog d = Ui.dialog(this, box, "全部节目单");
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            rows.removeAllViews();
            long now = System.currentTimeMillis();
            if ("day".equals(mode[0])) {
                // 当前频道全天节目表
                if (currentIndex >= 0 && currentIndex < allChannels.size() && epg != null) {
                    Channel c = allChannels.get(currentIndex);
                    List<Epg.Program> list = epg.programs(c.id, now);
                    if (list.isEmpty()) list = epg.programs(c.name, now);
                    if (list.isEmpty()) {
                        rows.addView(emptyHintRow(c.name + " 暂无节目单数据"));
                    } else {
                        for (final Epg.Program p : list) {
                            if (p.stop < now - 3600_000L) continue;
                            rows.addView(programRow(p, now, null));
                        }
                    }
                } else {
                    rows.addView(emptyHintRow("暂无节目单数据（EPG 加载中）"));
                }
                return;
            }
            // 当前/下一档：按当前显示顺序（全部频道或当前筛选）
            List<Channel> src = shownChannels.isEmpty() ? allChannels : shownChannels;
            int shown = 0;
            for (final Channel c : src) {
                if (hidden.contains(keyOf(c))) continue;
                if (shown++ > 60) break;
                Epg.Program cur = epg == null ? null : epg.current(c.id, now);
                if (cur == null && epg != null) cur = epg.current(c.name, now);
                Epg.Program nxt = epg == null ? null : epg.next(c.id, now);
                if (nxt == null && epg != null) nxt = epg.next(c.name, now);
                boolean playing = currentIndex >= 0 && c == allChannels.get(currentIndex);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(10), dp(8), dp(10), dp(8));
                if (playing) Ui.glassTint(row, 12, Ui.ACCENT); else Ui.glassPanel(row, 12);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = dp(6);
                row.setLayoutParams(rlp);
                LinearLayout line1 = new LinearLayout(this);
                line1.setOrientation(LinearLayout.HORIZONTAL);
                line1.setGravity(Gravity.CENTER_VERTICAL);
                TextView name = Ui.text(this, c.name, 13.5f, playing ? 0xFFFFE0C2 : Ui.TEXT, true);
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                line1.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                String curText = cur != null ? hm(cur.start) + "–" + hm(cur.stop) + " " + cur.title : (epg == null ? "加载中…" : "暂无节目单");
                TextView t1 = Ui.text(this, curText, 12f, cur != null ? (playing ? 0xFFFFE0C2 : Ui.TEXT2) : Ui.TEXT3, false);
                t1.setSingleLine(true);
                t1.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(line1);
                row.addView(t1);
                if (nxt != null) {
                    TextView t2 = Ui.text(this, "下一档 " + hm(nxt.start) + " " + nxt.title, 11f, Ui.TEXT3, false);
                    t2.setSingleLine(true);
                    t2.setEllipsize(TextUtils.TruncateAt.END);
                    row.addView(t2);
                }
                final Channel fc = c;
                row.setOnClickListener(v -> {
                    int idx = allChannels.indexOf(fc);
                    if (idx >= 0) {
                        d.dismiss();
                        controlsVisible = true;
                        topBar.setVisibility(View.VISIBLE);
                        bottomBar.setVisibility(View.VISIBLE);
                        topBar.setAlpha(1f); bottomBar.setAlpha(1f);
                        playIndex(idx);
                        main.postDelayed(this::showEpgSheet, 300);
                    }
                });
                Ui.press(row, 0.97f, true);
                rows.addView(row);
            }
            if (shown == 0) rows.addView(emptyHintRow("没有频道"));
        };
        nowChip.setOnClickListener(v -> {
            mode[0] = "now";
            nowChip.setBackground(GlassDrawable.tint(getResources(), 18, Ui.ACCENT));
            nowChip.setTextColor(0xFF1A0D00);
            dayChip.setBackground(GlassDrawable.panel(getResources(), 18));
            dayChip.setTextColor(0xFFE8E4DC);
            refresh[0].run();
        });
        dayChip.setOnClickListener(v -> {
            mode[0] = "day";
            dayChip.setBackground(GlassDrawable.tint(getResources(), 18, Ui.ACCENT));
            dayChip.setTextColor(0xFF1A0D00);
            nowChip.setBackground(GlassDrawable.panel(getResources(), 18));
            nowChip.setTextColor(0xFFE8E4DC);
            refresh[0].run();
        });
        refresh[0].run();

        TextView close = Ui.ghostButton(this, "关闭");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);
        close.setOnClickListener(v -> d.dismiss());
        box.addView(close, clp);
        d.show();
    }

    private View emptyHintRow(String msg) {
        TextView tv = Ui.text(this, msg, 13, Ui.TEXT2, false);
        tv.setPadding(dp(4), dp(16), dp(4), dp(8));
        return tv;
    }

    /** 单行节目（供全部节目单/单频道节目单复用） */
    private View programRow(final Epg.Program p, long now, Runnable onRemind) {
        boolean live = p.start <= now && now < p.stop;
        boolean future = p.start > now;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(9), dp(10), dp(9));
        if (live) Ui.glassTint(row, 12, Ui.ACCENT); else Ui.glassPanel(row, 12);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(6);
        row.setLayoutParams(rlp);
        TextView time = Ui.text(this, hm(p.start) + "–" + hm(p.stop), 11.5f, live ? 0xFFFFD9B0 : Ui.TEXT3, false);
        time.setMinWidth(dp(86));
        row.addView(time);
        TextView name = Ui.text(this, p.title, 13.5f, live ? 0xFFFFE0C2 : (future ? Ui.TEXT : Ui.TEXT3), live);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (live) {
            TextView badge = Ui.chipSmall(this, "正在播出", true);
            badge.setTextSize(10.5f);
            badge.setPadding(dp(8), dp(2), dp(8), dp(2));
            row.addView(badge);
        } else if (future) {
            TextView badge = Ui.chipSmall(this, "提醒", false);
            badge.setTextSize(10.5f);
            badge.setPadding(dp(8), dp(2), dp(8), dp(2));
            badge.setOnClickListener(v -> {
                long delay = Math.max(0, p.start - System.currentTimeMillis());
                if (delay < 24 * 3600_000L) {
                    main.postDelayed(() -> toast("「" + p.title + "」开始播出了"), delay);
                    toast("已设提醒：" + hm(p.start) + " " + p.title);
                }
            });
            row.addView(badge);
        }
        return row;
    }

    /** 顶栏「更多」：画质 / 画中画 / 全部节目单 / 收藏 / 隐藏 / 复制地址 / 订阅设置 / 运行日志 */
    private void showMoreSheet() {
        LinearLayout box = Ui.sheetBox(this);
        box.addView(Ui.text(this, "更多操作", 16, Ui.TEXT, true));
        String[][] items = {
                {"画质切换", "画质"},
                {"画中画", "画中画"},
                {"全部节目单", "节目单"},
                {"当前频道节目单", "节目单"},
                {"收藏 / 取消收藏", "收藏"},
                {"隐藏当前频道", "隐藏"},
                {"复制当前播放地址", "复制"},
                {"订阅与设置", "设置"},
                {"运行日志", "日志"},
        };
        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(8), 0, 0);
        final AlertDialog d = Ui.dialog(this, box, "更多");
        for (String[] it : items) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(11), dp(12), dp(11));
            Ui.glassPanel(row, 12);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(6);
            row.setLayoutParams(rlp);
            row.addView(Ui.text(this, it[0], 13.5f, Ui.TEXT, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ImageView chev = icon(R.drawable.ic_chevron_right, 18, Ui.TEXT3);
            row.addView(chev);
            row.setOnClickListener(v -> {
                d.dismiss();
                switch (it[1]) {
                    case "画质": main.postDelayed(this::showQualitySheet, 150); break;
                    case "画中画": enterPip(); break;
                    case "节目单":
                        if (it[0].startsWith("当前")) main.postDelayed(this::showEpgSheet, 150);
                        else main.postDelayed(this::showAllEpgSheet, 150);
                        break;
                    case "收藏": toggleFav(); break;
                    case "隐藏": hideCurrentChannel(); break;
                    case "复制": copyCurrentUrl(); break;
                    case "设置": main.postDelayed(this::showSettingsSheet, 150); break;
                    case "日志": main.postDelayed(this::showLogsSheet, 150); break;
                }
            });
            Ui.press(row, 0.97f, true);
            list.addView(row);
        }
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView close = Ui.ghostButton(this, "关闭");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);
        close.setOnClickListener(v -> d.dismiss());
        box.addView(close, clp);
        d.show();
    }

    private void hideCurrentChannel() {
        if (currentIndex < 0 || currentIndex >= allChannels.size()) return;
        String k = keyOf(allChannels.get(currentIndex));
        String name = allChannels.get(currentIndex).name;
        hidden.add(k);
        Prefs.saveSet(prefs, Prefs.KEY_HIDDEN, hidden);
        toast("已隐藏 " + name + "，可在设置里恢复");
        applyFilter();
        stepChannel(1);
    }

    private void copyCurrentUrl() {
        if (currentIndex < 0 || currentIndex >= allChannels.size()) return;
        String u = allChannels.get(currentIndex).url;
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("url", u));
            toast("已复制播放地址");
        }
    }

    // =====================================================================
    // 音量面板 / 设置 / 订阅 / 日志 / 更新
    // =====================================================================
    private void showVolumePanel() {
        volPanel.setVisibility(volPanel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        volumeBar.setProgress(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC));
    }

    private void showSettingsSheet() {
        LinearLayout box = Ui.sheetBox(this);
        TextView title = Ui.text(this, "订阅与设置", 16, Ui.TEXT, true);
        box.addView(title);

        // 当前订阅列表
        box.addView(sectionLabel("订阅地址（点击切换）"));
        final List<String> urls = new ArrayList<>(Prefs.urls(prefs));
        LinearLayout urlList = new LinearLayout(this);
        urlList.setOrientation(LinearLayout.VERTICAL);
        for (final String u : urls) {
            boolean active = u.equals(subscribeUrl);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            if (active) Ui.glassTint(row, 12, Ui.ACCENT); else Ui.glassPanel(row, 12);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(6);
            row.setLayoutParams(rlp);
            TextView tv = Ui.text(this, (active ? "● " : "○ ") + u, 11.5f, active ? 0xFFFFE0C2 : Ui.TEXT, active);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (urls.size() > 1) {
                TextView del = Ui.chipSmall(this, "删除", false);
                del.setOnClickListener(v -> {
                    List<String> next = new ArrayList<>(Prefs.urls(prefs));
                    next.remove(u);
                    Prefs.saveUrls(prefs, next);
                    subUrls = next;
                    if (active) {
                        subscribeUrl = next.isEmpty() ? "" : next.get(0);
                        loadPlaylist(subscribeUrl, false);
                    }
                    toast("已删除订阅");
                });
                row.addView(del);
            }
            row.setOnClickListener(v -> {
                if (u.equals(subscribeUrl)) return;
                List<String> next = new ArrayList<>(urls);
                next.remove(u);
                next.add(0, u);
                Prefs.saveUrls(prefs, next);
                subUrls = next;
                subscribeUrl = u;
                toast("已切换订阅");
                loadPlaylist(u, false);
            });
            Ui.press(row, 0.97f, true);
            urlList.addView(row);
        }
        box.addView(urlList);

        // 新增订阅
        final EditText edit = new EditText(this);
        edit.setSingleLine(true);
        edit.setText(subscribeUrl);
        edit.setTextSize(12.5f);
        Ui.styleEdit(edit);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = dp(6);
        box.addView(edit, elp);
        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setPadding(0, dp(8), 0, 0);
        TextView save = Ui.gradientButton(this, "保存并加载", false);
        TextView def = Ui.ghostButton(this, "清空");
        TextView add = Ui.ghostButton(this, "添加订阅");
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.rightMargin = dp(8);
        addRow.addView(save, alp);
        LinearLayout.LayoutParams alp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp2.rightMargin = dp(8);
        addRow.addView(add, alp2);
        addRow.addView(def);
        box.addView(addRow);
        TextView tip = Ui.text(this, "填写你自己的 M3U / TXT 订阅地址（局域网或公网均可）", 10.5f, Ui.TEXT3, false);
        tip.setPadding(0, dp(6), 0, 0);
        box.addView(tip);

        // 画质
        box.addView(sectionLabel("画质"));
        LinearLayout qRow = new LinearLayout(this);
        qRow.setOrientation(LinearLayout.HORIZONTAL);
        String[][] qOpts = {{"auto", "自动"}, {"fhd", "1080p"}, {"shd", "720p"}, {"hd", "540p"}};
        for (String[] qo : qOpts) {
            TextView c = Ui.chip(this, qo[1], qo[0].equals(qualityTier));
            c.setOnClickListener(v -> { setQualityTier(qo[0]); });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = dp(8);
            qRow.addView(c, clp);
        }
        box.addView(qRow);

        // 开关
        box.addView(sectionLabel("播放"));
        final CheckBox bkBox = new CheckBox(this);
        bkBox.setText("官方 CCTV 由本机直连央视 CDN（高级，失败自动回退）");
        bkBox.setTextSize(13);
        Ui.styleCheck(bkBox);
        bkBox.setChecked(useDeviceBk);
        box.addView(bkBox);
        final CheckBox pipBox = new CheckBox(this);
        pipBox.setText("画中画（按 Home 自动小窗播放）");
        pipBox.setTextSize(13);
        Ui.styleCheck(pipBox);
        pipBox.setChecked(pipEnabled);
        box.addView(pipBox);

        // 工具
        box.addView(sectionLabel("工具"));
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        TextView hiddenBtn = Ui.ghostButton(this, "已隐藏频道 (" + hidden.size() + ")");
        hiddenBtn.setOnClickListener(v -> showHiddenSheet());
        TextView logBtn = Ui.ghostButton(this, "运行日志");
        logBtn.setOnClickListener(v -> showLogsSheet());
        TextView updBtn = Ui.ghostButton(this, "检查更新");
        updBtn.setOnClickListener(v -> maybeCheckUpdate(true));
        LinearLayout.LayoutParams tlp1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp1.rightMargin = dp(8);
        tools.addView(hiddenBtn, tlp1);
        LinearLayout.LayoutParams tlp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp2.rightMargin = dp(8);
        tools.addView(logBtn, tlp2);
        tools.addView(updBtn);
        box.addView(tools);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);

        AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setView(sv)
                .setNegativeButton("关闭", null)
                .create();
        dialog.setOnShowListener(d -> {
            if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(GlassDrawable.dark(getResources(), 24));
        });
        save.setOnClickListener(v -> {
            String url = edit.getText().toString().trim();
            if (url.isEmpty()) { toast("地址不能为空"); return; }
            List<String> next = new ArrayList<>(Prefs.urls(prefs));
            next.remove(url);
            next.add(0, url);
            Prefs.saveUrls(prefs, next);
            subUrls = next;
            subscribeUrl = url;
            useDeviceBk = bkBox.isChecked();
            pipEnabled = pipBox.isChecked();
            prefs.edit().putBoolean(Prefs.KEY_DEVICE_BK, useDeviceBk).putBoolean(Prefs.KEY_PIP, pipEnabled).apply();
            dialog.dismiss();
            loadPlaylist(url, false);
        });
        add.setOnClickListener(v -> {
            String url = edit.getText().toString().trim();
            if (url.isEmpty()) { toast("先填写订阅地址"); return; }
            List<String> next = new ArrayList<>(Prefs.urls(prefs));
            if (next.contains(url)) { toast("已存在该订阅"); return; }
            next.add(url);
            Prefs.saveUrls(prefs, next);
            toast("已添加订阅，点击列表可切换");
            dialog.dismiss();
            showSettingsSheet();
        });
        def.setOnClickListener(v -> edit.setText(""));
        bkBox.setOnCheckedChangeListener((b, c) -> {
            useDeviceBk = c;
            prefs.edit().putBoolean(Prefs.KEY_DEVICE_BK, c).apply();
        });
        pipBox.setOnCheckedChangeListener((b, c) -> {
            pipEnabled = c;
            prefs.edit().putBoolean(Prefs.KEY_PIP, c).apply();
        });
        dialog.show();
    }

    private TextView sectionLabel(String text) {
        TextView tv = Ui.text(this, text, 11.5f, Ui.ACCENT2, true);
        tv.setLetterSpacing(0.06f);
        tv.setPadding(0, dp(14), 0, dp(6));
        return tv;
    }

    private void showHiddenSheet() {
        LinearLayout box = Ui.sheetBox(this);
        box.addView(Ui.text(this, "已隐藏频道（点击恢复）", 16, Ui.TEXT, true));
        if (hidden.isEmpty()) {
            TextView t = Ui.text(this, "没有隐藏的频道。长按频道卡片可隐藏。", 13, Ui.TEXT2, false);
            t.setPadding(0, dp(12), 0, dp(8));
            box.addView(t);
        } else {
            ScrollView sv = new ScrollView(this);
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setPadding(0, dp(8), 0, 0);
            for (final String k : new ArrayList<>(hidden)) {
                final String name;
                int bar = k.indexOf('|');
                name = (bar >= 0 && bar + 1 < k.length()) ? k.substring(bar + 1) : k;
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(10), dp(9), dp(10), dp(9));
                Ui.glassPanel(row, 12);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = dp(6);
                row.setLayoutParams(rlp);
                row.addView(Ui.text(this, name, 13.5f, Ui.TEXT, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView restore = Ui.chipSmall(this, "恢复", true);
                row.addView(restore);
                list.addView(row);
            }
            sv.addView(list);
            box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(300)));
        }
        TextView close = Ui.ghostButton(this, "关闭");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);
        final AlertDialog d = Ui.dialog(this, box, "已隐藏频道");
        close.setOnClickListener(v -> d.dismiss());
        box.addView(close, clp);
        // 绑定恢复按钮（需要 dialog 引用以便恢复后重建）
        if (!hidden.isEmpty()) {
            ScrollView sv2 = (ScrollView) box.getChildAt(1);
            LinearLayout list2 = (LinearLayout) sv2.getChildAt(0);
            for (int i = 0; i < list2.getChildCount() && i < hidden.size(); i++) {
                final String k = new ArrayList<>(hidden).get(i);
                final String nm = k.contains("|") ? k.substring(k.indexOf('|') + 1) : k;
                View row = list2.getChildAt(i);
                if (row instanceof LinearLayout) {
                    View restore = ((LinearLayout) row).getChildAt(1);
                    restore.setOnClickListener(v -> restoreHidden(k, nm, d));
                }
            }
        }
        d.show();
    }

    private void restoreHidden(String k, String name, AlertDialog current) {
        hidden.remove(k);
        Prefs.saveSet(prefs, KEY_HIDDEN_PREF(), hidden);
        toast("已恢复 " + name);
        applyFilter();
        if (current != null) current.dismiss();
        showHiddenSheet();   // 重建列表，避免面板残留旧快照
    }

    private static String KEY_HIDDEN_PREF() { return Prefs.KEY_HIDDEN; }

    private void showLogsSheet() {
        LinearLayout box = Ui.sheetBox(this);
        box.addView(Ui.text(this, "运行日志（最近 200 条）", 16, Ui.TEXT, true));
        final TextView logView = Ui.text(this, Logs.dumpText().isEmpty() ? "暂无日志" : Logs.dumpText(), 10.5f, Ui.TEXT2, false);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setLineSpacing(dp(2), 1f);
        logView.setTextIsSelectable(true);
        ScrollView sv = new ScrollView(this);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(0, dp(8), 0, 0);
        wrap.addView(logView);
        sv.addView(wrap);
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(340)));
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setPadding(0, dp(8), 0, 0);
        TextView copy = Ui.gradientButton(this, "复制全部", false);
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("pocket-live-logs", Logs.dumpText()));
                toast("日志已复制");
            }
        });
        TextView clear = Ui.ghostButton(this, "清空");
        clear.setOnClickListener(v -> { Logs.clear(); logView.setText("暂无日志"); toast("已清空"); });
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp1.rightMargin = dp(8);
        btns.addView(copy, lp1);
        btns.addView(clear);
        AlertDialog d = Ui.dialog(this, box, "运行日志");
        TextView close = Ui.ghostButton(this, "关闭");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(8);
        close.setOnClickListener(v -> d.dismiss());
        btns.addView(close, clp);
        box.addView(btns);
        d.show();
    }

    private static int[] parseVersion(String v) {
        if (v == null) return new int[]{0, 0, 0};
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        int dash = s.indexOf('-');
        if (dash > 0) s = s.substring(0, dash);
        String[] parts = s.split("\\.");
        int[] out = new int[3];
        for (int i = 0; i < 3 && i < parts.length; i++) {
            try { out[i] = Integer.parseInt(parts[i].replaceAll("[^0-9]", "")); } catch (Exception e) { out[i] = 0; }
        }
        return out;
    }

    private static int compareVersion(String a, String b) {
        int[] x = parseVersion(a), y = parseVersion(b);
        for (int i = 0; i < 3; i++) if (x[i] != y[i]) return Integer.compare(x[i], y[i]);
        return 0;
    }

    private void maybeCheckUpdate(boolean manual) {
        long last = prefs.getLong(Prefs.KEY_LAST_UPDATE_CHECK, 0);
        if (!manual && System.currentTimeMillis() - last < 24 * 3600_000L) return;
        prefs.edit().putLong(Prefs.KEY_LAST_UPDATE_CHECK, System.currentTimeMillis()).apply();
        io.execute(() -> {
            String tag = null, url = RELEASE_PAGE, notes = "";
            String[][] sources = {
                    {RELEASE_API, RELEASE_PAGE},
                    {RELEASE_API_GH, RELEASE_PAGE_GH}
            };
            for (String[] src : sources) {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(src[0]).openConnection();
                    c.setConnectTimeout(6000);
                    c.setReadTimeout(8000);
                    c.setRequestProperty("User-Agent", "PocketLive/" + APP_VERSION);
                    c.setRequestProperty("Accept", "application/json");
                    try (InputStream in = c.getInputStream()) {
                        StringBuilder sb = new StringBuilder();
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                        JSONObject o = new JSONObject(sb.toString());
                        tag = o.optString("tag_name", "");
                        notes = o.optString("body", "");
                        url = src[1];
                        JSONArray assets = o.optJSONArray("assets");
                        if (assets != null) {
                            for (int i = 0; i < assets.length(); i++) {
                                JSONObject a = assets.getJSONObject(i);
                                String u = a.optString("browser_download_url", "");
                                if (u.endsWith(".apk")) { url = u; break; }
                            }
                        }
                    } finally {
                        c.disconnect();
                    }
                    if (tag != null && !tag.isEmpty()) break;
                } catch (Exception e) {
                    Logs.add("update", "check fail " + src[0].contains("gitee") + " " + e.getClass().getSimpleName());
                }
            }
            final String ftag = tag, furl = url, fnotes = notes;
            main.post(() -> {
                if (ftag == null || ftag.isEmpty()) {
                    if (manual) toast("检查更新失败（网络不可用）");
                    return;
                }
                boolean newer = compareVersion(ftag, APP_VERSION) > 0;
                if (!manual && !newer) return;
                String title = newer ? "发现新版本 " + ftag : "已是最新版本";
                String msg = newer ? ("当前 v" + APP_VERSION + "，最新 " + ftag + "\n\n" + Ui.ellipsize(fnotes, 240)) : ("当前 v" + APP_VERSION + " 已是最新");
                new AlertDialog.Builder(MainActivity.this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                        .setTitle(title)
                        .setMessage(msg)
                        .setPositiveButton(newer ? "打开下载页" : "好", (d, w) -> {
                            if (newer) {
                                try {
                                    startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(furl)));
                                } catch (Exception e) {
                                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("url", furl));
                                    toast("已复制下载链接");
                                }
                            }
                        })
                        .setNegativeButton(newer ? "稍后" : null, null)
                        .show();
            });
        });
    }

    private void toast(String msg) {
        Ui.toast(this, msg);
    }

    // =====================================================================
    // 按键（遥控器 / 耳机 / 键盘）
    // =====================================================================
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_VOLUME_UP: {
                int v = Math.min(maxVolume, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) + 1);
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
                if (controlsVisible) { volPanel.setVisibility(View.VISIBLE); volumeBar.setProgress(v); }
                return true;
            }
            case KeyEvent.KEYCODE_VOLUME_DOWN: {
                int v = Math.max(0, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) - 1);
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
                if (controlsVisible) { volPanel.setVisibility(View.VISIBLE); volumeBar.setProgress(v); }
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                stepChannel(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                stepChannel(1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
                if (searchBox != null && searchBox.hasFocus()) return super.onKeyDown(keyCode, event);
                togglePlayPause();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_INFO:
                if (!controlsVisible) { toggleControls(); return true; }
                if (keyCode == KeyEvent.KEYCODE_MENU) { showSettingsSheet(); return true; }
                if (keyCode == KeyEvent.KEYCODE_INFO) { showEpgSheet(); return true; }
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (player != null) { player.play(); hideCenter(); }
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (player != null && player.isPlaying()) togglePlayPause();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

    // =====================================================================
    // 生命周期
    // =====================================================================
    @Override
    protected void onPause() {
        super.onPause();
        if (inPip || (Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode())) {
            return;   // 画中画继续播放
        }
        if (player != null) {
            prefs.edit().putBoolean("was_playing", player.isPlaying()).apply();
            player.pause();
            abandonAudioFocus();
        }
        uiTick.removeCallbacks(epgTick);
    }

    @Override
    protected void onResume() {
        super.onResume();
        uiTick.removeCallbacks(epgTick);
        uiTick.postDelayed(epgTick, 30000);
        if (player != null && currentIndex >= 0 && !player.isPlaying() && lastError == null && loaded && !inPip) {
            if (prefs.getBoolean("was_playing", false)) player.play();
        }
        updateLayoutMode();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiTick.removeCallbacksAndMessages(null);
        if (player != null) {
            player.removeListener(this);
            player.release();
            player = null;
        }
        abandonAudioFocus();
        io.shutdownNow();
        epgIo.shutdownNow();
    }
}

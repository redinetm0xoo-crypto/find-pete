package uk.m0ptn.findpete;

import android.app.Activity;
import android.app.AlertDialog;
import android.Manifest;
import android.content.Intent;
import android.app.PendingIntent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.widget.Toast;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.location.Location;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.UnderlineSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.app.DatePickerDialog;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.Projection;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Overlay;
import org.osmdroid.views.overlay.Polyline;
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider;
import org.osmdroid.views.overlay.mylocation.IMyLocationProvider;
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    // ---- Sources ----
    static final String GARMIN_FEED = "https://share.garmin.com/Feed/Share/PeterNewman";
    static final int APRS_COL = 0xFF22C55E;   // APRS route: green
    static final int GARMIN_COL = 0xFF1D6FE5; // Garmin track: blue
    static final String CALLSIGN = "M0PTN";
    // Pete's aprs.fi API key is injected at build time from the APRS_KEY repo secret (kept out of the public source).
    static final String APRS_KEY = BuildConfig.APRS_KEY;
    static final String REPO = "redinetm0xoo-crypto/find-pete";
    static final String LATEST_RELEASE = "https://github.com/" + REPO + "/releases/latest";
    static final String WEB_APP = "https://redinetm0xoo-crypto.github.io/find-pete/"; // always the latest web app version
    // Find Pete web relay (Google Apps Script): the app uploads the APRS route it reads from aprs.fi so the web app can draw it
    static final String RELAY = "https://script.google.com/macros/s/AKfycbxZfH3-i5gn8EpMj-OHYhbXl59OaQ1d3YyVqn_6COTo3sq_WCIaLfbrXjOSXpuu7qU-/exec";
    static final long REFRESH_MS = 60 * 1000L; // refresh every minute
    static final long DAY_MS = 24 * 60 * 60 * 1000L;
    // MapShare "Send Message" - the same request Pete's MapShare page makes (not an official Garmin API).
    static final String MAPSHARE_PAGE = "https://share.garmin.com/PeterNewman";
    static final String MAPSHARE_SEND = MAPSHARE_PAGE + "/Map/SendMessageToDevices";
    static final String GARMIN_DEVICE_ID = "425003"; // Pete's AssignedDeviceId on MapShare (GPSMAP 66i)
    static final String DEFAULT_FROM = "+447702012482"; // reply number pre-filled in the Message Pete box
    static final int MAX_MESSAGE = 160;              // limit shown on the MapShare form
    static final long TWO_HOURS_MS = 2 * 60 * 60 * 1000L;
    static final long TWELVE_HOURS_MS = 12 * 60 * 60 * 1000L;
    static final int AGE_MID = 0xFFF97316; // orange: 2-12 hours old (green = under 2 h, red = over 12 h)
    // Pete's home "lat,lon" - injected at build time from the HOME_LOCATION repo secret (kept out of the public source).
    static final String HOME_LOCATION = BuildConfig.HOME_LOCATION;
    static final int REQ_LOCATION = 42;
    static final long TRACK_REFRESH_MS = 5 * 60 * 1000L; // re-read the APRS route from aprs.fi at most every 5 min
    // Key that lets this app save GPS tracker names on the relay (RELAY_KEY repo secret; kept out of the public source).
    static final String RELAY_KEY = BuildConfig.RELAY_KEY;
    // GPS trackers M0PTN-1 .. M0PTN-4 (given to other people): kept completely separate from Pete's own position.
    static final int[] TRK_COL = {0xFFA855F7, 0xFF3B82F6, 0xFFFACC15, 0xFF06B6D4}; // purple, blue, yellow, turquoise
    static final int[] TRK_TXT = {0xFF6B21A8, 0xFF1D4ED8, 0xFFA16207, 0xFF0E7490}; // darker shade for the number
    static final int NAME_MAX = 10;

    // ---- M0XOO app colours ----
    static final int BG = 0xFF0B1220, CARD = 0xFF131C2E, HDR = 0xFF0F1A30, LINE = 0xFF24314A,
            TX = 0xFFE6EDF7, MUT = 0xFF93A3BD, ACC = 0xFFF5A524, ACC_DARK = 0xFF1A1206,
            GOOD = 0xFF22C55E, BAD = 0xFFEF4444, BTN2 = 0xFF24314A;

    /** One position fix from one source. */
    static class Fix {
        String source;   // "Garmin inReach" or "APRS"
        String label;    // e.g. "M0PTN-9" or device type
        double lat, lon;
        long timeMs;     // time of the fix (UTC epoch ms)
        String extra;    // optional message / comment
    }

    MapView map;
    Marker marker;
    int markerRes, markerRing;
    MyLocationNewOverlay myLocation;
    WebView trackWeb;                                // hidden aprs.fi page used only to read the APRS route
    final List<Overlay> trackOverlays = new ArrayList<>();         // APRS route (green)
    final List<Overlay> garminOverlays = new ArrayList<>();        // Garmin inReach track (blue)
    long lastTrackLoadMs;
    boolean trackLoading;
    TextView tvDist;
    View mapPage, msgPage, infoCard;
    TextView[] tabs = new TextView[2];
    View[] tabBars = new View[2];
    int currentTab;
    List<Fix> aprsAll = new ArrayList<>();   // latest fix of every APRS suffix found (GPS trackers included)
    final java.util.Map<String, String> trackerNames = new java.util.HashMap<>(); // "M0PTN-2" -> "Dave" (from the relay)
    final java.util.Map<String, List<RoutePt>> trackerPts = new java.util.HashMap<>(); // each tracker's 24 h route
    final List<Overlay> trackerOverlays = new ArrayList<>();
    String trackerSig = "";
    View cardArrowRow;
    TextView tvArrow;
    final List<View> cardExtra = new ArrayList<>(); // shown only when the bottom card is expanded
    boolean cardOpen;
    // Log (permanent history from the relay's Google Sheet)
    boolean logMode;
    final List<Overlay> logOverlays = new ArrayList<>();
    TextView tvLogBar;
    String logWho = "Pete";
    int logPeriod = 3; // 0 year, 1 month, 2 week, 3 day
    final Calendar logDay = Calendar.getInstance();
    TextView tvHeadline, tvWhen, tvGarminRow, tvAprsRow, tvUpdate, tvStatus, tvWarn, tvMsgResult, tvLeft;
    View dotGarmin, dotAprs;
    EditText etFrom, etMsg;
    Button btnRefresh, btnShare, btnSend;
    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService pool = Executors.newFixedThreadPool(3);
    Fix garmin, aprs, best;
    String garminErr, aprsErr;
    boolean loading, centredOnce, sending;
    long lastRefreshMs;

    final Runnable autoRefresh = new Runnable() {
        @Override public void run() {
            refresh();
            ui.postDelayed(this, REFRESH_MS);
        }
    };
    final Runnable tick = new Runnable() {
        @Override public void run() {
            showResult();
            ui.postDelayed(this, 30_000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (CookieHandler.getDefault() == null) CookieHandler.setDefault(new CookieManager()); // MapShare session cookies
        Configuration.getInstance().setUserAgentValue("FindPete/" + BuildConfig.VERSION_NAME + " (" + getPackageName() + ")");
        Configuration.getInstance().setOsmdroidBasePath(getCacheDir());
        Configuration.getInstance().setOsmdroidTileCache(new java.io.File(getCacheDir(), "tiles"));
        try {
            getWindow().setStatusBarColor(HDR);
            getWindow().setNavigationBarColor(HDR);
        } catch (Exception ignored) { }
        buildUi();
        checkForUpdate(false);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (ACTION_INSTALL.equals(intent.getAction())) onInstallStatus(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        map.onResume();
        if (myLocation != null) myLocation.enableMyLocation();
        ui.removeCallbacks(autoRefresh);
        ui.removeCallbacks(tick);
        ui.post(autoRefresh);
        ui.postDelayed(tick, 30_000L);
    }

    @Override
    protected void onPause() {
        super.onPause();
        map.onPause();
        if (myLocation != null) myLocation.disableMyLocation();
        ui.removeCallbacks(autoRefresh);
        ui.removeCallbacks(tick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        pool.shutdownNow();
        trackWeb.destroy();
    }

    // ------------------------------------------------------------------ UI helpers

    int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    TextView text(float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    GradientDrawable rounded(int fill, float radiusDp, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (stroke != 0) g.setStroke(Math.max(1, dp(1)), stroke);
        return g;
    }


    Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTextColor(primary ? ACC_DARK : TX);
        b.setBackground(rounded(primary ? ACC : BTN2, 10, 0));
        b.setStateListAnimator(null);
        b.setPadding(dp(16), dp(10), dp(16), dp(10));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        return b;
    }

    EditText field(String hint, boolean multi) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextColor(TX);
        e.setHintTextColor(MUT);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        e.setBackground(rounded(BG, 10, LINE));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (multi) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setMinLines(4);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            e.setSingleLine(true);
        }
        return e;
    }

    View dot() {
        View v = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(MUT);
        v.setBackground(g);
        return v;
    }

    void setDot(View v, int color) { ((GradientDrawable) v.getBackground()).setColor(color); }

    float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
    }

    /** M0PTN-1 .. M0PTN-4 are GPS trackers. */
    static boolean isTracker(String label) {
        return label != null && label.matches(CALLSIGN + "-[1-4]");
    }

    static int trackerNo(String label) { return label.charAt(label.length() - 1) - '0'; }

    /** The tracker's name if it has been given one, otherwise just its number ("2"). */
    String trackerName(String label) {
        String n = trackerNames.get(label);
        return n != null && !n.isEmpty() ? n : String.valueOf(trackerNo(label)); // default: just the number
    }

    LinearLayout.LayoutParams lp(int w, int h, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(topDp);
        return p;
    }

    // ------------------------------------------------------------------ UI

    void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(HDR);
        root.setFitsSystemWindows(true);

        // Header: icon + "Find Pete" + amber callsign
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(HDR);
        header.setPadding(dp(14), dp(10), dp(14), dp(10));
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(getDrawable(R.mipmap.ic_launcher));
        icon.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(10));
            }
        });
        icon.setClipToOutline(true);
        header.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(12), 0, 0, 0);
        TextView title = text(19, TX, true);
        title.setText("Find Pete");
        TextView sub = text(12, ACC, true);
        sub.setText(CALLSIGN + "  ·  GARMIN + APRS");
        sub.setLetterSpacing(0.06f);
        titles.addView(title);
        titles.addView(sub);
        header.addView(titles);
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));
        View hline = new View(this);
        hline.setBackgroundColor(LINE);
        root.addView(hline, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));

        // Update banner (hidden until a newer release is found)
        tvUpdate = text(14, ACC_DARK, true);
        tvUpdate.setBackgroundColor(ACC);
        tvUpdate.setPadding(dp(16), dp(10), dp(16), dp(10));
        tvUpdate.setVisibility(View.GONE);
        root.addView(tvUpdate, new LinearLayout.LayoutParams(-1, -2));

        // Tabs with amber underline on the selected one
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setBackgroundColor(HDR);
        String[] names = {"Map", "Message"};
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            TextView t = text(14, MUT, true);
            t.setText(names[i]);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(4), dp(12), dp(4), dp(10));
            View bar = new View(this);
            cell.addView(t, new LinearLayout.LayoutParams(-1, -2));
            cell.addView(bar, new LinearLayout.LayoutParams(-1, dp(3)));
            cell.setOnClickListener(v -> showTab(idx));
            tabs[i] = t;
            tabBars[i] = bar;
            tabRow.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        root.addView(tabRow, new LinearLayout.LayoutParams(-1, -2));
        View tline = new View(this);
        tline.setBackgroundColor(LINE);
        root.addView(tline, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));

        // Page area
        FrameLayout pages = new FrameLayout(this);
        pages.setBackgroundColor(BG);

        // 1. Map: Pete's latest position, APRS route and OSM attribution
        FrameLayout mapBox = new FrameLayout(this);
        map = new MapView(this);
        map.setTileSource(TileSourceFactory.MAPNIK);
        map.setMultiTouchControls(true);
        map.setTilesScaledToDpi(true);
        map.getController().setZoom(6.0);
        map.getController().setCenter(new GeoPoint(52.5, -1.9)); // UK until a fix arrives
        mapBox.addView(map, new FrameLayout.LayoutParams(-1, -1));
        TextView osm = text(10, 0xFF333333, false);
        osm.setText("© OpenStreetMap contributors");
        osm.setBackgroundColor(0xCCFFFFFF);
        osm.setPadding(dp(4), dp(1), dp(4), dp(1));
        osm.setOnClickListener(v -> open("https://www.openstreetmap.org/copyright"));
        mapBox.addView(osm, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END));
        trackWeb = new WebView(this);
        trackWeb.getSettings().setJavaScriptEnabled(true);
        trackWeb.getSettings().setDomStorageEnabled(true);
        trackWeb.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) { readTrack(0, trackSeq); }
        });
        trackWeb.setVisibility(View.INVISIBLE);
        mapBox.addView(trackWeb, 0, new FrameLayout.LayoutParams(dp(360), dp(360)));
        // Bar across the top of the map while a log is shown (tap to close it and go back to live)
        tvLogBar = text(13, ACC_DARK, true);
        tvLogBar.setBackgroundColor(0xF2F5A524);
        tvLogBar.setPadding(dp(12), dp(8), dp(12), dp(8));
        tvLogBar.setVisibility(View.GONE);
        tvLogBar.setOnClickListener(v -> closeLog());
        mapBox.addView(tvLogBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        mapPage = mapBox;
        pages.addView(mapBox, new FrameLayout.LayoutParams(-1, -1));

        // 2. Message Pete
        msgPage = buildMessagePage();
        msgPage.setVisibility(View.GONE);
        pages.addView(msgPage, new FrameLayout.LayoutParams(-1, -1));
        root.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Info card (latest position + both sources)
        LinearLayout infoWrap = new LinearLayout(this);
        infoWrap.setBackgroundColor(BG);
        infoWrap.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(CARD, 12, LINE));
        card.setPadding(dp(14), dp(2), dp(14), dp(10));
        // Up / down triangle at the top: the card starts small (more map); tap the triangle or the card to expand,
        // tap the down triangle to make it small again.
        tvArrow = text(13, MUT, false);
        tvArrow.setGravity(Gravity.CENTER);
        tvArrow.setPadding(0, dp(2), 0, dp(4));
        tvArrow.setOnClickListener(v -> setCardOpen(!cardOpen));
        cardArrowRow = tvArrow;
        card.addView(tvArrow, new LinearLayout.LayoutParams(-1, -2));
        card.setOnClickListener(v -> { if (!cardOpen) setCardOpen(true); });
        tvHeadline = text(17, TX, true);
        tvHeadline.setText("Looking for Pete…");
        tvHeadline.setOnClickListener(v -> {
            if (best != null && best == garmin) open(MAPSHARE_PAGE);
            else if (best != null && best == aprs) open(aprsMapUrl());
        });
        LinearLayout headRow = new LinearLayout(this);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        headRow.addView(tvHeadline, new LinearLayout.LayoutParams(0, -2, 1f));
        tvDist = text(17, ACC, true);
        tvDist.setPadding(dp(10), 0, 0, 0);
        headRow.addView(tvDist);
        card.addView(headRow);
        tvWhen = text(14, TX, false);
        card.addView(tvWhen, lp(-1, -2, 2));
        LinearLayout r1 = new LinearLayout(this);
        r1.setGravity(Gravity.CENTER_VERTICAL);
        dotGarmin = dot();
        tvGarminRow = text(13, MUT, false);
        r1.addView(dotGarmin, new LinearLayout.LayoutParams(dp(9), dp(9)));
        r1.addView(tvGarminRow, new LinearLayout.LayoutParams(0, -2, 1f));
        tvGarminRow.setPadding(dp(8), 0, 0, 0);
        card.addView(r1, lp(-1, -2, 8));
        cardExtra.add(r1);
        LinearLayout r2 = new LinearLayout(this);
        r2.setGravity(Gravity.CENTER_VERTICAL);
        dotAprs = dot();
        tvAprsRow = text(13, MUT, false);
        r2.addView(dotAprs, new LinearLayout.LayoutParams(dp(9), dp(9)));
        r2.addView(tvAprsRow, new LinearLayout.LayoutParams(0, -2, 1f));
        tvAprsRow.setPadding(dp(8), 0, 0, 0);
        card.addView(r2, lp(-1, -2, 4));
        cardExtra.add(r2);
        // Colour key for the status dots, map points, route line and the ring round Pete's symbol
        LinearLayout key = new LinearLayout(this);
        key.setGravity(Gravity.CENTER_VERTICAL);
        int[] kc = {GOOD, AGE_MID, BAD};
        String[] kt = {"under 2 h", "2\u201312 h", "over 12 h"};
        for (int i = 0; i < 3; i++) {
            View kd = dot();
            setDot(kd, kc[i]);
            LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(dp(9), dp(9));
            if (i > 0) kp.leftMargin = dp(14);
            key.addView(kd, kp);
            TextView kl = text(12, MUT, false);
            kl.setText(kt[i]);
            kl.setPadding(dp(6), 0, 0, 0);
            key.addView(kl);
        }
        card.addView(key, lp(-1, -2, 6));
        cardExtra.add(key);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        btnRefresh = button("Refresh", false);
        btnRefresh.setOnClickListener(v -> refresh());
        row.addView(btnRefresh);
        btnShare = button("Share", false);
        btnShare.setOnClickListener(v -> shareWebApp());
        LinearLayout.LayoutParams shp = new LinearLayout.LayoutParams(-2, -2);
        shp.leftMargin = dp(8);
        row.addView(btnShare, shp);
        tvStatus = text(12, MUT, false);
        tvStatus.setPadding(dp(12), 0, 0, 0);
        row.addView(tvStatus, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(row, lp(-1, -2, 10));
        infoWrap.addView(card, new LinearLayout.LayoutParams(-1, -2));
        infoCard = infoWrap;
        root.addView(infoWrap, new LinearLayout.LayoutParams(-1, -2));
        setCardOpen(false);

        // Footer: "Built by M0PTN  |  v1.x  |  Update"
        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER);
        foot.setBackgroundColor(HDR);
        foot.setPadding(0, dp(9), 0, dp(9));
        TextView built = text(13, MUT, false);
        built.setText("Built by ");
        TextView call = text(13, ACC, true);
        call.setText(underline(CALLSIGN));
        call.setOnClickListener(v -> open("https://www.qrz.com/db/" + CALLSIGN));
        TextView sep = text(13, MUT, false);
        sep.setText("   |   ");
        TextView ver = text(13, ACC, true);
        ver.setText(underline("v" + BuildConfig.VERSION_NAME));
        ver.setOnClickListener(v -> showHistory());
        foot.addView(built);
        foot.addView(call);
        foot.addView(sep);
        foot.addView(ver);
        TextView sep3 = text(13, MUT, false);
        sep3.setText("   |   ");
        TextView info = text(13, ACC, true);
        info.setText(underline("Info"));
        info.setOnClickListener(v -> showInfo());
        foot.addView(sep3);
        foot.addView(info);
        TextView sep4 = text(13, MUT, false);
        sep4.setText("   |   ");
        TextView logLink = text(13, ACC, true);
        logLink.setText(underline("Log"));
        logLink.setOnClickListener(v -> showLogPicker());
        foot.addView(sep4);
        foot.addView(logLink);
        View fline = new View(this);
        fline.setBackgroundColor(LINE);
        root.addView(fline, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));
        root.addView(foot, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
        showTab(0);
        addHomeMarker();
        setUpMyLocation();
    }

    /** Small card (headline, time, coordinates, Refresh) or full card (plus status rows and colour key). */
    void setCardOpen(boolean open) {
        cardOpen = open;
        for (View v : cardExtra) v.setVisibility(open ? View.VISIBLE : View.GONE);
        tvArrow.setText(open ? "\u25BC" : "\u25B2");
    }

    // ------------------------------------------------------------------ Home + phone location

    void addHomeMarker() {
        try {
            String[] p = HOME_LOCATION.split(",");
            if (p.length != 2) return;
            Marker home = new Marker(map);
            home.setPosition(new GeoPoint(Double.parseDouble(p[0].trim()), Double.parseDouble(p[1].trim())));
            home.setIcon(getDrawable(R.drawable.marker_home));
            home.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
            home.setTitle("Pete's home");
            map.getOverlays().add(0, home); // under Pete's marker
        } catch (Exception ignored) { }
    }

    boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    void setUpMyLocation() {
        if (hasLocationPermission()) {
            startMyLocation();
        } else {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LOCATION && hasLocationPermission()) startMyLocation();
    }

    /** Standard blue "you are here" dot; the map stays centred on Pete. */
    void startMyLocation() {
        if (myLocation != null) return;
        GpsMyLocationProvider provider = new GpsMyLocationProvider(this);
        myLocation = new MyLocationNewOverlay(provider, map) {
            @Override public void onLocationChanged(Location location, IMyLocationProvider source) {
                super.onLocationChanged(location, source);
                ui.post(MainActivity.this::updateDistance);
            }
        };
        Bitmap dot = blueDot();
        myLocation.setDirectionArrow(dot, dot);
        myLocation.setPersonAnchor(0.5f, 0.5f);
        myLocation.setDirectionAnchor(0.5f, 0.5f);
        myLocation.setDrawAccuracyEnabled(true);
        myLocation.enableMyLocation();
        map.getOverlays().add(myLocation);
        map.invalidate();
    }

    Bitmap blueDot() {
        int size = dp(20);
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0x40000000);
        c.drawCircle(size / 2f, size / 2f + dp(1), size / 2f - dp(1), p);
        p.setColor(Color.WHITE);
        c.drawCircle(size / 2f, size / 2f, size / 2f - dp(1.5f), p);
        p.setColor(0xFF1A73E8);
        c.drawCircle(size / 2f, size / 2f, size / 2f - dp(4), p);
        return b;
    }

    static double milesBetween(double lat1, double lon1, double lat2, double lon2) {
        double r = 3958.8; // Earth radius in miles
        double dLat = Math.toRadians(lat2 - lat1), dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /** Orange straight-line distance from this phone to Pete's last-seen position (hidden if either is unknown). */
    void updateDistance() {
        if (tvDist == null) return;
        GeoPoint me = myLocation != null ? myLocation.getMyLocation() : null;
        if (me == null || best == null) { tvDist.setText(""); return; }
        double mi = milesBetween(me.getLatitude(), me.getLongitude(), best.lat, best.lon);
        tvDist.setText(mi < 10 ? String.format(Locale.UK, "%.1f mi", mi) : String.format(Locale.UK, "%d mi", Math.round(mi)));
    }

    View buildMessagePage() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(CARD, 12, LINE));
        card.setPadding(dp(16), dp(14), dp(16), dp(16));

        TextView h = text(18, TX, true);
        h.setText("Message Pete");
        card.addView(h);
        TextView info = text(13, MUT, false);
        info.setText("Sent by satellite to Pete's Garmin inReach (GPSMAP 66i). It arrives when the device next checks for messages.");
        card.addView(info, lp(-1, -2, 4));

        TextView l1 = text(13, TX, true);
        l1.setText("Your mobile or email (for Pete's reply)");
        card.addView(l1, lp(-1, -2, 14));
        etFrom = field("+44… or name@example.com", false);
        etFrom.setText(DEFAULT_FROM); // pre-filled every time; delete or change it before sending
        card.addView(etFrom, lp(-1, -2, 6));
        TextView hintFrom = text(12, MUT, false);
        hintFrom.setText("Mobile numbers need + and the country code.");
        card.addView(hintFrom, lp(-1, -2, 4));

        TextView l2 = text(13, TX, true);
        l2.setText("Message");
        card.addView(l2, lp(-1, -2, 14));
        etMsg = field("Type your message", true);
        etMsg.setFilters(new android.text.InputFilter[]{ new android.text.InputFilter.LengthFilter(MAX_MESSAGE) });
        card.addView(etMsg, lp(-1, -2, 6));
        tvLeft = text(12, MUT, false);
        tvLeft.setGravity(Gravity.END);
        tvLeft.setText(MAX_MESSAGE + " characters remaining");
        card.addView(tvLeft, lp(-1, -2, 4));
        etMsg.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(Editable e) {
                int left = MAX_MESSAGE - e.length();
                tvLeft.setText(left + " characters remaining");
                tvLeft.setTextColor(left <= 10 ? ACC : MUT);
            }
        });

        tvWarn = text(14, BAD, true);
        tvWarn.setText("Pete's Garmin inReach hasn't logged a location in the last 24 hours, so it's quite unlikely it is in use at the moment.");
        tvWarn.setVisibility(View.GONE);
        card.addView(tvWarn, lp(-1, -2, 12));

        btnSend = button("Send to Pete's inReach", true);
        btnSend.setOnClickListener(v -> sendFromTab());
        card.addView(btnSend, lp(-1, -2, 14));
        tvMsgResult = text(14, GOOD, true);
        tvMsgResult.setVisibility(View.GONE);
        card.addView(tvMsgResult, lp(-1, -2, 10));

        wrap.addView(card, new LinearLayout.LayoutParams(-1, -2));
        sv.addView(wrap, new FrameLayout.LayoutParams(-1, -2));
        return sv;
    }

    void showTab(int idx) {
        currentTab = idx;
        for (int i = 0; i < 2; i++) {
            tabs[i].setTextColor(i == idx ? TX : MUT);
            tabBars[i].setBackgroundColor(i == idx ? ACC : 0x00000000);
        }
        mapPage.setVisibility(idx == 0 ? View.VISIBLE : View.GONE);
        msgPage.setVisibility(idx == 1 ? View.VISIBLE : View.GONE);
        infoCard.setVisibility(idx == 1 ? View.GONE : View.VISIBLE);
        if (idx == 1) updateWarning();
    }

    /** aprs.fi map with the 24-hour track of every M0PTN suffix heard in the last 24 hours (newest one if none). */
    String aprsMapUrl() {
        StringBuilder calls = new StringBuilder();
        long cutoff = System.currentTimeMillis() - DAY_MS;
        Fix newest = null;
        for (Fix f : aprsAll) {
            if (isTracker(f.label)) continue; // GPS trackers are not Pete
            if (newest == null || f.timeMs > newest.timeMs) newest = f;
            if (f.timeMs < cutoff) continue;
            if (calls.length() > 0) calls.append("%2C");
            calls.append("a%2F").append(f.label);
        }
        if (calls.length() == 0) calls.append("a%2F").append(newest != null ? newest.label : CALLSIGN);
        return "https://aprs.fi/?call=" + calls + "&timerange=86400&tail=86400";
    }

    /** Android share sheet (WhatsApp, Messages, email...) with the link to the latest Find Pete web app. */
    void shareWebApp() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "Find Pete");
        send.putExtra(Intent.EXTRA_TEXT, "Find Pete (M0PTN) – latest position: " + WEB_APP);
        startActivity(Intent.createChooser(send, "Share Find Pete"));
    }

    // ------------------------------------------------------------------ APRS route on the Map tab

    /** JS run inside the hidden aprs.fi page: returns the plotted route lines with each point's time. */
    static final String TRACK_JS = "(function(){if(typeof LM==='undefined'||typeof L==='undefined')return null;"
            + "var ls=[];LM.eachLayer(function(l){ls.push(l);});"
            + "var pts=[];ls.forEach(function(l){if(!(l instanceof L.Marker))return;for(var k in l){if(!l.hasOwnProperty(k))continue;var v=l[k];"
            + "if(v&&typeof v==='object'&&typeof v.t_start==='number'&&typeof v.lat==='number'&&typeof v.lng==='number'){pts.push([v.lat,v.lng,v.t_end||v.t_start]);break;}}});"
            + "var lines=[];ls.forEach(function(l){if(l instanceof L.Polyline&&!(l instanceof L.Polygon)){var a=l.getLatLngs();if(a.length&&a[0].lat===undefined)a=a[0];"
            + "lines.push(a.map(function(p){var t=0;for(var i=0;i<pts.length;i++){if(Math.abs(pts[i][0]-p.lat)<1e-6&&Math.abs(pts[i][1]-p.lng)<1e-6){t=Math.max(t,pts[i][2]);}}return[p.lat,p.lng,t];}));}});"
            + "if(!lines.length&&!pts.length)return null;return JSON.stringify(lines);})()";

    // One aprs.fi page load per job: Pete's own stations together, then each GPS tracker on its own,
    // so every tracker's route stays separate from Pete's and from the other trackers.
    final List<String[]> trackJobs = new ArrayList<>(); // {"" = Pete or tracker label, aprs.fi url}
    int trackJob, trackSeq, trackDoneSeq = -1;
    String cyclePete;
    JSONObject cycleTrackers = new JSONObject();

    static String aprsTrackUrl(String calls) {
        return "https://aprs.fi/?call=" + calls + "&timerange=86400&tail=86400";
    }

    /** Re-reads the routes from the hidden aprs.fi page (24 h, recently heard suffixes only) at most every 5 minutes. */
    void maybeLoadTrack() {
        if (trackWeb == null || trackLoading) return;
        if (System.currentTimeMillis() - lastTrackLoadMs < TRACK_REFRESH_MS) return;
        StringBuilder calls = new StringBuilder();
        long cutoff = System.currentTimeMillis() - DAY_MS;
        trackJobs.clear();
        for (Fix f : aprsAll) {
            if (f.timeMs < cutoff) continue;
            if (isTracker(f.label)) { trackJobs.add(new String[]{f.label, aprsTrackUrl("a%2F" + f.label)}); continue; }
            if (calls.length() > 0) calls.append("%2C");
            calls.append("a%2F").append(f.label);
        }
        if (calls.length() > 0) trackJobs.add(0, new String[]{"", aprsTrackUrl(calls.toString())});
        else { aprsPts = new ArrayList<>(); redrawRoute(); } // Pete not heard on APRS in the last 24 h
        if (trackJobs.isEmpty()) return;
        lastTrackLoadMs = System.currentTimeMillis();
        trackLoading = true;
        trackJob = 0;
        cyclePete = null;
        cycleTrackers = new JSONObject();
        loadTrackJob();
    }

    void loadTrackJob() {
        final int seq = ++trackSeq;
        trackWeb.loadUrl(trackJobs.get(trackJob)[1]);
        ui.postDelayed(() -> { if (seq == trackSeq && trackDoneSeq != seq) trackJobDone(seq, null); }, 45_000L); // never stall
    }

    /** Polls the page until aprs.fi has drawn the route (up to ~20 s). */
    void readTrack(int attempt, int seq) {
        if (seq != trackSeq || trackDoneSeq == seq || !trackLoading) return;
        trackWeb.evaluateJavascript(TRACK_JS, result -> {
            if (seq != trackSeq || trackDoneSeq == seq) return;
            String json = null;
            try {
                Object v = new JSONTokener(result).nextValue();
                if (v instanceof String) json = (String) v;
            } catch (Exception ignored) { }
            if (json == null) {
                if (attempt < 20) ui.postDelayed(() -> readTrack(attempt + 1, seq), 1000);
                else trackJobDone(seq, null);
                return;
            }
            trackJobDone(seq, json);
        });
    }

    /** One page read (json null = failed: keep what was shown before); then the next job, or upload when all done. */
    void trackJobDone(int seq, String json) {
        if (seq != trackSeq || trackDoneSeq == seq) return;
        trackDoneSeq = seq;
        String who = trackJobs.get(trackJob)[0];
        if (json != null) {
            try {
                JSONArray lines = new JSONArray(json);
                if (who.isEmpty()) {
                    aprsPts = routeFrom(lines, "APRS position");
                    redrawRoute();
                    cyclePete = json;
                } else {
                    trackerPts.put(who, routeFrom(lines, who));
                    cycleTrackers.put(who, lines);
                    redrawTrackers();
                }
            } catch (Exception ignored) { }
        }
        trackJob++;
        if (trackJob < trackJobs.size()) { ui.post(this::loadTrackJob); return; }
        trackLoading = false;
        final String pete = cyclePete;
        final JSONObject trk = cycleTrackers;
        if (pete != null || trk.length() > 0) pool.execute(() -> uploadRoute(pete, trk));
    }

    /**
     * Sends the routes read from aprs.fi to the Find Pete relay, so the web app shows the same 24 h routes:
     * Pete's own (lines) and each GPS tracker's (trackers). Either may be left out when it couldn't be read.
     */
    static void uploadRoute(String linesJson, JSONObject trackers) {
        try {
            JSONObject o = new JSONObject();
            o.put("action", "route");
            if (linesJson != null) o.put("lines", new JSONArray(linesJson));
            if (trackers != null && trackers.length() > 0) o.put("trackers", trackers);
            postRelay(o);
        } catch (Exception ignored) {
            // best effort: the app works the same without it
        }
    }

    /** POSTs to the relay and returns its JSON reply (Apps Script answers the POST with a redirect to the reply). */
    static JSONObject postRelay(JSONObject body) throws Exception {
        byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
        HttpURLConnection c = (HttpURLConnection) new URL(RELAY).openConnection();
        String loc = null, resp = null;
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setInstanceFollowRedirects(false); // the relay acts on the POST itself; the redirect only fetches its reply
            c.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
            try (OutputStream out = c.getOutputStream()) { out.write(data); }
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) loc = c.getHeaderField("Location");
            else if (code == 200) try (InputStream in = c.getInputStream()) { resp = new String(readAll(in), StandardCharsets.UTF_8); }
            else throw new Exception("HTTP " + code);
        } finally {
            c.disconnect();
        }
        if (loc != null) resp = httpGet(loc, "application/json");
        if (resp == null) throw new Exception("no reply from the relay");
        return new JSONObject(resp);
    }

    /** A track dot that shows a small box with its source and date/time when tapped (like Pete's symbol). */
    Marker routePoint(GeoPoint gp, Drawable icon, String title, long timeMs) {
        Marker d = new Marker(map);
        d.setPosition(gp);
        if (icon != null) d.setIcon(icon);
        d.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
        d.setInfoWindowAnchor(Marker.ANCHOR_CENTER, 0f);
        d.setTitle(title);
        d.setSnippet(timeMs > 0 ? fmtTime(timeMs) + " \u00b7 " + ago(timeMs) : "time not known");
        d.setOnMarkerClickListener((m, mv) -> { // one box open at a time; tap the box to close it
            org.osmdroid.views.overlay.infowindow.InfoWindow.closeAllInfoWindowsOn(mv);
            m.showInfoWindow();
            return true;
        });
        return d;
    }

    /** One point of Pete's combined route (Garmin and APRS together). */
    static class RoutePt {
        final double lat, lon;
        final long t;
        final String src;
        RoutePt(double lat, double lon, long t, String src) { this.lat = lat; this.lon = lon; this.t = t; this.src = src; }
    }
    List<RoutePt> garminPts = new ArrayList<>(), aprsPts = new ArrayList<>();

    /** Garmin inReach points from the last 24 hours (go into the one combined route). */
    void drawGarminTrack(List<Fix> pts) {
        List<RoutePt> l = new ArrayList<>();
        for (Fix f : pts) l.add(new RoutePt(f.lat, f.lon, f.timeMs, "Garmin inReach position"));
        garminPts = l;
        redrawRoute();
    }

    /** Route points from the last 24 hours read from aprs.fi (src = tap box title, or the tracker's label). */
    List<RoutePt> routeFrom(JSONArray lines, String src) throws Exception {
        long cutoff = (System.currentTimeMillis() - DAY_MS) / 1000;
        List<RoutePt> l = new ArrayList<>();
        for (int i = 0; i < lines.length(); i++) {
            JSONArray line = lines.getJSONArray(i);
            for (int j = 0; j < line.length(); j++) {
                JSONArray p = line.getJSONArray(j);
                long t = p.optLong(2, 0);
                double lat = p.getDouble(0), lon = p.getDouble(1);
                if (t == 0) { // the station's own symbol has no time: use the matching recent APRS fix
                    for (Fix f : aprsAll) if (Math.abs(f.lat - lat) < 1e-4 && Math.abs(f.lon - lon) < 1e-4
                            && f.timeMs / 1000 >= cutoff) t = Math.max(t, f.timeMs / 1000);
                    if (t == 0) continue;
                } else if (t < cutoff) continue;
                l.add(new RoutePt(lat, lon, t * 1000L, src));
            }
        }
        return l;
    }

    /**
     * One route for both sources: every point from the last 24 hours in time order, joined by one line.
     * Each point is coloured by its own age; the line by the age of the latest known position.
     */
    void redrawRoute() {
        map.getOverlays().removeAll(trackOverlays);
        trackOverlays.clear();
        long cutoff = System.currentTimeMillis() - DAY_MS;
        List<RoutePt> all = new ArrayList<>();
        for (RoutePt p : garminPts) if (p.t >= cutoff) all.add(p);
        for (RoutePt p : aprsPts) if (p.t >= cutoff) all.add(p);
        java.util.Collections.sort(all, (x, y) -> Long.compare(x.t, y.t));
        List<RoutePt> pts = new ArrayList<>();
        for (RoutePt p : all) { // same place twice in a row: keep the later one
            RoutePt last = pts.isEmpty() ? null : pts.get(pts.size() - 1);
            if (last != null && Math.abs(last.lat - p.lat) < 1e-6 && Math.abs(last.lon - p.lon) < 1e-6) pts.set(pts.size() - 1, p);
            else pts.add(p);
        }
        if (!pts.isEmpty()) {
            if (pts.size() > 1) {
                List<GeoPoint> gps = new ArrayList<>();
                for (RoutePt p : pts) gps.add(new GeoPoint(p.lat, p.lon));
                Polyline pl = new Polyline(map);
                pl.setPoints(gps);
                pl.getOutlinePaint().setStrokeWidth(dp(3));
                pl.setInfoWindow(null);
                trackOverlays.add(pl);
                trackOverlays.add(new ArrowOverlay(pl)); // direction arrows, same colour as the line
            }
            for (RoutePt p : pts) {
                Marker d = routePoint(new GeoPoint(p.lat, p.lon), null, p.src, p.t);
                d.setRelatedObject(p.t);
                trackOverlays.add(d);
            }
            int insertAt = marker == null ? map.getOverlays().size() : Math.max(0, map.getOverlays().indexOf(marker));
            map.getOverlays().addAll(insertAt, trackOverlays);
        }
        recolourRoute();
        if (logMode) setLiveVisible(false);
        map.invalidate();
    }

    /** Re-applies the age colours (they change as time passes): points by own age, line by the latest position. */
    void recolourRoute() {
        long latest = best != null ? best.timeMs : 0;
        for (Overlay o : trackOverlays) {
            if (o instanceof Marker && ((Marker) o).getRelatedObject() instanceof Long) {
                long t = (Long) ((Marker) o).getRelatedObject();
                latest = Math.max(latest, t);
                ((Marker) o).setIcon(dotIcon(ageColourMs(t)));
            }
        }
        for (Overlay o : trackOverlays) {
            if (o instanceof Polyline) ((Polyline) o).getOutlinePaint().setColor(ageColourMs(latest));
        }
    }

    final java.util.Map<Integer, Drawable> dotIcons = new java.util.HashMap<>();
    Drawable dotIcon(int colour) {
        Drawable d = dotIcons.get(colour);
        if (d == null) {
            d = new android.graphics.drawable.BitmapDrawable(getResources(), routeDot(colour));
            dotIcons.put(colour, d);
        }
        return d;
    }

    Bitmap routeDot(int colour) {
        int size = dp(10);
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        c.drawCircle(size / 2f, size / 2f, size / 2f, p);
        p.setColor(colour);
        c.drawCircle(size / 2f, size / 2f, size / 2f - dp(2), p);
        return b;
    }

    /**
     * Direction arrows on a track line, worked out again every time the map is drawn, so they adapt to the zoom:
     * one arrowhead in the middle of a stretch of line, only if that stretch is at least 40 dp long on screen and
     * the arrow is at least 120 dp from the previous one. Same colour as the line (white edge).
     */
    class ArrowOverlay extends Overlay {
        final Polyline line;
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path arrow = new Path();
        final android.graphics.Point pa = new android.graphics.Point(), pb = new android.graphics.Point();

        ArrowOverlay(Polyline line) {
            this.line = line;
            edge.setColor(Color.WHITE);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(dp(1.5f));
            edge.setStrokeJoin(Paint.Join.ROUND);
            float r = dp(8);
            double back = Math.toRadians(140);
            arrow.moveTo(r, 0);
            arrow.lineTo((float) (0.9 * r * Math.cos(back)), (float) (0.9 * r * Math.sin(back)));
            arrow.lineTo(-0.3f * r, 0);
            arrow.lineTo((float) (0.9 * r * Math.cos(back)), (float) (-0.9 * r * Math.sin(back)));
            arrow.close();
        }

        @Override
        public void draw(Canvas c, MapView mv, boolean shadow) {
            if (shadow) return;
            List<GeoPoint> pts = line.getActualPoints();
            if (pts == null || pts.size() < 2) return;
            Projection pj = mv.getProjection();
            fill.setColor(line.getOutlinePaint().getColor());
            float minSeg = dp(40), spacing = dp(120);
            float lastX = Float.NaN, lastY = Float.NaN;
            pj.toPixels(pts.get(0), pa);
            for (int i = 1; i < pts.size(); i++) {
                pj.toPixels(pts.get(i), pb);
                float dx = pb.x - pa.x, dy = pb.y - pa.y;
                float len = (float) Math.hypot(dx, dy);
                float mx = (pa.x + pb.x) / 2f, my = (pa.y + pb.y) / 2f;
                if (len >= minSeg && (Float.isNaN(lastX) || Math.hypot(mx - lastX, my - lastY) >= spacing)) {
                    c.save();
                    c.translate(mx, my);
                    c.rotate((float) Math.toDegrees(Math.atan2(dy, dx)));
                    c.drawPath(arrow, edge);
                    c.drawPath(arrow, fill);
                    c.restore();
                    lastX = mx;
                    lastY = my;
                }
                pa.set(pb.x, pb.y);
            }
        }
    }

    // ------------------------------------------------------------------ GPS trackers M0PTN-1 .. -4

    /**
     * Every tracker heard in the last 24 h: its own symbol (number in a circle of the tracker's colour, name above it
     * once renamed) and its own 24 h route (line in the tracker's colour, points coloured by their own age).
     * Rebuilt only when something changed, so an open tap box stays open; otherwise the points are just recoloured.
     */
    void redrawTrackers() {
        if (map == null) return;
        long cutoff = System.currentTimeMillis() - DAY_MS;
        List<Fix> heard = new ArrayList<>();
        for (Fix f : aprsAll) if (isTracker(f.label) && f.timeMs >= cutoff) heard.add(f);
        java.util.Collections.sort(heard, (x, y) -> x.label.compareTo(y.label));
        java.util.Map<String, List<RoutePt>> routes = new java.util.HashMap<>();
        StringBuilder sig = new StringBuilder();
        for (Fix f : heard) {
            List<RoutePt> pts = new ArrayList<>();
            List<RoutePt> r = trackerPts.get(f.label);
            if (r != null) for (RoutePt p : r) if (p.t >= cutoff) pts.add(p);
            java.util.Collections.sort(pts, (x, y) -> Long.compare(x.t, y.t));
            List<RoutePt> clean = new ArrayList<>();
            for (RoutePt p : pts) {
                RoutePt last = clean.isEmpty() ? null : clean.get(clean.size() - 1);
                if (last != null && Math.abs(last.lat - p.lat) < 1e-6 && Math.abs(last.lon - p.lon) < 1e-6) clean.set(clean.size() - 1, p);
                else clean.add(p);
            }
            routes.put(f.label, clean);
            sig.append(f.label).append('|').append(trackerName(f.label)).append('|').append(f.lat).append(',')
                    .append(f.lon).append(',').append(f.timeMs).append(';');
            for (RoutePt p : clean) sig.append(p.lat).append(',').append(p.lon).append(',').append(p.t).append(';');
        }
        if (!sig.toString().equals(trackerSig)) {
            trackerSig = sig.toString();
            map.getOverlays().removeAll(trackerOverlays);
            trackerOverlays.clear();
            for (Fix f : heard) {
                int n = trackerNo(f.label), col = TRK_COL[n - 1];
                String name = trackerName(f.label);
                List<RoutePt> pts = routes.get(f.label);
                if (pts.size() > 1) {
                    List<GeoPoint> gps = new ArrayList<>();
                    for (RoutePt p : pts) gps.add(new GeoPoint(p.lat, p.lon));
                    Polyline pl = new Polyline(map);
                    pl.setPoints(gps);
                    pl.getOutlinePaint().setStrokeWidth(dp(3));
                    pl.getOutlinePaint().setColor(col);
                    pl.setInfoWindow(null);
                    trackerOverlays.add(pl);
                    trackerOverlays.add(new ArrowOverlay(pl));
                }
                for (RoutePt p : pts) {
                    Marker d = routePoint(new GeoPoint(p.lat, p.lon), null, name, p.t);
                    d.setRelatedObject(p.t);
                    trackerOverlays.add(d);
                }
                String named = trackerNames.containsKey(f.label) ? name : null;
                Marker m = routePoint(new GeoPoint(f.lat, f.lon), null, name, f.timeMs);
                Bitmap bm = trackerBitmap(n, named);
                m.setIcon(new android.graphics.drawable.BitmapDrawable(getResources(), bm));
                m.setAnchor(Marker.ANCHOR_CENTER, (bm.getHeight() - dp(52) * 4f / 128f) / bm.getHeight());
                m.setInfoWindowAnchor(Marker.ANCHOR_CENTER, named != null ? dp(24) / (float) bm.getHeight() : 0f);
                trackerOverlays.add(m);
            }
            if (!trackerOverlays.isEmpty()) {
                int insertAt = marker == null ? map.getOverlays().size() : Math.max(0, map.getOverlays().indexOf(marker));
                map.getOverlays().addAll(insertAt, trackerOverlays);
            }
        }
        for (Overlay o : trackerOverlays) {
            if (o instanceof Marker && ((Marker) o).getRelatedObject() instanceof Long)
                ((Marker) o).setIcon(dotIcon(ageColourMs((Long) ((Marker) o).getRelatedObject())));
        }
        if (logMode) setLiveVisible(false);
        map.invalidate();
    }

    /**
     * Tracker symbol: white round pin with the tracker's number, ring and number in the tracker's colour
     * (same shape and size as Pete's symbols, 128 x 150 artwork at 52 dp wide). name != null: written above it.
     */
    Bitmap trackerBitmap(int n, String name) {
        float w = dp(52), s = w / 128f, symH = 150 * s;
        int col = TRK_COL[n - 1], txt = TRK_TXT[n - 1];
        Paint lp = null;
        float lw = 0, lh = 0, gap = dp(2);
        if (name != null) {
            lp = new Paint(Paint.ANTI_ALIAS_FLAG);
            lp.setTextSize(sp(12));
            lp.setTypeface(Typeface.DEFAULT_BOLD);
            lw = lp.measureText(name) + dp(14);
            lh = dp(20);
        }
        int W = (int) Math.ceil(Math.max(w, lw) + 2), H = (int) Math.ceil(symH + (name != null ? lh + gap : 0));
        Bitmap bm = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bm);
        if (name != null) { // name label: white rounded box with a border in the tracker's colour
            RectF r = new RectF((W - lw) / 2f, dp(1), (W + lw) / 2f, lh - dp(1));
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(Color.WHITE);
            c.drawRoundRect(r, dp(6), dp(6), bg);
            bg.setStyle(Paint.Style.STROKE);
            bg.setStrokeWidth(dp(1.5f));
            bg.setColor(col);
            c.drawRoundRect(r, dp(6), dp(6), bg);
            lp.setColor(txt);
            lp.setTextAlign(Paint.Align.CENTER);
            Paint.FontMetrics fm = lp.getFontMetrics();
            c.drawText(name, W / 2f, r.centerY() - (fm.ascent + fm.descent) / 2f, lp);
        }
        c.translate((W - w) / 2f, H - symH);
        c.scale(s, s);
        Path circle = new Path();
        circle.addCircle(64, 64, 60, Path.Direction.CW);
        Path tip = new Path();
        tip.moveTo(50, 120);
        tip.lineTo(64, 146);
        tip.lineTo(78, 120);
        tip.close();
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(Color.WHITE);
        c.drawPath(tip, fill);
        c.drawPath(circle, fill);
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(5);
        ring.setStrokeJoin(Paint.Join.ROUND);
        ring.setColor(col);
        c.save();
        c.clipOutPath(circle);
        c.drawPath(tip, ring);
        c.restore();
        c.drawPath(circle, ring);
        Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
        num.setColor(txt);
        num.setTypeface(Typeface.DEFAULT_BOLD);
        num.setTextSize(76);
        num.setTextAlign(Paint.Align.CENTER);
        c.drawText(String.valueOf(n), 64, 91, num); // just the number (no dash) - Pete 6 Dec 13:48
        return bm;
    }

    /** Tracker names from the relay (null = couldn't read them: keep the ones shown). */
    void setTrackerNames(JSONObject names) {
        if (names == null) return;
        trackerNames.clear();
        java.util.Iterator<String> it = names.keys();
        while (it.hasNext()) {
            String k = it.next(), v = names.optString(k, "").trim();
            if (isTracker(k) && !v.isEmpty()) trackerNames.put(k, v);
        }
        redrawTrackers();
    }

    // ------------------------------------------------------------------ Log (app only)

    /** "Log": pick whose positions (Pete or a GPS tracker), a period (year / month / week / day) and a date. */
    void showLogPicker() {
        if (RELAY_KEY == null || RELAY_KEY.isEmpty()) {
            Toast.makeText(this, "The log isn't set up in this build.", Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        box.addView(infoHeading("Whose positions"));
        RadioGroup whoGroup = new RadioGroup(this);
        String[] whoIds = {"Pete", CALLSIGN + "-1", CALLSIGN + "-2", CALLSIGN + "-3", CALLSIGN + "-4"};
        for (int i = 0; i < whoIds.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(whoIds[i]);
            rb.setTextColor(TX);
            rb.setText(i == 0 ? "Pete (Garmin + APRS)"
                    : whoIds[i] + " \u2013 GPS tracker" + (trackerNames.containsKey(whoIds[i]) ? " (" + trackerNames.get(whoIds[i]) + ")" : ""));
            whoGroup.addView(rb);
            if (whoIds[i].equals(logWho)) rb.setChecked(true);
        }
        box.addView(whoGroup);
        TextView h2 = infoHeading("Period");
        h2.setPadding(0, dp(12), 0, 0);
        box.addView(h2);
        RadioGroup perGroup = new RadioGroup(this);
        perGroup.setOrientation(RadioGroup.HORIZONTAL);
        String[] pers = {"Year", "Month", "Week", "Day"};
        for (int i = 0; i < 4; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(i);
            rb.setTextColor(TX);
            rb.setText(pers[i]);
            perGroup.addView(rb);
            if (i == logPeriod) rb.setChecked(true);
        }
        box.addView(perGroup);
        TextView h3 = infoHeading("Date");
        h3.setPadding(0, dp(12), 0, 0);
        box.addView(h3);
        Calendar pick = (Calendar) logDay.clone();
        Button dateBtn = button(new SimpleDateFormat("EEE d MMM yyyy", Locale.UK).format(pick.getTime()), false);
        dateBtn.setOnClickListener(v -> new DatePickerDialog(this, (dp, y, m, d) -> {
            pick.set(y, m, d);
            dateBtn.setText(new SimpleDateFormat("EEE d MMM yyyy", Locale.UK).format(pick.getTime()));
        }, pick.get(Calendar.YEAR), pick.get(Calendar.MONTH), pick.get(Calendar.DAY_OF_MONTH)).show());
        box.addView(dateBtn, lp(-2, -2, 4));
        TextView note = text(12, MUT, false);
        note.setText("The whole year, month, week (Monday to Sunday) or day that contains this date.");
        note.setPadding(0, dp(4), 0, 0);
        box.addView(note);
        TextView status = text(13, MUT, false);
        status.setPadding(0, dp(8), 0, 0);
        box.addView(status);
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Log")
                .setView(sv)
                .setPositiveButton("Show", null)
                .setNegativeButton("Cancel", null)
                .create();
        dlg.setOnShowListener(di -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            View w = whoGroup.findViewById(whoGroup.getCheckedRadioButtonId());
            View pr = perGroup.findViewById(perGroup.getCheckedRadioButtonId());
            if (w == null || pr == null) { status.setText("Pick whose positions and a period."); return; }
            logWho = (String) w.getTag();
            logPeriod = (Integer) pr.getTag();
            logDay.setTimeInMillis(pick.getTimeInMillis());
            loadLog(status, dlg);
        }));
        dlg.show();
    }

    /** Start (inclusive) and end (exclusive) of the chosen period, plus its label, in the phone's time zone. */
    Object[] logRange() {
        Calendar a = (Calendar) logDay.clone();
        a.set(Calendar.HOUR_OF_DAY, 0);
        a.set(Calendar.MINUTE, 0);
        a.set(Calendar.SECOND, 0);
        a.set(Calendar.MILLISECOND, 0);
        String label;
        if (logPeriod == 0) a.set(Calendar.DAY_OF_YEAR, 1);
        else if (logPeriod == 1) a.set(Calendar.DAY_OF_MONTH, 1);
        else if (logPeriod == 2) { // back to Monday
            int back = (a.get(Calendar.DAY_OF_WEEK) + 5) % 7;
            a.add(Calendar.DAY_OF_MONTH, -back);
        }
        Calendar b = (Calendar) a.clone();
        if (logPeriod == 0) { b.add(Calendar.YEAR, 1); label = new SimpleDateFormat("yyyy", Locale.UK).format(a.getTime()); }
        else if (logPeriod == 1) { b.add(Calendar.MONTH, 1); label = new SimpleDateFormat("MMMM yyyy", Locale.UK).format(a.getTime()); }
        else if (logPeriod == 2) { b.add(Calendar.DAY_OF_MONTH, 7); label = "Week of " + new SimpleDateFormat("EEE d MMM yyyy", Locale.UK).format(a.getTime()); }
        else { b.add(Calendar.DAY_OF_MONTH, 1); label = new SimpleDateFormat("EEE d MMM yyyy", Locale.UK).format(a.getTime()); }
        return new Object[]{a.getTimeInMillis(), b.getTimeInMillis(), label};
    }

    void loadLog(TextView status, AlertDialog dlg) {
        Object[] r = logRange();
        final long from = (Long) r[0], to = (Long) r[1];
        final String label = (String) r[2], who = logWho;
        status.setTextColor(MUT);
        status.setText("Loading\u2026");
        pool.execute(() -> {
            String err = null;
            JSONArray pts = null;
            try {
                JSONObject req = new JSONObject();
                req.put("action", "log");
                req.put("key", RELAY_KEY);
                req.put("who", who);
                req.put("from", from);
                req.put("to", to);
                JSONObject o = postRelay(req);
                if (!o.optBoolean("ok", false)) throw new Exception(o.optString("error", "couldn't read the log"));
                pts = o.optJSONArray("points");
                if (pts == null) pts = new JSONArray();
            } catch (Exception e) { err = shortErr(e); }
            final String fe = err;
            final JSONArray fp = pts;
            ui.post(() -> {
                if (fe != null) { status.setTextColor(BAD); status.setText("Couldn't load the log \u2013 " + fe); return; }
                if (fp.length() == 0) { status.setTextColor(MUT); status.setText("Nothing logged for " + label + "."); return; }
                dlg.dismiss();
                showLog(fp, who, label);
            });
        });
    }

    /** Draws a logged period on the map (live positions hidden until the log bar is tapped). */
    void showLog(JSONArray pts, String who, String label) {
        clearLogOverlays();
        boolean pete = "Pete".equals(who);
        int col = pete ? ACC : TRK_COL[trackerNo(who) - 1];
        String whoText = pete ? "Pete" : trackerName(who);
        List<GeoPoint> gps = new ArrayList<>();
        for (int i = 0; i < pts.length(); i++) {
            JSONArray p = pts.optJSONArray(i);
            if (p != null) gps.add(new GeoPoint(p.optDouble(0), p.optDouble(1)));
        }
        if (gps.isEmpty()) return;
        if (gps.size() > 1) {
            Polyline pl = new Polyline(map);
            pl.setPoints(gps);
            pl.getOutlinePaint().setStrokeWidth(dp(3));
            pl.getOutlinePaint().setColor(col);
            pl.setInfoWindow(null);
            logOverlays.add(pl);
            logOverlays.add(new ArrowOverlay(pl));
        }
        boolean dots = gps.size() <= 1500; // a whole year can be thousands of points: line and arrows only
        if (dots) {
            Drawable icon = dotIcon(col);
            for (int i = 0; i < pts.length(); i++) {
                JSONArray p = pts.optJSONArray(i);
                if (p == null) continue;
                long t = p.optLong(2);
                String src = p.optString(3, ""), st = p.optString(4, "");
                String title = pete ? ("Garmin".equals(src) ? "Garmin inReach" : "APRS" + (st.isEmpty() ? "" : " " + st)) : whoText;
                Marker m = routePoint(new GeoPoint(p.optDouble(0), p.optDouble(1)), icon, title, t);
                m.setSnippet(fmtTime(t));
                logOverlays.add(m);
            }
        }
        logMode = true;
        setLiveVisible(false);
        map.getOverlays().addAll(logOverlays);
        tvLogBar.setText("LOG \u00b7 " + whoText + " \u00b7 " + label + " \u00b7 " + gps.size() + " position"
                + (gps.size() == 1 ? "" : "s") + (dots ? "" : " (line only)") + "      \u2715 Close");
        tvLogBar.setVisibility(View.VISIBLE);
        showTab(0);
        final List<GeoPoint> fit = gps;
        map.post(() -> {
            if (fit.size() == 1) { map.getController().setZoom(15.0); map.getController().setCenter(fit.get(0)); }
            else map.zoomToBoundingBox(org.osmdroid.util.BoundingBox.fromGeoPointsSafe(fit), true, dp(48));
        });
        map.invalidate();
    }

    void clearLogOverlays() {
        org.osmdroid.views.overlay.infowindow.InfoWindow.closeAllInfoWindowsOn(map);
        map.getOverlays().removeAll(logOverlays);
        logOverlays.clear();
    }

    /** Back to live: log removed, Pete's and the trackers' live positions shown again. */
    void closeLog() {
        clearLogOverlays();
        logMode = false;
        tvLogBar.setVisibility(View.GONE);
        setLiveVisible(true);
        if (best != null) map.getController().animateTo(new GeoPoint(best.lat, best.lon));
        map.invalidate();
    }

    /** Shows or hides the live route, trackers and Pete's symbol (home and the phone's own position stay). */
    void setLiveVisible(boolean v) {
        for (Overlay o : trackOverlays) o.setEnabled(v);
        for (Overlay o : trackerOverlays) o.setEnabled(v);
        if (marker != null) marker.setEnabled(v);
        if (!v) org.osmdroid.views.overlay.infowindow.InfoWindow.closeAllInfoWindowsOn(map);
    }

    // ------------------------------------------------------------------ Message Pete (Garmin MapShare)

    /** True when no Garmin position has been seen in the last 24 hours (or none at all). */
    boolean garminStale() {
        return garmin == null || System.currentTimeMillis() - garmin.timeMs > DAY_MS;
    }

    void updateWarning() {
        if (tvWarn == null) return;
        // Only warn once the Garmin feed has actually been checked.
        tvWarn.setVisibility(lastRefreshMs > 0 && garminStale() ? View.VISIBLE : View.GONE);
    }

    void sendFromTab() {
        if (sending) return;
        String f = etFrom.getText().toString().trim();
        String m = etMsg.getText().toString().trim();
        if (m.isEmpty()) { etMsg.setError("Type a message"); return; }
        if (!f.isEmpty() && !(f.contains("@") || f.matches("\\+[0-9 ]{8,}"))) {
            etFrom.setError("Mobile starting + and country code, or an email");
            return;
        }
        sending = true;
        btnSend.setEnabled(false);
        btnSend.setText("Sending…");
        tvMsgResult.setVisibility(View.GONE);
        pool.execute(() -> {
            String err = null;
            try { sendGarminMessage(f, m); } catch (Exception e) { err = shortErr(e); }
            final String fe = err;
            ui.post(() -> {
                sending = false;
                btnSend.setEnabled(true);
                btnSend.setText("Send to Pete's inReach");
                tvMsgResult.setVisibility(View.VISIBLE);
                if (fe == null) {
                    tvMsgResult.setTextColor(GOOD);
                    tvMsgResult.setText("✓ Sent at " + new SimpleDateFormat("HH:mm", Locale.UK).format(new Date())
                            + ". Pete gets it when his inReach next checks for messages.");
                    etMsg.setText("");
                } else {
                    tvMsgResult.setTextColor(BAD);
                    tvMsgResult.setText("Not sent – Garmin didn't accept the message: " + fe);
                }
            });
        });
    }

    /** Same request as the "Send Message" form on Pete's MapShare page. Throws if Garmin reports a problem. */
    static void sendGarminMessage(String from, String text) throws Exception {
        // Open the MapShare page first, like a browser would: picks up session cookies and any anti-forgery token.
        String page = httpGet(MAPSHARE_PAGE, "text/html");
        String token = null;
        java.util.regex.Matcher tm = java.util.regex.Pattern
                .compile("name=\"__RequestVerificationToken\"[^>]*value=\"([^\"]+)\"").matcher(page);
        if (tm.find()) token = tm.group(1);

        StringBuilder body = new StringBuilder();
        body.append("deviceIds=").append(URLEncoder.encode(GARMIN_DEVICE_ID, "UTF-8"));
        body.append("&messageText=").append(URLEncoder.encode(text, "UTF-8"));
        body.append("&fromAddr=").append(URLEncoder.encode(from.isEmpty() ? "none" : from, "UTF-8"));
        if (token != null) body.append("&__RequestVerificationToken=").append(URLEncoder.encode(token, "UTF-8"));
        byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);

        HttpURLConnection c = (HttpURLConnection) new URL(MAPSHARE_SEND).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("User-Agent", "FindPete/" + BuildConfig.VERSION_NAME + " (+https://github.com/" + REPO + ")");
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        c.setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01");
        c.setRequestProperty("X-Requested-With", "XMLHttpRequest");
        c.setRequestProperty("Origin", "https://share.garmin.com");
        c.setRequestProperty("Referer", MAPSHARE_PAGE);
        try {
            try (OutputStream out = c.getOutputStream()) { out.write(data); }
            int code = c.getResponseCode();
            InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
            String resp = in == null ? "" : new String(readAll(in), StandardCharsets.UTF_8);
            if (code != 200) throw new Exception("HTTP " + code);
            JSONObject r;
            try { r = new JSONObject(resp); } catch (Exception e) { throw new Exception("unexpected reply from Garmin"); }
            // The MapShare page treats it as failed only when success is false AND an error is given.
            if (!r.optBoolean("success", false) && !r.isNull("error") && r.has("error")) {
                throw new Exception(r.optString("error"));
            }
        } finally {
            c.disconnect();
        }
    }

    SpannableString underline(String s) {
        SpannableString ss = new SpannableString(s);
        ss.setSpan(new UnderlineSpan(), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ss;
    }

    void open(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ignored) { }
    }

    /** "Info": every symbol the map can show, and the GPS trackers' names (can be changed here). */
    void showInfo() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        box.addView(infoHeading("Pete's stations and sources"));
        // All with the green ring (on the map the ring takes the age colour)
        box.addView(infoRow(markerIcon(R.drawable.marker_gps, GOOD), "Garmin inReach", "GPSMAP 66i"));
        box.addView(infoRow(markerIcon(R.drawable.marker_ftx1, GOOD), CALLSIGN, "Yaesu FTX-1 (Static Mobile)"));
        box.addView(infoRow(markerIcon(R.drawable.marker_radio, GOOD), CALLSIGN + "-7", "Handheld (Pedestrian Portable)"));
        box.addView(infoRow(markerIcon(R.drawable.marker_truck, GOOD), CALLSIGN + "-9", "Ford Ranger (Mobile)"));
        box.addView(infoRow(markerIcon(R.drawable.marker_pin, GOOD), "Other " + CALLSIGN + " suffixes", "APRS"));
        TextView h2 = infoHeading("GPS trackers");
        h2.setPadding(0, dp(16), 0, 0);
        box.addView(h2);
        TextView note = text(13, MUT, false);
        note.setText("Shown separately from Pete. Names appear on the map and in the web app (up to "
                + NAME_MAX + " characters). Clear sets it back to the number.");
        note.setPadding(0, dp(2), 0, dp(4));
        box.addView(note);
        boolean canEdit = RELAY_KEY != null && !RELAY_KEY.isEmpty();
        TextView status = text(13, MUT, false);
        EditText[] fields = new EditText[4];
        for (int i = 0; i < 4; i++) {
            final String label = CALLSIGN + "-" + (i + 1);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(6), 0, 0);
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(trackerBitmap(i + 1, null));
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            row.addView(iv, new LinearLayout.LayoutParams(dp(30), dp(36)));
            TextView call = text(14, TX, true);
            call.setText(label);
            call.setPadding(dp(8), 0, dp(8), 0);
            row.addView(call);
            EditText et = field(String.valueOf(i + 1), false);
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            et.setFilters(new android.text.InputFilter[]{ new android.text.InputFilter.LengthFilter(NAME_MAX) });
            et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            et.setPadding(dp(10), dp(7), dp(10), dp(7));
            String cur = trackerNames.get(label);
            et.setText(cur != null ? cur : "");
            et.setEnabled(canEdit);
            row.addView(et, new LinearLayout.LayoutParams(0, -2, 1f));
            Button clear = button("Clear", false);
            clear.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            clear.setPadding(dp(10), dp(7), dp(10), dp(7));
            clear.setEnabled(canEdit);
            clear.setOnClickListener(v -> {
                et.setText("");
                try { saveNames(new JSONObject().put(label, ""), status, null); } catch (Exception ignored) { }
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.leftMargin = dp(6);
            row.addView(clear, cp);
            fields[i] = et;
            box.addView(row);
        }
        if (!canEdit) status.setText("Changing names isn't set up in this build.");
        status.setPadding(0, dp(8), 0, 0);
        box.addView(status);
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Info")
                .setView(sv)
                .setNegativeButton("Back", null);
        if (canEdit) b.setPositiveButton("Save names", null);
        AlertDialog dlg = b.create();
        dlg.setOnShowListener(di -> {
            Button save = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
            if (save == null) return;
            save.setOnClickListener(v -> { // stays open until the relay has saved them
                JSONObject changed = new JSONObject();
                try {
                    for (int i = 0; i < 4; i++) {
                        String label = CALLSIGN + "-" + (i + 1), now = fields[i].getText().toString().trim();
                        String cur = trackerNames.get(label);
                        if (!now.equals(cur != null ? cur : "")) changed.put(label, now);
                    }
                } catch (Exception ignored) { }
                if (changed.length() == 0) { dlg.dismiss(); return; }
                saveNames(changed, status, dlg::dismiss);
            });
        });
        dlg.show();
    }

    TextView infoHeading(String s) {
        TextView t = text(13, ACC, true);
        t.setText(s.toUpperCase(Locale.UK));
        t.setLetterSpacing(0.05f);
        return t;
    }

    View infoRow(Drawable icon, String name, String what) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, 0);
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(icon);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        row.addView(iv, new LinearLayout.LayoutParams(dp(30), dp(36)));
        TextView t = text(14, TX, false);
        t.setText(name + " \u2013 " + what);
        t.setPadding(dp(10), 0, 0, 0);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    /** Saves tracker names on the relay (with this app's key); then everyone sees them. */
    void saveNames(JSONObject names, TextView status, Runnable onSaved) {
        status.setTextColor(MUT);
        status.setText("Saving\u2026");
        pool.execute(() -> {
            String err = null;
            JSONObject saved = null;
            try {
                JSONObject req = new JSONObject();
                req.put("action", "names");
                req.put("key", RELAY_KEY);
                req.put("names", names);
                JSONObject r = postRelay(req);
                if (!r.optBoolean("ok", false)) throw new Exception(r.optString("error", "not saved"));
                saved = r.optJSONObject("names");
                if (saved == null) saved = new JSONObject();
            } catch (Exception e) { err = shortErr(e); }
            final String fe = err;
            final JSONObject fs = saved;
            ui.post(() -> {
                if (fe != null) {
                    status.setTextColor(BAD);
                    status.setText("Not saved \u2013 " + fe);
                    return;
                }
                setTrackerNames(fs);
                status.setTextColor(GOOD);
                status.setText("\u2713 Saved");
                if (onSaved != null) {
                    Toast.makeText(this, "Tracker names saved", Toast.LENGTH_SHORT).show();
                    onSaved.run();
                }
            });
        });
    }

    void showHistory() {
        String body;
        try (InputStream in = getAssets().open("version_history.txt")) {
            body = new String(readAll(in), StandardCharsets.UTF_8);
        } catch (Exception e) {
            body = "Version history unavailable.";
        }
        TextView t = text(14, TX, false);
        t.setText(body);
        t.setPadding(dp(20), dp(12), dp(20), dp(12));
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Version History")
                // checks GitHub, then downloads and installs inside the app
                .setNeutralButton("Update", (d, w) -> checkForUpdate(true))
                .setView(sv)
                .setPositiveButton("Back", null)
                .show();
    }

    // ------------------------------------------------------------------ Fetching

    void refresh() {
        if (loading) return;
        loading = true;
        btnRefresh.setEnabled(false);
        tvStatus.setText("Checking Garmin and APRS…");
        pool.execute(() -> {
            Fix g = null, a = null;
            String ge = null, ae = null;
            List<Fix> all = new ArrayList<>();
            List<Fix> gTrack = new ArrayList<>();
            try { g = fetchGarmin(gTrack); } catch (Exception e) { ge = shortErr(e); }
            try { a = fetchAprs(all); } catch (Exception e) { ae = shortErr(e); }
            JSONObject nm = null;
            try { nm = new JSONObject(httpGet(RELAY + "?a=names", "application/json")).optJSONObject("names"); }
            catch (Exception ignored) { } // keep the names already shown
            final JSONObject fnm = nm;
            final Fix fg = g, fa = a;
            final String fge = ge, fae = ae;
            ui.post(() -> {
                // Keep the previous fix if a source fails this time.
                if (fg != null || fge == null) { garmin = fg; drawGarminTrack(gTrack); }
                garminErr = fge;
                if (fa != null || fae == null) { aprs = fa; aprsAll = all; }
                setTrackerNames(fnm);
                aprsErr = fae;
                loading = false;
                lastRefreshMs = System.currentTimeMillis();
                btnRefresh.setEnabled(true);
                showResult();
                maybeLoadTrack();
            });
        });
    }

    static String shortErr(Exception e) {
        String m = e.getMessage();
        if (m == null || m.isEmpty()) m = e.getClass().getSimpleName();
        return m.length() > 80 ? m.substring(0, 80) : m;
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        return bo.toByteArray();
    }

    static String httpGet(String url, String accept) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "FindPete/" + BuildConfig.VERSION_NAME + " (+https://github.com/" + REPO + ")");
        if (accept != null) c.setRequestProperty("Accept", accept);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                return new String(readAll(in), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    /** Latest Garmin fix; every point from the last 24 hours goes into track (oldest first). */
    static Fix fetchGarmin(List<Fix> track) throws Exception {
        java.text.SimpleDateFormat iso = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'z'", Locale.UK);
        iso.setTimeZone(TimeZone.getTimeZone("UTC"));
        String d1 = iso.format(new Date(System.currentTimeMillis() - DAY_MS));
        List<Fix> day = parseGarmin(httpGet(GARMIN_FEED + "?d1=" + d1, "application/vnd.google-earth.kml+xml, */*"));
        java.util.Collections.sort(day, (x, y) -> Long.compare(x.timeMs, y.timeMs));
        track.addAll(day);
        if (!day.isEmpty()) return day.get(day.size() - 1);
        // Nothing in the last 24 hours: the plain feed still gives the latest point however old it is.
        Fix best = null;
        for (Fix f : parseGarmin(httpGet(GARMIN_FEED, "application/vnd.google-earth.kml+xml, */*")))
            if (best == null || f.timeMs > best.timeMs) best = f;
        if (best == null) throw new Exception("no points in feed");
        return best;
    }

    static List<Fix> parseGarmin(String kml) throws Exception {
        List<Fix> out = new ArrayList<>();
        // Garmin's feed starts with a UTF-8 byte order mark; the XML parser rejects anything before <?xml.
        int start = 0;
        while (start < kml.length() && (kml.charAt(start) == '\uFEFF' || Character.isWhitespace(kml.charAt(start)))) start++;
        kml = kml.substring(start);
        XmlPullParserFactory f = XmlPullParserFactory.newInstance();
        f.setNamespaceAware(false);
        XmlPullParser p = f.newPullParser();
        p.setInput(new StringReader(kml));

        boolean inPlacemark = false;
        String when = null, coords = null, dataName = null, device = null, text = null, tag = null;
        for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
            if (ev == XmlPullParser.START_TAG) {
                tag = p.getName();
                if ("Placemark".equals(tag)) {
                    inPlacemark = true;
                    when = coords = device = text = null;
                } else if ("Data".equals(tag)) {
                    dataName = p.getAttributeValue(null, "name");
                }
            } else if (ev == XmlPullParser.TEXT && inPlacemark && tag != null) {
                String v = p.getText().trim();
                if (v.isEmpty()) continue;
                if ("when".equals(tag)) when = v;
                else if ("coordinates".equals(tag) && coords == null) coords = v;
                else if ("value".equals(tag) && dataName != null) {
                    if ("Device Type".equals(dataName)) device = v;
                    else if ("Text".equals(dataName)) text = v;
                }
            } else if (ev == XmlPullParser.END_TAG) {
                if ("Placemark".equals(p.getName())) {
                    inPlacemark = false;
                    // Only points with a timestamp (the track-log line has none).
                    if (when != null && coords != null) {
                        String[] c = coords.trim().split("\\s+")[0].split(",");
                        Fix fx = new Fix();
                        fx.source = "Garmin inReach";
                        fx.lon = Double.parseDouble(c[0]);
                        fx.lat = Double.parseDouble(c[1]);
                        fx.timeMs = parseIsoUtc(when);
                        fx.label = device != null ? device : "MapShare";
                        fx.extra = text;
                        out.add(fx);
                    }
                } else if ("Data".equals(p.getName())) {
                    dataName = null;
                }
                tag = null;
            }
        }
        return out;
    }

    static long parseIsoUtc(String s) throws Exception {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.parse(s.length() >= 19 ? s.substring(0, 19) : s).getTime();
    }

    /**
     * Newest aprs.fi position of Pete (M0PTN and M0PTN-5 … -15; the API has no wildcard search).
     * all gets every station found, GPS trackers M0PTN-1 … -4 included (they are never Pete's position).
     */
    static Fix fetchAprs(List<Fix> all) throws Exception {
        if (APRS_KEY == null || APRS_KEY.isEmpty()) throw new Exception("no aprs.fi API key in this build");
        StringBuilder names = new StringBuilder(CALLSIGN);
        for (int i = 1; i <= 15; i++) names.append(',').append(CALLSIGN).append('-').append(i);
        String url = "https://api.aprs.fi/api/get?name=" + names + "&what=loc&apikey=" + APRS_KEY + "&format=json";
        JSONObject o = new JSONObject(httpGet(url, "application/json"));
        if (!"ok".equals(o.optString("result"))) {
            throw new Exception("aprs.fi: " + o.optString("description", o.optString("result")));
        }
        JSONArray es = o.optJSONArray("entries");
        Fix best = null;
        if (es != null) {
            for (int i = 0; i < es.length(); i++) {
                JSONObject e = es.getJSONObject(i);
                if (!e.has("lat") || !e.has("lng")) continue;
                // lasttime = last time the station reported at this position; fall back to time.
                long t = e.optLong("lasttime", e.optLong("time", 0)) * 1000L;
                Fix fx = new Fix();
                fx.source = "APRS";
                fx.label = e.optString("name", CALLSIGN);
                fx.lat = Double.parseDouble(e.getString("lat"));
                fx.lon = Double.parseDouble(e.getString("lng"));
                fx.timeMs = t;
                String cm = e.optString("comment", "");
                fx.extra = cm.isEmpty() ? null : cm;
                all.add(fx);
                if (isTracker(fx.label)) continue;
                if (best == null || fx.timeMs > best.timeMs) best = fx;
            }
        }
        return best; // null = no positions found (not an error)
    }

    // ------------------------------------------------------------------ Showing

    static String fmtTime(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("EEE d MMM yyyy, HH:mm z", Locale.UK);
        f.setTimeZone(TimeZone.getDefault());
        return f.format(new Date(ms));
    }

    static String ago(long ms) {
        long s = Math.max(0, (System.currentTimeMillis() - ms) / 1000);
        if (s < 90) return "just now";
        long m = s / 60;
        if (m < 90) return m + " min ago";
        long h = m / 60;
        if (h < 48) return h + " hours ago";
        long d = h / 24;
        return d + " days ago";
    }

    String describe(String name, Fix f, String err) {
        if (f != null) {
            String s = name + ": " + fmtTime(f.timeMs) + " (" + ago(f.timeMs) + ")";
            if (err != null) s += " – latest check failed: " + err;
            return s;
        }
        if (err != null) return name + ": couldn't check – " + err;
        return name + ": no position found";
    }

    /** Green = within 2 h, amber = 2-24 h, red = older than 24 h or the latest check failed / nothing found. */
    int ageColour(Fix f, String err) {
        if (f == null || err != null) return BAD;
        return ageColourMs(f.timeMs);
    }

    /** Colour by age: green under 2 hours, orange 2-12 hours, red over 12 hours. */
    int ageColourMs(long timeMs) {
        long age = System.currentTimeMillis() - timeMs;
        if (age <= TWO_HOURS_MS) return GOOD;
        if (age <= TWELVE_HOURS_MS) return AGE_MID;
        return BAD;
    }

    int markerFor(Fix f) {
        if (!"APRS".equals(f.source)) return R.drawable.marker_gps;   // Garmin inReach GPSMAP 66i
        if (f.label.endsWith("-7")) return R.drawable.marker_radio;    // AnyTone handheld
        if (f.label.endsWith("-9")) return R.drawable.marker_truck;    // Pete's Ford Ranger
        if (f.label.equals(CALLSIGN)) return R.drawable.marker_ftx1;   // M0PTN (-0): Yaesu FTX-1
        return R.drawable.marker_pin;
    }

    void showResult() {
        if (tvGarminRow == null) return;
        Fix b = garmin;
        if (aprs != null && (b == null || aprs.timeMs > b.timeMs)) b = aprs;
        best = b;

        tvGarminRow.setText(describe("Garmin", garmin, garminErr));
        tvAprsRow.setText(describe("APRS (" + CALLSIGN + ", -5\u2026-15)", aprs, aprsErr));
        redrawTrackers();
        if (lastRefreshMs > 0) {
            setDot(dotGarmin, ageColour(garmin, garminErr));
            setDot(dotAprs, ageColour(aprs, aprsErr));
            tvStatus.setText("Checked " + ago(lastRefreshMs) + " \u00b7 auto every minute");
        }
        updateWarning();

        if (b == null) {
            if (lastRefreshMs > 0) {
                tvHeadline.setText("No location found");
                tvHeadline.setTextColor(BAD);
                tvWhen.setText("");
            }
            updateDistance();
            return;
        }
        boolean isGarmin = !"APRS".equals(b.source);
        String who = isGarmin ? b.source : "APRS " + b.label;
        // Tappable: Garmin opens Pete's MapShare page, APRS opens aprs.fi with every M0PTN station's 24 h track
        tvHeadline.setText("Last seen via " + who + " \u2197");
        // Red when Pete's latest position is more than 24 hours old (distance stays orange)
        int txt = System.currentTimeMillis() - b.timeMs > DAY_MS ? BAD : TX;
        tvHeadline.setTextColor(txt);
        tvWhen.setTextColor(txt);
        tvWhen.setText(fmtTime(b.timeMs) + "  \u00b7  " + ago(b.timeMs)
                + String.format(Locale.UK, "\n%.5f, %.5f", b.lat, b.lon));

        GeoPoint gp = new GeoPoint(b.lat, b.lon);
        if (marker == null) {
            marker = new Marker(map);
            map.getOverlays().add(marker);
        }
        int res = markerFor(b);
        int ring = ageColourMs(b.timeMs); // ring round Pete's symbol: green / orange / red by age
        if (res != markerRes || ring != markerRing) {
            marker.setIcon(markerIcon(res, ring));
            // pin tip: radio marker is taller (long antenna), others 146/150
            marker.setAnchor(Marker.ANCHOR_CENTER, res == R.drawable.marker_radio ? 192f / 196f : 146f / 150f);
            markerRes = res;
            markerRing = ring;
        }
        marker.setPosition(gp);
        marker.setTitle("Pete \u2013 " + who);
        marker.setSnippet(fmtTime(b.timeMs) + (b.extra != null ? "<br>" + b.extra : ""));
        if (!centredOnce) {
            map.getController().setZoom(14.0);
            centredOnce = true;
        }
        if (!logMode) map.getController().animateTo(gp); // don't move the map away from a log being looked at
        else marker.setEnabled(false);
        recolourRoute();
        map.invalidate();
        updateDistance();
    }

    /** Pete's symbol with its ring (and pin point) redrawn in the age colour. */
    Drawable markerIcon(int res, int colour) {
        Drawable d = getDrawable(res);
        int w = d.getIntrinsicWidth(), h = d.getIntrinsicHeight();
        Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bm);
        d.setBounds(0, 0, w, h);
        d.draw(c);
        float s = w / 128f, oy = res == R.drawable.marker_radio ? 46f : 0f; // radio artwork sits 46 lower (long antenna)
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5 * s);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(colour);
        Path circle = new Path();
        circle.addCircle(64 * s, (64 + oy) * s, 60 * s, Path.Direction.CW);
        Path tip = new Path();
        tip.moveTo(50 * s, (120 + oy) * s);
        tip.lineTo(64 * s, (146 + oy) * s);
        tip.lineTo(78 * s, (120 + oy) * s);
        c.save();
        c.clipOutPath(circle); // the pin point only outside the circle, as in the artwork
        c.drawPath(tip, p);
        c.restore();
        c.drawPath(circle, p);
        return new android.graphics.drawable.BitmapDrawable(getResources(), bm);
    }

    // ------------------------------------------------------------------ Update check

    static final String ACTION_INSTALL = "uk.m0ptn.findpete.INSTALL_STATUS";
    String updTag, updApk, updNotes; // newest release found on GitHub
    boolean updating;

    /** Checks GitHub for a newer release. manual = tapped "Update" (says "up to date" / shows the update box). */
    void checkForUpdate(boolean manual) {
        if (manual) Toast.makeText(this, "Checking for updates\u2026", Toast.LENGTH_SHORT).show();
        pool.execute(() -> {
            try {
                JSONObject r = new JSONObject(httpGet("https://api.github.com/repos/" + REPO + "/releases/latest",
                        "application/vnd.github+json"));
                String tag = r.optString("tag_name", "").replaceFirst("^[vV]", "");
                if (tag.isEmpty() || compareVersions(tag, BuildConfig.VERSION_NAME) <= 0) {
                    if (manual) ui.post(() -> Toast.makeText(this, "You're up to date (v" + BuildConfig.VERSION_NAME + ")",
                            Toast.LENGTH_LONG).show());
                    return;
                }
                String apk = null;
                JSONArray assets = r.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.getJSONObject(i);
                        if (a.optString("name").endsWith(".apk")) { apk = a.optString("browser_download_url", null); break; }
                    }
                }
                final String fa = apk, notes = r.optString("body", "").trim();
                ui.post(() -> {
                    updTag = tag;
                    updApk = fa;
                    updNotes = notes;
                    if (!updating) {
                        tvUpdate.setText("Update available: v" + tag + " \u2013 tap to update");
                        tvUpdate.setOnClickListener(v -> showUpdateDialog());
                        tvUpdate.setVisibility(View.VISIBLE);
                    }
                    if (manual) showUpdateDialog();
                });
            } catch (Exception e) {
                if (manual) ui.post(() -> Toast.makeText(this, "Couldn't check for updates \u2013 " + shortErr(e),
                        Toast.LENGTH_LONG).show());
            }
        });
    }

    void showUpdateDialog() {
        if (updTag == null || updating) return;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Version " + updTag + " is available")
                .setMessage("You have v" + BuildConfig.VERSION_NAME + ". Update now? Find Pete downloads the new version "
                        + "and Android asks you to confirm the install.")
                .setPositiveButton("Update", (d, w) -> startUpdate())
                .setNeutralButton("What's new", (d, w) -> showUpdateNotes())
                .setNegativeButton("Later", null)
                .show();
    }

    void showUpdateNotes() {
        TextView t = text(14, TX, false);
        t.setText(updNotes == null || updNotes.isEmpty() ? "No release notes." : updNotes);
        t.setPadding(dp(20), dp(12), dp(20), dp(12));
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("What's new in v" + updTag)
                .setView(sv)
                .setPositiveButton("Update", (d, w) -> startUpdate())
                .setNegativeButton("Later", null)
                .show();
    }

    /** Downloads the release APK and hands it to Android's installer (installs over the top, same signing key). */
    void startUpdate() {
        if (updApk == null) { open(LATEST_RELEASE); return; } // no APK attached: fall back to the release page
        if (!getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Allow Find Pete to update itself")
                    .setMessage("Android needs your OK once. On the next screen turn on \u201cAllow from this source\u201d, "
                            + "then come back and tap Update again.")
                    .setPositiveButton("Open settings", (d, w) -> startActivity(new Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))))
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        updating = true;
        final String tag = updTag, url = updApk;
        tvUpdate.setOnClickListener(null);
        tvUpdate.setText("Downloading v" + tag + "\u2026");
        tvUpdate.setVisibility(View.VISIBLE);
        pool.execute(() -> {
            try {
                File apk = downloadApk(url, tag);
                ui.post(() -> tvUpdate.setText("Installing v" + tag + "\u2026 confirm on the next screen"));
                installApk(apk);
            } catch (Exception e) {
                ui.post(() -> updateFailed(shortErr(e)));
            }
        });
    }

    void updateFailed(String why) {
        updating = false;
        tvUpdate.setText("Update didn't finish (" + why + ") \u2013 tap to try again");
        tvUpdate.setOnClickListener(v -> showUpdateDialog());
        tvUpdate.setVisibility(View.VISIBLE);
    }

    File downloadApk(String url, String tag) throws Exception {
        File f = new File(getCacheDir(), "FindPete-update.apk");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true); // github.com -> GitHub's file server (both https)
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            long total = c.getContentLengthLong(), done = 0;
            int last = -1;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    done += n;
                    if (total > 0) {
                        int pct = (int) (done * 100 / total);
                        if (pct != last) {
                            last = pct;
                            ui.post(() -> tvUpdate.setText("Downloading v" + tag + "\u2026 " + pct + "%"));
                        }
                    }
                }
            }
            if (total > 0 && done != total) throw new Exception("download incomplete");
        } finally {
            c.disconnect();
        }
        return f;
    }

    void installApk(File apk) throws Exception {
        PackageInstaller pi = getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(getPackageName());
        int id = pi.createSession(params);
        try (PackageInstaller.Session session = pi.openSession(id)) {
            try (OutputStream out = session.openWrite("FindPete.apk", 0, apk.length());
                 InputStream in = new FileInputStream(apk)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                session.fsync(out);
            }
            Intent cb = new Intent(this, MainActivity.class).setAction(ACTION_INSTALL);
            PendingIntent pend = PendingIntent.getActivity(this, 1, cb,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            session.commit(pend.getIntentSender());
        }
    }

    /** Result from Android's installer: show its confirm screen, or report why it stopped. */
    @SuppressWarnings("deprecation")
    void onInstallStatus(Intent intent) {
        int st = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                try { startActivity(confirm); } catch (Exception e) { updateFailed("couldn't open the installer"); }
            }
        } else if (st == PackageInstaller.STATUS_SUCCESS) {
            updating = false;
            tvUpdate.setVisibility(View.GONE);
        } else if (st == PackageInstaller.STATUS_FAILURE_ABORTED) {
            updateFailed("cancelled");
        } else {
            String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            updateFailed(msg == null ? "install failed" : msg);
        }
    }

    static int compareVersions(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? parseIntSafe(x[i]) : 0;
            int q = i < y.length ? parseIntSafe(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }

    static int parseIntSafe(String s) {
        try { return Integer.parseInt(s.replaceAll("[^0-9]", "")); } catch (Exception e) { return 0; }
    }
}

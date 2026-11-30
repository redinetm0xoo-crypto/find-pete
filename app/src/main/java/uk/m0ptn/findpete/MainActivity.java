package uk.m0ptn.findpete;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.widget.EditText;
import android.widget.Toast;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.UnderlineSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.URLEncoder;
import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    // ---- Sources ----
    static final String GARMIN_FEED = "https://share.garmin.com/Feed/Share/PeterNewman";
    static final String CALLSIGN = "M0PTN";
    // Pete's aprs.fi API key is injected at build time from the APRS_KEY repo secret (kept out of the public source).
    static final String APRS_KEY = BuildConfig.APRS_KEY;
    static final String REPO = "redinetm0xoo-crypto/find-pete";
    static final long REFRESH_MS = 2 * 60 * 1000L;
    // MapShare "Send Message" - the same request Pete's MapShare page makes (not an official Garmin API).
    static final String MAPSHARE_PAGE = "https://share.garmin.com/PeterNewman";
    static final String MAPSHARE_SEND = MAPSHARE_PAGE + "/Map/SendMessageToDevices";
    static final String GARMIN_DEVICE_ID = "425003"; // Pete's AssignedDeviceId on MapShare (GPSMAP 66i)
    static final String DEFAULT_FROM = "+447702012482"; // reply number pre-filled in the Message Pete box
    static final int MAX_MESSAGE = 160;              // limit shown on the MapShare form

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
    WebView aprsWeb;
    TextView tabLatest, tabRoute;
    boolean showingRoute;
    String aprsWebUrl;                       // URL currently loaded in the aprs.fi view
    List<Fix> aprsAll = new ArrayList<>();   // latest fix of every APRS suffix found
    TextView tvHeadline, tvWhen, tvSources, tvUpdate, tvStatus;
    Button btnRefresh;
    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService pool = Executors.newFixedThreadPool(3);
    Fix garmin, aprs;
    String garminErr, aprsErr;
    boolean loading, centredOnce;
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
        buildUi();
        checkForUpdate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        map.onResume();
        aprsWeb.onResume();
        ui.removeCallbacks(autoRefresh);
        ui.removeCallbacks(tick);
        ui.post(autoRefresh);
        ui.postDelayed(tick, 30_000L);
    }

    @Override
    protected void onPause() {
        super.onPause();
        map.onPause();
        aprsWeb.onPause();
        ui.removeCallbacks(autoRefresh);
        ui.removeCallbacks(tick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        pool.shutdownNow();
        aprsWeb.destroy();
    }

    // ------------------------------------------------------------------ UI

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

    void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        root.setFitsSystemWindows(true);

        // Title bar
        TextView title = text(20, Color.WHITE, true);
        title.setText("Find Pete");
        title.setBackgroundColor(0xFF1565C0);
        title.setPadding(dp(16), dp(12), dp(16), dp(12));
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        // Update banner (hidden until a newer release is found)
        tvUpdate = text(14, Color.BLACK, true);
        tvUpdate.setBackgroundColor(0xFFFFE082);
        tvUpdate.setPadding(dp(16), dp(10), dp(16), dp(10));
        tvUpdate.setVisibility(View.GONE);
        root.addView(tvUpdate, new LinearLayout.LayoutParams(-1, -2));

        // Tabs: our own "latest position" map, or aprs.fi's live map with the APRS route
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackgroundColor(0xFF0D47A1);
        tabLatest = tab("Latest position");
        tabRoute = tab("APRS route");
        tabLatest.setOnClickListener(v -> showRoute(false));
        tabRoute.setOnClickListener(v -> showRoute(true));
        tabs.addView(tabLatest, new LinearLayout.LayoutParams(0, -2, 1f));
        tabs.addView(tabRoute, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(tabs, new LinearLayout.LayoutParams(-1, -2));

        // Map with OSM attribution overlay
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
        FrameLayout.LayoutParams olp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        mapBox.addView(osm, olp);

        // aprs.fi live map (hidden until the "APRS route" tab is chosen)
        aprsWeb = new WebView(this);
        WebSettings ws = aprsWeb.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        aprsWeb.setWebViewClient(new WebViewClient()); // keep aprs.fi inside the app
        aprsWeb.setVisibility(View.GONE);
        mapBox.addView(aprsWeb, new FrameLayout.LayoutParams(-1, -1));
        root.addView(mapBox, new LinearLayout.LayoutParams(-1, 0, 1f));
        setTabColours();

        // Info panel
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(10), dp(16), dp(6));

        tvHeadline = text(18, 0xFF0D47A1, true);
        tvHeadline.setText("Looking for Pete…");
        panel.addView(tvHeadline);

        tvWhen = text(15, Color.BLACK, false);
        panel.addView(tvWhen);

        tvSources = text(13, 0xFF444444, false);
        tvSources.setPadding(0, dp(6), 0, 0);
        panel.addView(tvSources);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, 0);
        btnRefresh = new Button(this);
        btnRefresh.setText("Refresh");
        btnRefresh.setAllCaps(false);
        btnRefresh.setOnClickListener(v -> refresh());
        row.addView(btnRefresh);
        Button btnMsg = new Button(this);
        btnMsg.setText("Message Pete");
        btnMsg.setAllCaps(false);
        btnMsg.setOnClickListener(v -> showMessageBox());
        row.addView(btnMsg);
        tvStatus = text(12, 0xFF777777, false);
        tvStatus.setPadding(dp(12), 0, 0, 0);
        row.addView(tvStatus, new LinearLayout.LayoutParams(0, -2, 1f));
        panel.addView(row);
        root.addView(panel, new LinearLayout.LayoutParams(-1, -2));

        // Footer: "Built by M0PTN  |  v1.0"
        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER);
        foot.setBackgroundColor(0xFFF1F1F1);
        foot.setPadding(0, dp(8), 0, dp(8));
        TextView built = text(13, 0xFF555555, false);
        built.setText("Built by ");
        TextView call = text(13, 0xFF1565C0, true);
        call.setText(underline(CALLSIGN));
        call.setOnClickListener(v -> open("https://www.qrz.com/db/" + CALLSIGN));
        TextView sep = text(13, 0xFF555555, false);
        sep.setText("  |  ");
        TextView ver = text(13, 0xFF1565C0, true);
        ver.setText(underline("v" + BuildConfig.VERSION_NAME));
        ver.setOnClickListener(v -> showHistory());
        foot.addView(built);
        foot.addView(call);
        foot.addView(sep);
        foot.addView(ver);
        root.addView(foot, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
    }

    TextView tab(String label) {
        TextView t = text(15, Color.WHITE, true);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(10), dp(8), dp(10));
        return t;
    }

    void setTabColours() {
        tabLatest.setBackgroundColor(showingRoute ? 0xFF0D47A1 : 0xFF1E88E5);
        tabRoute.setBackgroundColor(showingRoute ? 0xFF1E88E5 : 0xFF0D47A1);
        tabLatest.setTextColor(showingRoute ? 0xFFB0C4E8 : Color.WHITE);
        tabRoute.setTextColor(showingRoute ? Color.WHITE : 0xFFB0C4E8);
    }

    void showRoute(boolean route) {
        showingRoute = route;
        setTabColours();
        map.setVisibility(route ? View.GONE : View.VISIBLE);
        aprsWeb.setVisibility(route ? View.VISIBLE : View.GONE);
        if (route) loadAprsRoute(false);
    }

    static final long[] APRS_RANGES = {86400, 172800, 259200, 345600, 432000, 518400, 604800}; // aprs.fi's own choices

    /** aprs.fi map URL showing every recently heard suffix with its track (route) over a time range that reaches the newest fix. */
    String aprsRouteUrl() {
        Fix newest = null;
        for (Fix f : aprsAll) if (newest == null || f.timeMs > newest.timeMs) newest = f;
        long range = APRS_RANGES[APRS_RANGES.length - 1];
        if (newest != null) {
            long need = (System.currentTimeMillis() - newest.timeMs) / 1000 + 3600;
            for (long r : APRS_RANGES) if (r >= need) { range = r; break; }
        }
        StringBuilder calls = new StringBuilder();
        long cutoff = System.currentTimeMillis() - range * 1000L;
        for (Fix f : aprsAll) {
            if (f.timeMs < cutoff) continue; // too old to have a route in this range
            if (calls.length() > 0) calls.append("%2C");
            calls.append("a%2F").append(f.label);
        }
        if (calls.length() == 0) calls.append("a%2F").append(newest != null ? newest.label : CALLSIGN);
        return "https://aprs.fi/?call=" + calls + "&timerange=" + range + "&tail=" + range;
    }

    void loadAprsRoute(boolean force) {
        String url = aprsRouteUrl();
        if (force || !url.equals(aprsWebUrl)) {
            aprsWebUrl = url;
            aprsWeb.loadUrl(url);
        }
    }

    // ------------------------------------------------------------------ Message Pete (Garmin MapShare)

    void showMessageBox() {
        SharedPreferences prefs = getSharedPreferences("findpete", MODE_PRIVATE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        TextView info = text(13, 0xFF555555, false);
        info.setText("Sent by satellite to Pete's Garmin inReach. Put your email or mobile (full number starting + and country code, e.g. +447700900123) so Pete can reply.");
        box.addView(info);

        EditText from = new EditText(this);
        from.setHint("Your email or mobile");
        from.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        from.setSingleLine(true);
        from.setText(DEFAULT_FROM); // pre-filled every time; delete or change it before sending
        box.addView(from);

        EditText msg = new EditText(this);
        msg.setHint("Your message");
        msg.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        msg.setMinLines(3);
        msg.setGravity(Gravity.TOP | Gravity.START);
        msg.setFilters(new android.text.InputFilter[]{ new android.text.InputFilter.LengthFilter(MAX_MESSAGE) });
        box.addView(msg);

        TextView left = text(12, 0xFF777777, false);
        left.setGravity(Gravity.END);
        left.setText(MAX_MESSAGE + " characters remaining");
        box.addView(left);
        msg.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(Editable e) { left.setText((MAX_MESSAGE - e.length()) + " characters remaining"); }
        });

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Message Pete")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Send", null)
                .create();
        dlg.setOnShowListener(d -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String f = from.getText().toString().trim();
            String m = msg.getText().toString().trim();
            if (m.isEmpty()) { msg.setError("Type a message"); return; }
            if (!f.isEmpty() && !(f.contains("@") || f.matches("\\+[0-9 ]{8,}"))) {
                from.setError("Email, or mobile starting + and country code");
                return;
            }
            prefs.edit().putString("from", f).apply();
            Button send = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
            send.setEnabled(false);
            send.setText("Sending…");
            pool.execute(() -> {
                String err = null;
                try { sendGarminMessage(f, m); } catch (Exception e) { err = shortErr(e); }
                final String fe = err;
                ui.post(() -> {
                    if (fe == null) {
                        Toast.makeText(this, "Message sent to Pete's inReach", Toast.LENGTH_LONG).show();
                        dlg.dismiss();
                    } else {
                        send.setEnabled(true);
                        send.setText("Send");
                        new AlertDialog.Builder(this).setTitle("Not sent")
                                .setMessage("Garmin didn't accept the message: " + fe)
                                .setPositiveButton("OK", null).show();
                    }
                });
            });
        }));
        dlg.show();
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

    void showHistory() {
        String body;
        try (InputStream in = getAssets().open("version_history.txt")) {
            body = new String(readAll(in), StandardCharsets.UTF_8);
        } catch (Exception e) {
            body = "Version history unavailable.";
        }
        TextView t = text(14, Color.BLACK, false);
        t.setText(body);
        t.setPadding(dp(20), dp(12), dp(20), dp(12));
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        new AlertDialog.Builder(this)
                .setTitle("Version History")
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
            try { g = fetchGarmin(); } catch (Exception e) { ge = shortErr(e); }
            try { a = fetchAprs(all); } catch (Exception e) { ae = shortErr(e); }
            final Fix fg = g, fa = a;
            final String fge = ge, fae = ae;
            ui.post(() -> {
                // Keep the previous fix if a source fails this time.
                if (fg != null || fge == null) garmin = fg;
                garminErr = fge;
                if (fa != null || fae == null) { aprs = fa; aprsAll = all; }
                aprsErr = fae;
                loading = false;
                lastRefreshMs = System.currentTimeMillis();
                btnRefresh.setEnabled(true);
                showResult();
                if (showingRoute) loadAprsRoute(false);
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

    /** Latest timestamped point in Pete's Garmin MapShare KML feed. */
    static Fix fetchGarmin() throws Exception {
        String kml = httpGet(GARMIN_FEED, "application/vnd.google-earth.kml+xml, */*");
        // Garmin's feed starts with a UTF-8 byte order mark; the XML parser rejects anything before <?xml.
        int start = 0;
        while (start < kml.length() && (kml.charAt(start) == '\uFEFF' || Character.isWhitespace(kml.charAt(start)))) start++;
        kml = kml.substring(start);
        XmlPullParserFactory f = XmlPullParserFactory.newInstance();
        f.setNamespaceAware(false);
        XmlPullParser p = f.newPullParser();
        p.setInput(new StringReader(kml));

        Fix best = null;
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
                        if (best == null || fx.timeMs > best.timeMs) best = fx;
                    }
                } else if ("Data".equals(p.getName())) {
                    dataName = null;
                }
                tag = null;
            }
        }
        if (best == null) throw new Exception("no points in feed");
        return best;
    }

    static long parseIsoUtc(String s) throws Exception {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.parse(s.length() >= 19 ? s.substring(0, 19) : s).getTime();
    }

    /** Newest aprs.fi position across M0PTN and M0PTN-1 … M0PTN-15 (the API has no wildcard search). */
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

    void showResult() {
        if (tvSources == null) return;
        Fix best = garmin;
        if (aprs != null && (best == null || aprs.timeMs > best.timeMs)) best = aprs;

        tvSources.setText(describe("Garmin", garmin, garminErr) + "\n"
                + describe("APRS (" + CALLSIGN + ", -1…-15)", aprs, aprsErr));
        if (lastRefreshMs > 0) tvStatus.setText("Checked " + ago(lastRefreshMs) + " · auto every 2 min");

        if (best == null) {
            if (lastRefreshMs > 0) {
                tvHeadline.setText("No location found");
                tvWhen.setText("");
            }
            return;
        }
        String who = "APRS".equals(best.source) ? "APRS " + best.label : best.source;
        tvHeadline.setText("Last seen via " + who);
        tvWhen.setText(fmtTime(best.timeMs) + "  ·  " + ago(best.timeMs)
                + String.format(Locale.UK, "\n%.5f, %.5f", best.lat, best.lon));

        GeoPoint gp = new GeoPoint(best.lat, best.lon);
        if (marker == null) {
            marker = new Marker(map);
            marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
            map.getOverlays().add(marker);
        }
        marker.setPosition(gp);
        marker.setTitle("Pete – " + who);
        marker.setSnippet(fmtTime(best.timeMs) + (best.extra != null ? "<br>" + best.extra : ""));
        if (!centredOnce) {
            map.getController().setZoom(14.0);
            centredOnce = true;
        }
        map.getController().animateTo(gp);
        map.invalidate();
    }

    // ------------------------------------------------------------------ Update check

    void checkForUpdate() {
        pool.execute(() -> {
            try {
                JSONObject r = new JSONObject(httpGet("https://api.github.com/repos/" + REPO + "/releases/latest",
                        "application/vnd.github+json"));
                String tag = r.optString("tag_name", "").replaceFirst("^[vV]", "");
                if (tag.isEmpty() || compareVersions(tag, BuildConfig.VERSION_NAME) <= 0) return;
                String link = r.optString("html_url", "https://github.com/" + REPO + "/releases/latest");
                JSONArray assets = r.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.getJSONObject(i);
                        if (a.optString("name").endsWith(".apk")) { link = a.optString("browser_download_url", link); break; }
                    }
                }
                final String fl = link;
                ui.post(() -> {
                    tvUpdate.setText("Update available: v" + tag + " – tap to download");
                    tvUpdate.setOnClickListener(v -> open(fl));
                    tvUpdate.setVisibility(View.VISIBLE);
                });
            } catch (Exception ignored) { }
        });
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

package com.quransafeguard.hifz.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.quransafeguard.hifz.core.VerseRef;

import org.brotli.dec.BrotliInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.List;

/** Offline Mushaf renderer using the exact packaged KFQC SVG page. */
public final class MushafView extends WebView {
    public interface Listener {
        void onVerseTap(VerseRef verse);
        void onReady();
        void onError(String message);
        void onPageShown(int page);
        default void onSurfaceTap() {}
        default void onVoiceMarkerTap(String id) {}
        default void onVoiceRailTap(JSONArray ids) {}
        /** Explicit outside-gutter Atlas marker; other Hifz modes ignore it. */
        default void onAtlasDiscriminantTap(VerseRef verse) {}
        /** Exact read-only correspondence outside the QCF folio. */
        default void onCorrespondenceTap(VerseRef verse) {}
        /** Tapping an Al-Munīr amorce never masquerades as a Quran verse tap. */
        default void onSemanticCueTap(String passageId) {}
        /** Arabic-book semantics: +1 means next canonical page and is triggered by a right swipe. */
        default void onPageSwipe(int delta) {}
    }

    private static final String INLINE_NONCE = "hifz-local";
    private static final String SCRIPT_TAG = "<script src=\"reader.js\"></script>";
    private static final String SVG_SLOT = "<!--MUSHAF_SVG-->";
    private static final long MIN_PAGE_TIMEOUT_MS = 8_000L;
    static final long MAX_PAGE_TIMEOUT_MS = 20_000L;

    private Listener listener;
    private boolean listenerNotified;
    private boolean ready;
    /** FIFO of commands that belong to the current WebView page load only. */
    private final ArrayDeque<Runnable> pendingActions = new ArrayDeque<>();
    private long renderGeneration;
    private final HifzPrefs prefs;
    private final EinkController eink = new EinkController();
    private String maskEntropy;

    private int requestedPage = 0;
    private boolean pageShown;
    private boolean retried;
    private List<VerseRef> lastSelection;
    private List<String> lastLineIds;
    private int lastMask;
    private boolean lastContextFocus;
    private List<VerseRef> currentHighlights = Collections.emptyList();
    private String landmarkStartLineId;
    private String landmarkEndLineId;
    private boolean maskFollowsSelection = true;
    /** Lecture free-mask only: block unmasked SVG paint until exact word holes exist. */
    private boolean atomicFreeMaskBoot;
    private boolean atomicFullMaskBoot;
    private boolean correctionOpaqueBoot;
    private boolean correctionVisibleBoot;
    private JSONArray pageLandmarkBoxes = new JSONArray();
    private JSONArray semanticCues = new JSONArray();
    private boolean semanticAnchorMaskMode;
    private boolean semanticHighlightEnabled = true;
    private float touchDownX, touchDownY;
    private volatile boolean markerDialogOpen;
    private boolean touchStartedInMarkerDialog;
    private long loadStartedAtMs;
    private long observedRenderMs;

    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            if (pageShown || requestedPage == 0) return;
            if (!retried) {
                retried = true;
                load(requestedPage, lastSelection, lastLineIds, lastMask);
            } else {
                showFailure(getContext().getString(R.string.mushaf_page_timeout, requestedPage));
            }
        }
    };

    @SuppressLint("SetJavaScriptEnabled")
    public MushafView(Context context) {
        super(context);
        prefs = new HifzPrefs(context);
        maskEntropy = prefs.maskEntropyFor("reader_default");
        setBackgroundColor(android.graphics.Color.rgb(250, 248, 242));
        WebSettings s = getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setDomStorageEnabled(false);
        s.setBlockNetworkLoads(true);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        addJavascriptInterface(new Bridge(), "HifzNative");
        setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return true; }
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                removeCallbacks(watchdog);
                report(getContext().getString(R.string.mushaf_renderer_restarted));
                Context c = getContext();
                if (c instanceof Activity && !((Activity) c).isFinishing()) post(((Activity) c)::recreate);
                return true;
            }
        });
    }

    long voiceMarkerGeneration(){return renderGeneration;}
    boolean isPaintedFolio(int page){return pageShown&&requestedPage==page;}

    static long timeoutAfterObservedRender(long observedMs) {
        if (observedMs <= 0L) return MIN_PAGE_TIMEOUT_MS;
        long tripled = observedMs > MAX_PAGE_TIMEOUT_MS / 3L
            ? MAX_PAGE_TIMEOUT_MS
            : observedMs * 3L;
        return Math.min(MAX_PAGE_TIMEOUT_MS, Math.max(MIN_PAGE_TIMEOUT_MS, tripled));
    }

    static long updateObservedRender(long previousObservedMs, long renderMs) {
        if (renderMs <= 0L) return Math.max(0L, Math.min(MAX_PAGE_TIMEOUT_MS, previousObservedMs));
        return Math.min(MAX_PAGE_TIMEOUT_MS, renderMs);
    }

    public void setMaskEntropy(String value) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException("mask entropy required");
        maskEntropy = value;
    }

    public void setListener(Listener value) {
        listener = value;
        if (value != null && !listenerNotified) {
            listenerNotified = true;
            post(value::onReady);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            touchStartedInMarkerDialog = markerDialogOpen;
            touchDownX = event.getX();
            touchDownY = event.getY();
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                && !touchStartedInMarkerDialog && !markerDialogOpen) {
            float dx = event.getX() - touchDownX;
            float dy = event.getY() - touchDownY;
            float threshold = 60f * getResources().getDisplayMetrics().density;
            int delta = MushafNavigationPolicy.swipeDelta(dx,dy,threshold);
            if (delta != 0) {
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.onTouchEvent(cancel);
                cancel.recycle();
                if (listener != null) listener.onPageSwipe(delta);
                return true;
            }
        }
        return super.onTouchEvent(event);
    }

    public void show(int page, List<VerseRef> selection, List<String> lineIds, int maskPercent) {
        show(page, selection, lineIds, maskPercent, false);
    }

    /**
     * contextFocus=true keeps exactly the requested physical Quran lines at native contrast while
     * the rest of the real Mushaf page stays faintly visible (paper veil 72% E-Ink / 65% LCD). It
     * never adds a grey selection fill, and the line geometry clips boundary verses, so a verse
     * crossing outside the due block cannot widen the focus beyond the lines actually due.
     */
    public void show(int page, List<VerseRef> selection, List<String> lineIds, int maskPercent, boolean contextFocus) {
        atomicFreeMaskBoot = false;
        atomicFullMaskBoot = false;
        correctionOpaqueBoot = false;
        correctionVisibleBoot = false;
        lastContextFocus = contextFocus;
        retried = false;
        load(page, selection, lineIds, maskPercent);
    }

    /**
     * Lecture-only fail-closed first-frame masking. Stage all geometry in the
     * native boot payload WITHOUT issuing JS setters against the visible folio.
     * The existing Sabqi/Itqan/Murajaah show() path remains unchanged.
     */
    public void showFreeActivePreparedPage(int page, List<String> lineIds,
            JSONArray landmarks, JSONArray cues, boolean exactGeometryReady) {
        atomicFreeMaskBoot = exactGeometryReady;
        atomicFullMaskBoot = false;
        correctionOpaqueBoot = false;
        correctionVisibleBoot = false;
        lastContextFocus = false;
        maskFollowsSelection = false;
        landmarkStartLineId = null;
        landmarkEndLineId = null;
        pageLandmarkBoxes = exactGeometryReady ? landmarks : new JSONArray();
        semanticCues = exactGeometryReady ? cues : new JSONArray();
        semanticAnchorMaskMode = exactGeometryReady;
        semanticHighlightEnabled = false;
        retried = false;
        load(page, Collections.emptyList(), lineIds, exactGeometryReady ? 100 : 0);
    }

    private boolean nativeCorrectionRailLayout;

    void enableNativeCorrectionRailLayout() {
        nativeCorrectionRailLayout = true;
    }

    /** Correction READ: a clean, unmasked folio; do not mutate a previous WebView document. */
    public void showCorrectionVisiblePage(int page,List<String> lineIds) {
        atomicFreeMaskBoot=false;
        atomicFullMaskBoot=false;
        correctionOpaqueBoot=false;
        correctionVisibleBoot=true;
        lastContextFocus=false;
        maskFollowsSelection=false;
        landmarkStartLineId=null;
        landmarkEndLineId=null;
        pageLandmarkBoxes=new JSONArray();
        semanticCues=new JSONArray();
        semanticAnchorMaskMode=false;
        semanticHighlightEnabled=false;
        retried=false;
        if(lineIds==null||lineIds.isEmpty()){
            showFailure(getContext().getString(R.string.mushaf_visible_geometry_missing));
            return;
        }
        load(page,Collections.emptyList(),lineIds,0);
    }

    /** Corrective recall: hide the SVG until a complete mask with no word holes is painted. */
    public void showFullMaskedPreparedPage(int page,List<String> lineIds) {
        showFullMaskedPreparedPage(page,lineIds,false);
    }

    public void showCorrectionFullPreparedPage(int page,List<String> lineIds){
        showFullMaskedPreparedPage(page,lineIds,true);
    }

    private void showFullMaskedPreparedPage(int page,List<String> lineIds,boolean correction){
        atomicFreeMaskBoot = false;
        atomicFullMaskBoot = true;
        correctionOpaqueBoot = correction;
        correctionVisibleBoot = false;
        lastContextFocus = false;
        maskFollowsSelection = false;
        landmarkStartLineId = null;
        landmarkEndLineId = null;
        pageLandmarkBoxes = new JSONArray();
        semanticCues = new JSONArray();
        semanticAnchorMaskMode = false;
        semanticHighlightEnabled = false;
        retried = false;
        if(lineIds==null||lineIds.isEmpty()){
            showFailure(getContext().getString(R.string.mushaf_full_mask_missing));
            return;
        }
        load(page,Collections.emptyList(),lineIds,100);
    }

    /** Assisted correction: load a fresh document with the selected verse's exact
     * word holes already present at first paint. Avoid incremental SVG mask-cache
     * updates, which failed on the normal-font BOOX/phone screenshots. */
    public void showCorrectionVersePreparedPage(int page,List<String> lineIds,JSONArray boxes){
        if(lineIds==null||lineIds.isEmpty()||boxes==null||boxes.length()==0){
            showFailure(getContext().getString(R.string.mushaf_verse_geometry_missing));return;
        }
        atomicFreeMaskBoot=false;
        atomicFullMaskBoot=true;
        correctionOpaqueBoot=true;
        correctionVisibleBoot=false;
        lastContextFocus=false;
        maskFollowsSelection=false;
        landmarkStartLineId=null;
        landmarkEndLineId=null;
        pageLandmarkBoxes=boxes;
        semanticCues=new JSONArray();
        semanticAnchorMaskMode=true;
        semanticHighlightEnabled=false;
        retried=false;
        load(page,Collections.emptyList(),lineIds,100);
    }

    private void load(int page, List<VerseRef> selection, List<String> lineIds, int maskPercent) {
        removeCallbacks(watchdog);
        requestedPage = page;
        loadStartedAtMs = SystemClock.elapsedRealtime();
        pageShown = false;
        ready = false;
        pendingActions.clear();
        long currentGeneration = ++renderGeneration;
        lastSelection = selection;
        lastLineIds = lineIds;
        lastMask = maskPercent;
        boolean contextFocus = lastContextFocus;
        try {
            String html = readAssetText("hifzreader/index.html").replace("<!--INTER_FOLIO-->", folioFont());
            String javascript = readAssetText("hifzreader/reader.js");
            String svg = readPageSvg(page);
            boolean needsGeometry = !lineIds.isEmpty() || semanticCues.length() > 0;
            String geometry = needsGeometry ? GeometryRepository.get(getContext()).pageGeometryJson(page) : null;
            if (!html.contains(SCRIPT_TAG) || !html.contains(SVG_SLOT)) throw new IllegalStateException("reader template incomplete");
            if (!html.contains("'nonce-" + INLINE_NONCE + "'")) throw new IllegalStateException("reader CSP nonce missing");
            boolean correction = correctionVisibleBoot || correctionOpaqueBoot;
            if (correctionVisibleBoot && nativeCorrectionRailLayout) {
                html = html.replace("<body>", "<body data-correction-rail=\""
                    + (page % 2 == 1 ? "right" : "left") + "\">");
            }
            final String callback = "N?.pageShown(currentPage,Number(boot.renderGeneration||0));";
            if (correction) {
                if (!javascript.contains(callback)) throw new IllegalStateException("reader page callback missing");
                javascript = javascript.replace(callback,
                    "requestAnimationFrame(()=>requestAnimationFrame(()=>{"
                    + "const folio=document.getElementById('mushaf').getBoundingClientRect();"
                    + "if(folio.width>0&&folio.height>0){" + callback + "}"
                    + "}));");
            }
            if (atomicFreeMaskBoot || atomicFullMaskBoot) {
                // Hide raw Mushaf SVG BEFORE HTML parsing paints any Arabic glyph.
                // The verified 100% mask alone may reveal this same folio later.
                if (!html.contains("</style>")) throw new IllegalStateException("reader CSS missing");
                html = html.replace("</style>", "#mushaf{visibility:hidden}\n</style>");
                if (!javascript.contains(callback)) throw new IllegalStateException("reader page callback missing");
                String invalidMask = correctionOpaqueBoot
                    ? "mask!==100||!prepared||prepared.getAttribute('data-correction-opaque')!=='1'"
                        +"||!prepared.querySelector('.correction-cover')||protectedWordBoxes().length!=="
                        +pageLandmarkBoxes.length()
                    : atomicFullMaskBoot
                        ? "mask!==100||!prepared||!prepared.children.length||protectedWordBoxes().length!==0"
                        : "!prepared||!prepared.querySelector('#hifz-exact-word-holes')";
                javascript = javascript.replace(callback,
                    "var prepared=window.document.querySelector('#mushaf svg g.masklayer');"
                    +"if("+invalidMask+"){"
                    +"N?.error('Masque précis indisponible : page laissée masquée');return;}"
                    +"document.getElementById('mushaf').style.visibility='visible';"
                    +callback);
            }
            JSONArray verses = new JSONArray();
            for (VerseRef ref : selection) verses.put(ref.toString());
            JSONArray lines = new JSONArray();
            for (String id : lineIds) lines.put(String.valueOf(id));
            JSONArray highlights = new JSONArray();
            for (VerseRef ref : currentHighlights) highlights.put(ref.toString());
            JSONObject boot = new JSONObject()
                .put("page", page)
                .put("renderGeneration", currentGeneration)
                .put("selection", verses)
                .put("lines", lines)
                .put("mask", Math.max(0, Math.min(100, maskPercent)))
                .put("maskEntropy", maskEntropy)
                .put("eink", eink.isEink(getContext(), prefs))
                .put("contextFocus", contextFocus)
                .put("correctionOpaque", correctionOpaqueBoot)
                .put("highlights", highlights)
                .put("landmarkStart", landmarkStartLineId)
                .put("landmarkEnd", landmarkEndLineId)
                .put("maskFollowsSelection", maskFollowsSelection)
                .put("semanticCues", semanticCues)
                .put("semanticAnchorMaskMode", semanticAnchorMaskMode)
                .put("semanticHighlightEnabled", semanticHighlightEnabled)
                .put("pageLandmarkBoxes", pageLandmarkBoxes)
                .put("pageWordBoxes", lineIds.isEmpty() ? new JSONArray()
                    : WordGeometryRepository.shared(getContext()).pageBoxes(page))
                .put("geometry", geometry == null ? JSONObject.NULL : new JSONObject(geometry))
                .put("rubMark", rubMarkFor(page));
            String inline = "<script nonce=\"" + INLINE_NONCE + "\">window.HIFZ_BOOT=" +
                boot.toString().replace("</", "<\\/") + ";\n" + javascript + "</script>";
            String document = html.replace(SCRIPT_TAG, inline).replace(SVG_SLOT, svg);
            markerDialogOpen = false;
            if (correction) loadCorrectionAfterLayout(document, currentGeneration);
            else loadDataWithBaseURL(null, document, "text/html", "UTF-8", null);
            postDelayed(watchdog, timeoutAfterObservedRender(observedRenderMs));
        } catch (Throwable error) {
            showFailure(getContext().getString(R.string.mushaf_page_load_error, page, safeMessage(error)));
        }
    }

    private void loadCorrectionAfterLayout(String document, long generation) {
        getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                if (generation != renderGeneration || (getWidth() > 0 && getHeight() > 0)) {
                    getViewTreeObserver().removeOnPreDrawListener(this);
                    post(() -> {
                        if (generation == renderGeneration)
                            loadDataWithBaseURL(null, document, "text/html", "UTF-8", null);
                    });
                }
                return true;
            }
        });
        postInvalidateOnAnimation();
    }

    public void setMask(int maskPercent) {
        lastMask = maskPercent;
        runWhenReady(() -> evaluateJavascript(
            "window.HifzReader&&window.HifzReader.setMask(" + Math.max(0, Math.min(100, maskPercent)) + ");",
            ignored -> post(() -> eink.mask(this, prefs))));
    }

    /** Visible correction highlight only; keep the complete physical page scope. */
    public void highlightCorrectionVerse(VerseRef verse,List<String> pageLines){
        if(!correctionVisibleBoot||lastMask!=0||pageLines==null||pageLines.isEmpty())return;
        setSelection(Collections.singletonList(verse),pageLines);
    }

    public void setSelection(List<VerseRef> selection, List<String> lineIds) {
        lastSelection = selection;
        lastLineIds = lineIds;
        JSONArray verses = new JSONArray();
        for (VerseRef ref : selection) verses.put(ref.toString());
        JSONArray lines = new JSONArray();
        for (String id : lineIds) lines.put(String.valueOf(id));
        final String geometry;
        try {
            geometry = lineIds.isEmpty() ? null : GeometryRepository.get(getContext()).pageGeometryJson(requestedPage);
        } catch (Throwable error) {
            report(getContext().getString(R.string.mushaf_selection_error, safeMessage(error)));
            return;
        }
        runWhenReady(() -> {
            StringBuilder script = new StringBuilder("window.HifzReader&&(");
            if (geometry != null) script.append("window.HifzReader.setGeometry(").append(geometry).append("),");
            script.append("window.HifzReader.setSelection(").append(verses).append(',').append(lines).append("));");
            evaluateJavascript(script.toString(), ignored -> post(() -> eink.local(this, prefs)));
        });
    }

    /**
     * Personal weak-spot flags: a light, thin outline drawn on top of any mask (never a filled
     * shade, to minimize E-Ink ink coverage/ghosting risk). Persists across page loads on this
     * view instance like maskEntropy, so a page swipe redraws it without the caller resending it.
     */
    public void setHighlightVerses(List<VerseRef> verses) {
        currentHighlights = verses == null ? Collections.emptyList() : verses;
        JSONArray array = new JSONArray();
        for (VerseRef ref : currentHighlights) array.put(ref.toString());
        runWhenReady(() -> evaluateJavascript(
            "window.HifzReader&&window.HifzReader.setHighlights(" + array.toString() + ");",
            ignored -> post(() -> eink.local(this, prefs))));
    }

    /**
     * Révision active synchronization landmarks: half of the flagged start/end line (by cell
     * count, reading-order aware) is excluded from masking entirely so it always stays visible,
     * the other half of that same line still masks normally. Pass null for either id to clear it
     * (e.g. a single-line page has no separate start/end).
     */
    public void setLandmarkLines(String startLineId, String endLineId) {
        landmarkStartLineId = startLineId;
        landmarkEndLineId = endLineId;
        String startArg = startLineId == null ? "null" : JSONObject.quote(startLineId);
        String endArg = endLineId == null ? "null" : JSONObject.quote(endLineId);
        runWhenReady(() -> evaluateJavascript(
            "window.HifzReader&&window.HifzReader.setLandmarks(" + startArg + "," + endArg + ");",
            ignored -> post(() -> eink.local(this, prefs))));
    }

    /**
     * Sabqi/Itqan's selection IS the memorization block sharing physical lines with un-selected
     * neighbor verses, so masking must stay clipped to the selected verses' own shapes there
     * (the default, true). Murajaah's selection only flags the last verse actually revised for
     * display — it must not also shrink the mask pool down to that one verse's own shape.
     */
    public void setMaskFollowsSelection(boolean value) {
        maskFollowsSelection = value;
        runWhenReady(() -> evaluateJavascript(
            "window.HifzReader&&window.HifzReader.setMaskFollowsSelection(" + value + ");",
            ignored -> post(() -> eink.local(this, prefs))));
    }

    /**
     * Al-Munīr amorces: optional, read-only overlay metadata whose exact Quran-word boxes come
     * from the pinned quran-ws sidecar (no cell-count approximation). anchorMaskMode turns the
     * amorce and page-landmark boxes into holes of an active mask; it is only enabled once the
     * caller has confirmed complete exact geometry for the page.
     */
    public void setSemanticCues(JSONArray cues, boolean anchorMaskMode, boolean highlightEnabled) {
        semanticCues = cues == null ? new JSONArray() : cues;
        semanticAnchorMaskMode = anchorMaskMode;
        semanticHighlightEnabled = highlightEnabled;
        if (requestedPage < 1 || requestedPage > 604) return; // the next boot payload carries them
        final String geometry;
        try {
            geometry = semanticCues.length() == 0 ? null : GeometryRepository.get(getContext()).pageGeometryJson(requestedPage);
        } catch (Throwable error) {
            report(getContext().getString(R.string.mushaf_markers_error, safeMessage(error)));
            return;
        }
        String payload = semanticCues.toString();
        runWhenReady(() -> {
            StringBuilder script = new StringBuilder("window.HifzReader&&(");
            if (geometry != null) script.append("window.HifzReader.setGeometry(").append(geometry).append("),");
            script.append("window.HifzReader.setSemanticCues(")
                .append(payload).append(',').append(anchorMaskMode).append(',')
                .append(highlightEnabled).append("));");
            evaluateJavascript(script.toString(), ignored -> post(() -> eink.local(this, prefs)));
        });
    }

    public void clearSemanticCues() {
        setSemanticCues(new JSONArray(), false, false);
    }

    /** Exact Quran-word boxes (Quiz prompt words, Révision active page landmarks) kept as mask holes. */
    public void setPageLandmarkBoxes(JSONArray boxes) {
        pageLandmarkBoxes = boxes == null ? new JSONArray() : boxes;
        String payload = pageLandmarkBoxes.toString();
        runWhenReady(() -> evaluateJavascript(
            "window.HifzReader&&window.HifzReader.setPageLandmarkBoxes(" + payload + ");",
            ignored -> post(() -> eink.local(this, prefs))));
    }

    /** Tracker-only holes, never carried into the next document or saved as an anchor. */
    void setVoiceWordBoxes(int page,JSONArray boxes) {
        if(page!=requestedPage||!pageShown)return;
        String payload=boxes==null?"[]":boxes.toString();
        evaluateJavascript("window.HifzReader&&window.HifzReader.setVoiceWordBoxes("+payload+");",
            ignored->post(()->eink.local(this,prefs)));
    }

    /** Report visible hints conservatively on partial masks; exact anchors on full masks. */
    java.util.Set<RecitationJournal.Word> voicePreVisible(VoiceWordScope scope,int page){
        if(page!=requestedPage||!pageShown)throw new IllegalStateException("Reader not ready");
        java.util.Set<RecitationJournal.Word> result=new java.util.HashSet<>();
        if(lastMask<100||landmarkStartLineId!=null||landmarkEndLineId!=null){
            result.addAll(scope.wordsOnPage(page));return result;
        }
        if(!semanticAnchorMaskMode)return result;
        java.util.Set<String> hints=new java.util.HashSet<>();
        for(int i=0;i<pageLandmarkBoxes.length();i++){
            JSONArray b=pageLandmarkBoxes.optJSONArray(i);if(b!=null)hints.add(b.toString());
        }
        for(int i=0;i<semanticCues.length();i++){
            JSONObject cue=semanticCues.optJSONObject(i);
            JSONArray boxes=cue==null?null:cue.optJSONArray("boxes");
            if(boxes!=null)for(int j=0;j<boxes.length();j++){
                JSONArray b=boxes.optJSONArray(j);if(b!=null)hints.add(b.toString());
            }
        }
        for(RecitationJournal.Word w:scope.wordsOnPage(page)){
            JSONArray box=scope.boxFor(w);
            if(box!=null&&hints.contains(box.toString()))result.add(w);
        }
        return result;
    }

    public void clearPageLandmarkBoxes() {
        setPageLandmarkBoxes(new JSONArray());
    }


    /** Independent whole-verse audio highlight; it never changes the Hifz selection/mask. */
    public void setAudioVerse(VerseRef verse) {
        String value = verse == null ? "null" : JSONObject.quote(verse.toString());
        runWhenReady(() -> evaluateJavascript(
            "window.HifzReader&&window.HifzReader.setAudioVerse(" + value + ");",
            ignored -> post(() -> eink.audio(this, prefs))));
    }

    /** Runtime recovery path: E-Ink may be changed after the initial WebView boot. */
    public void setEink(boolean enabled) {
        runWhenReady(() -> evaluateJavascript(
            "window.HifzReader&&window.HifzReader.setEink(" + enabled + ");",
            ignored -> post(() -> eink.local(this, prefs))));
    }

    /** Move only if the selected verse would be obscured by the phone Tafsir panel. */
    public void revealSelectionAboveBottomPanel() {
        runWhenReady(() -> evaluateJavascript(
            "window.HifzReader&&window.HifzReader.revealSelection(0.46);",
            ignored -> post(() -> eink.local(this, prefs))));
    }

    public void clearReveal() {
        runWhenReady(() -> evaluateJavascript(
            "window.HifzReader&&window.HifzReader.clearReveal&&window.HifzReader.clearReveal();",
            ignored -> post(() -> eink.local(this, prefs))));
    }

    public void localCounterChanged() { eink.local(this, prefs); }
    public void cycleCompleted() { eink.cycleCompleted(this, prefs); }

    public void destroySafely() {
        removeCallbacks(watchdog);
        pendingActions.clear();
        renderGeneration++;
        listener = null;
        removeJavascriptInterface("HifzNative");
        stopLoading();
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        destroy();
    }

    private void runWhenReady(Runnable action) {
        if (ready) action.run();
        else pendingActions.addLast(action);
    }

    /** Canonical Hizb/Rubʿ boundary on this page for the gutter écusson, or NULL (fail-closed). */
    private Object rubMarkFor(int page) {
        try {
            int[] row = QuranRubBoundaries.boundaryOnPage(page);
            if (row == null) return JSONObject.NULL;
            JSONArray firstWords = WordGeometryRepository.shared(getContext())
                .boxesForVerse(page, new VerseRef(row[1], row[2]));
            JSONObject mark = RubGutterMark.forPage(GeometryRepository.get(getContext()), firstWords, page);
            return mark == null ? JSONObject.NULL : mark;
        } catch (Throwable unavailable) {
            return JSONObject.NULL;
        }
    }

    private String readAssetText(String path) throws Exception {
        try (InputStream input = getContext().getAssets().open(path)) { return readUtf8(input); }
    }

    // Inline the small numeric font only for the HTML folio, without changing its local origin or QCF SVG.
    private static volatile String cachedFolioFont;
    private String folioFont() {
        String current = cachedFolioFont;
        if (current != null) return current;
        try (InputStream input = getContext().getAssets().open("hifzreader/inter-folio.ttf")) {
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int count; (count = input.read(buffer)) != -1; ) data.write(buffer, 0, count);
            current = android.util.Base64.encodeToString(data.toByteArray(), android.util.Base64.NO_WRAP);
            cachedFolioFont = current;
            return current;
        } catch (java.io.IOException unavailable) {
            return ""; // A font must never block access to the Qur’an.
        }
    }

    private String readPageSvg(int page) throws Exception {
        if (page < 1 || page > 604) throw new IllegalArgumentException("page outside 1..604");
        String path = String.format(java.util.Locale.ROOT, "mushaf/hafs/kfqc/svg-br/%03d.svg.br", page);
        try (InputStream raw = getContext().getAssets().open(path); BrotliInputStream input = new BrotliInputStream(raw)) {
            String svg = readUtf8(input);
            if (!svg.contains("<svg") || !svg.contains("</svg>")) throw new IllegalStateException("invalid SVG payload");
            return svg;
        }
    }

    private static String readUtf8(InputStream input) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        return new String(output.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty() ? error.getClass().getSimpleName() : message;
    }

    private static String escapeHtml(String value) {
        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;");
    }

    private void showFailure(String message) {
        post(() -> {
            removeCallbacks(watchdog);
            ready = false;
            pageShown = false;
            pendingActions.clear();
            renderGeneration++;
            setContentDescription(getContext().getString(R.string.mushaf_error_description, message));
            String html = "<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
                "<style>html,body{margin:0;width:100%;height:100%;background:#faf8f2;color:#121211;font-family:sans-serif}" +
                "body{display:flex;align-items:center;justify-content:center;text-align:center}.box{max-width:28em;padding:24px}" +
                "h2{font-size:18px;margin:0 0 12px}p{font-size:15px;line-height:1.45;margin:0}</style></head>" +
                "<body><div class=\"box\"><h2>" + escapeHtml(getContext().getString(R.string.atlas_mushaf_unavailable)) + "</h2><p>" + escapeHtml(message) + "</p></div></body></html>";
            markerDialogOpen = false;
            loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
            if (listener != null) listener.onError(message);
        });
    }

    private void report(String message) { post(() -> { if (listener != null) listener.onError(message); }); }

    private void acknowledgePaint(int page){
        pageShown=true;
        long renderMs=Math.max(1L,SystemClock.elapsedRealtime()-loadStartedAtMs);
        observedRenderMs=updateObservedRender(observedRenderMs,renderMs);
        removeCallbacks(watchdog);
        setContentDescription(getContext().getString(R.string.mushaf_page_description, page));
        eink.page(this,prefs);
        if(listener!=null)listener.onPageShown(page);
    }

    private final class Bridge {
        @JavascriptInterface public void setMarkerDialogOpen(boolean open) {
            markerDialogOpen = open;
        }

        @JavascriptInterface public void ready(long generation) {
            post(() -> {
                // An earlier page load must never unlock commands for its successor.
                if (generation != renderGeneration) return;
                ready = true;
                while (generation == renderGeneration && ready && !pendingActions.isEmpty()) {
                    pendingActions.removeFirst().run();
                }
            });
        }

        @JavascriptInterface public void verseTap(int surah, int ayah) {
            post(() -> {
                if (listener == null) return;
                try { listener.onVerseTap(new VerseRef(surah, ayah)); }
                catch (IllegalArgumentException invalidVerse) { report(getContext().getString(R.string.mushaf_invalid_verse, surah, ayah)); }
            });
        }

        @JavascriptInterface public void comparisonTap(int surah,int ayah) {
            post(() -> {
                if(listener==null)return;
                try {listener.onAtlasDiscriminantTap(new VerseRef(surah,ayah));}
                catch(IllegalArgumentException ignored) { /* Reject invalid marker request. */ }
            });
        }
        @JavascriptInterface public void correspondenceTap(int surah,int ayah) {
            post(() -> {
                if(listener==null)return;
                try {listener.onCorrespondenceTap(new VerseRef(surah,ayah));}
                catch(IllegalArgumentException ignored) { /* Fail closed on invalid QCF input. */ }
            });
        }
        @JavascriptInterface public void semanticCueTap(String passageId) {
            post(() -> { if (listener != null && passageId != null) listener.onSemanticCueTap(passageId); });
        }
        @JavascriptInterface public void voiceMarkerTap(String id,int page,long generation) {
            post(()->{if(listener!=null&&pageShown&&page==requestedPage&&generation==renderGeneration
                    &&id!=null&&id.length()<=256)listener.onVoiceMarkerTap(id);});
        }
        @JavascriptInterface public void voiceRailTap(String encodedIds,int page,long generation) {
            if(encodedIds==null||encodedIds.length()>24576)return;
            post(()->{
                if(listener==null||!pageShown||page!=requestedPage||generation!=renderGeneration)return;
                try{
                    JSONArray ids=new JSONArray(encodedIds);
                    if(ids.length()<1||ids.length()>128)return;
                    for(int i=0;i<ids.length();i++){
                        Object id=ids.opt(i);
                        if(!(id instanceof String)||((String)id).isEmpty()||((String)id).length()>256)return;
                    }
                    listener.onVoiceRailTap(ids);
                }catch(org.json.JSONException malformed){/* Ignore malformed payloads. */}
            });
        }
        @JavascriptInterface public void surfaceTap() { post(() -> { if (listener != null) listener.onSurfaceTap(); }); }
        @JavascriptInterface public void error(String message) { showFailure(getContext().getString(R.string.mushaf_render_error, message)); }
        @JavascriptInterface public void pageShown(int page, long generation) {
            post(() -> {
                if (generation != renderGeneration || page != requestedPage) return;
                if(correctionVisibleBoot||atomicFullMaskBoot){
                    // DOM acknowledgement is not a rendered Android frame. Wait for
                    // Chromium's visual-state fence before enabling correction controls.
                    postVisualStateCallback(generation,new WebView.VisualStateCallback(){
                        @Override public void onComplete(long requestId){
                            if (requestId != renderGeneration || page != requestedPage || pageShown) return;
                            if ((correctionVisibleBoot || correctionOpaqueBoot)
                                    && Build.VERSION.SDK_INT >= 29 && isHardwareAccelerated()) {
                                // Chromium's callback only promises what WebView will draw next.
                                // Unlock the controls after the Android window submits that frame.
                                getViewTreeObserver().registerFrameCommitCallback(() -> post(() -> {
                                    if (requestId == renderGeneration && page == requestedPage && !pageShown)
                                        acknowledgePaint(page);
                                }));
                                postInvalidateOnAnimation();
                            } else acknowledgePaint(page);
                        }
                    });
                    invalidate();
                }else acknowledgePaint(page);
            });
        }
    }
}

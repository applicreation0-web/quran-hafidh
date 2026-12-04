package com.quransafeguard.hifz.preview;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Read-only progress over canonical QCF lines and pages. */
public final class ProgressMapActivity extends HaafidhNavigationActivity {
    private HifzPrefs prefs;
    private GeometryRepository geometry;
    private ProgressGridView grid;
    private ScrollView progressScroll;
    private Button backButton;
    private LinearLayout juzOverview, pageDetails;
    private TextView juzHeading;
    private final JuzProgressBar[] juzBars=new JuzProgressBar[30];
    private final LinearLayout[] juzCards=new LinearLayout[30];
    private int selectedJuz=0;
    private int[][] pageStatuses;
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handleSystemBack(this::onInAppBack);
        prefs = new HifzPrefs(this);
        try {
            geometry = GeometryRepository.get(this);
        } catch (Throwable error) {
            Ui.showFatal(this, getString(R.string.free_mem_geometry_error));
            return;
        }

        ScrollView scroll = new ScrollView(this);
        progressScroll=scroll;
        scroll.setFillViewport(true);
        LinearLayout root = Ui.column(this);
        scroll.addView(root);

        LinearLayout top = Ui.row(this);
        top.setPadding(0, 0, 0, Ui.dp(this, 2));
        backButton=Ui.iconButton(this,R.drawable.ic_ui_back,getString(R.string.reading_back),v->{
            if(selectedJuz>0)showAllPages();else finish();
        });
        top.addView(backButton);
        TextView title = Ui.bookText(this, getString(R.string.nav_progress), 18, true);
        Ui.weight(title, 1f);
        title.setGravity(Gravity.CENTER);
        top.addView(title);
        TextView balance = Ui.text(this, "", 1f, false);
        balance.setMinWidth(Ui.dp(this, 44));
        top.addView(balance, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        root.addView(top);

        // 30 printed-page gauges, then the actual QCF pages of the selected Juz.
        // No explanatory banner, redundant selection dialog, or extra grouping.
        juzOverview=Ui.column(this);
        juzOverview.setPadding(0,0,0,0);
        root.addView(juzOverview);
        buildJuzOverview();

        pageDetails=Ui.column(this);
        pageDetails.setPadding(0,0,0,0);
        pageDetails.setVisibility(View.GONE);
        juzHeading=Ui.bookText(this,"",18f,true);
        juzHeading.setPadding(Ui.dp(this,8),Ui.dp(this,8),0,0);
        pageDetails.addView(juzHeading);
        pageDetails.addView(legend());
        grid = new ProgressGridView(this);
        grid.setOnPageTapped(page -> {
            Intent intent = new Intent(this, StudyReaderActivity.class);
            intent.putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE, page);
            startActivity(intent);
        });
        LinearLayout.LayoutParams gridParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gridParams.topMargin = Ui.dp(this, 4);
        pageDetails.addView(grid, gridParams);
        root.addView(pageDetails);
        grid.setContentDescription(getString(R.string.progress_pages));
        if(savedInstanceState!=null){
            int restored=savedInstanceState.getInt("freeze2SelectedJuz",0);
            if(restored>=1 && restored<=30)showJuz(restored);
        }

        setContentView(scroll);
        Ui.respectSystemBars(this, scroll, 0, 0, 0, 0);
        loadStatuses();
    }

    /** Returning from the Mushaf or a completed Hifz lesson must show newly
     * persisted V6 lines; never leave the 30 gauges showing a stale snapshot. */
    @Override protected void onResume() {
        super.onResume();
        if (pageStatuses != null && geometry != null) loadStatuses();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("freeze2SelectedJuz",selectedJuz);
        super.onSaveInstanceState(out);
    }

    /** Miniature pages ARE the 30 gauges. Six across on BOOX, three on phones. */
    private void buildJuzOverview() {
        boolean wide = HaafidhActivity.displayUsesWideLayout(this, 600);
        int cols = DisplayLayout.progressionColumns(Ui.windowWidthDp(this),
            HaafidhActivity.isEinkDisplay(this), getResources().getConfiguration().fontScale);
        LinearLayout row=null;
        for(int j=1;j<=30;j++){
            if((j-1)%cols==0){
                row=Ui.row(this);
                row.setPadding(0,0,0,0);
                juzOverview.addView(row);
            }
            int index=j-1;
            final int selected=j;
            LinearLayout item=Ui.column(this);
            item.setPadding(Ui.dp(this,4),Ui.dp(this,5),Ui.dp(this,4),Ui.dp(this,7));
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setBackgroundColor(Ui.PAPER);
            item.setClickable(true);
            item.setFocusable(true);
            item.setMinimumHeight(Ui.dp(this,96));
            item.setOnClickListener(v->showJuz(selected));

            JuzProgressBar page=new JuzProgressBar(this);
            page.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
            item.addView(page);
            String juzLabel = getString(R.string.settings_maintenance_juz_number, j);
            TextView label = Ui.bookText(this, juzLabel, wide ? 16f : 14f, true);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0,Ui.dp(this,3),0,0);
            item.addView(label);
            juzCards[index]=item;
            juzBars[index]=page;
            item.setContentDescription(juzLabel);

            LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(
                0,LinearLayout.LayoutParams.WRAP_CONTENT,1f);
            cell.setMargins(Ui.dp(this,2),0,Ui.dp(this,2),Ui.dp(this,3));
            row.addView(item,cell);
        }
    }

    /** Replace the 30-entry overview with the exact QCF page range for this Juz. */
    private void showJuz(int juz) {
        int[] window = JuzProgressSummary.pageWindow(geometry, juz);
        int first = window[0], last = window[1];
        selectedJuz=juz;
        grid.setPageWindow(first,last);
        applyPageStatuses();
        juzOverview.setVisibility(View.GONE);
        pageDetails.setVisibility(View.VISIBLE);

        juzHeading.setText(getString(R.string.settings_maintenance_juz_number, juz));
        Ui.setIconDescription(backButton,getString(R.string.progress_back_juz));
        grid.setContentDescription(getString(R.string.progress_juz_pages,juz,first,last));
        if(progressScroll!=null)progressScroll.post(()->progressScroll.scrollTo(0,0));
    }
    /** A single back step to the 30 gauges, not to a redundant 604-page map. */
    private void showAllPages() {
        selectedJuz=0;
        grid.setPageWindow(1,604); // restore the internal view before hiding it
        pageDetails.setVisibility(View.GONE);
        juzOverview.setVisibility(View.VISIBLE);

        Ui.setIconDescription(backButton,getString(R.string.reading_back));
        grid.setContentDescription(getString(R.string.progress_pages));
        if(progressScroll!=null)progressScroll.post(()->progressScroll.scrollTo(0,0));
    }

    private boolean onInAppBack() {
        if (selectedJuz <= 0) return false;
        showAllPages();
        return true;
    }

    private LinearLayout legend() {
        LinearLayout box = Ui.column(this);
        box.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        LinearLayout line = null;
        boolean wide = HaafidhActivity.displayUsesWideLayout(this, 600);
        int[] statuses = {ProgressGridView.ACQUIS, ProgressGridView.STABILISER, ProgressGridView.APPRENTISSAGE, ProgressGridView.VIDE};
        int[] labels = {R.string.progress_acquired, R.string.progress_stabilized, R.string.progress_learned, R.string.progress_not_started};
        for (int i = 0; i < statuses.length; i++) {
            LinearLayout row = Ui.row(this);
            row.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 8), 0);
            row.setGravity(Gravity.CENTER_VERTICAL);
            final int status = statuses[i];
            View swatch = new View(this) {
                @Override protected void onDraw(Canvas canvas) {
                    Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
                    fill.setColor(Ui.INK);
                    Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
                    stroke.setStyle(Paint.Style.STROKE);
                    stroke.setColor(Ui.LINE);
                    ProgressGridView.drawCell(canvas, new RectF(1, 1, getWidth() - 1, getHeight() - 1), status, fill, stroke);
                }
            };
            int size = Ui.dp(this, wide ? 22 : 14);
            row.addView(swatch, new LinearLayout.LayoutParams(size, size));
            TextView label = Ui.text(this, getString(labels[i]), wide ? 18f : 11f, false);
            label.setTextColor(Ui.MUTED);
            label.setPadding(Ui.dp(this, 4), 0, 0, 0);
            row.setMinimumHeight(Ui.dp(this, wide ? 36 : 24));
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
            if (i % 2 == 0) {
                line = Ui.row(this);
                line.setGravity(Gravity.CENTER);
                box.addView(line);
            }
            line.addView(row, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        return box;
    }

    /**
     * Touches every one of the ~8820 physical lines (a HashSet lookup each, against
     * progressionSnapshotV6's three sets) — cheap on a phone, but this app targets weak e-ink CPUs
     * too, so it runs off the main thread rather than risk a visible hitch opening this screen.
     */
    private void loadStatuses() {
        io.execute(() -> {
            int[][] statuses;
            int[][] juzPositions;
            try {
                HifzPrefs.ProgressionSnapshot progression = prefs.progressionSnapshotV6();
                statuses = computeStatuses(geometry, progression);
                // Position-preserving map from the very same V6 snapshot as the page grid.
                juzPositions = JuzProgressSummary.lineStatuses(geometry, progression);
            } catch (RuntimeException corruptOrUnconfiguredState) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, getString(R.string.progress_unavailable), Toast.LENGTH_LONG).show();
                });
                return;
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                pageStatuses = statuses;
                applyPageStatuses();
                for(int i=0;i<30;i++){
                    juzBars[i].setLineStatuses(juzPositions[i]);
                }
            });
        });
    }

    private void applyPageStatuses() {
        if (selectedJuz == 0 || pageStatuses == null) return;
        int[] statuses = pageStatuses[selectedJuz - 1];
        for (int page = grid.firstVisiblePage(); page <= grid.lastVisiblePage(); page++) {
            grid.setStatus(page, statuses[page]);
        }
        grid.invalidate();
    }

    static int[][] computeStatuses(GeometryRepository geometry, HifzPrefs.ProgressionSnapshot progression) {
        int[][] statuses = new int[JuzProgressSummary.JUZ_COUNT][605];
        int[] starts = JuzProgressSummary.boundaries();
        for (int i = 0; i < geometry.lineCount(); i++) {
            GeometryRepository.LineMeta line = geometry.line(i);
            int ordinal = GeometryRepository.ordinal(CorpusLinePolicy.ownerVerse(line));
            int juz = JuzProgressSummary.ownerJuzIndex(ordinal, starts);
            int previous = statuses[juz][line.page];
            // On mixed pages, show remaining work first: Stabilisé, then Appris, then Acquis.
            if (progression.acquired.contains(line.id)) {
                if (previous == ProgressGridView.VIDE) statuses[juz][line.page] = ProgressGridView.ACQUIS;
            } else if (progression.stabilized.contains(line.id)) {
                statuses[juz][line.page] = ProgressGridView.STABILISER;
            } else if (progression.learned.contains(line.id) && previous != ProgressGridView.STABILISER) {
                statuses[juz][line.page] = ProgressGridView.APPRENTISSAGE;
            }
        }
        return statuses;
    }

    @Override protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }
}

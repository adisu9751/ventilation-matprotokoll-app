package fi.nyja.ventapp;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.content.ContentValues;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

import fi.nyja.ventapp.engine.SheetNames;

public class MainActivity extends Activity {
    private static final int REQ_DRAWINGS = 1;
    private static final int REQ_WORKBOOK = 4;
    private static final int REQ_SETTINGS = 12;
    private static final int REQ_MASK=18, REQ_MASK_START=19;
    private static final int REQ_REPORT = 13;
    private static final String XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final ArrayList<DrawingEntry> entries = new ArrayList<DrawingEntry>();

    private EditText excelName;
    private EditText ventExample;
    private LinearLayout fileList;
    private TextView emptyList;
    private ProgressBar progressBar;
    private TextView statusView;
    private TextView etaView;
    private TextView formError;
    private TextView workbookMode;
    private Button startButton;
    private Button downloadButton;
    private Switch appendExisting;

    private boolean done;
    private boolean ignoreSwitch;
    private String existingWorkbookUri;
    private String existingWorkbookName;
    private final Runnable jobListener = new Runnable() {
        @Override
        public void run() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    applyJob();
                }
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        try {
            createScreen(savedInstanceState);
        } catch (Throwable error) {
            CrashLog.report(this, error);
            finish();
        }
    }

    private void createScreen(Bundle savedInstanceState) {
        setContentView(R.layout.activity_main);
        SystemBarInsets.apply(this, R.id.screenRoot);
        TextView versionView = findViewById(R.id.versionLabel);
        if (versionView != null) {
            versionView.setText(CrashLog.versionLabel(this));
        }
        excelName = findViewById(R.id.excelName);
        fileList = findViewById(R.id.fileList);
        emptyList = findViewById(R.id.emptyList);
        progressBar = findViewById(R.id.progress);
        statusView = findViewById(R.id.status);
        etaView = findViewById(R.id.eta);
        formError = findViewById(R.id.formError);
        workbookMode = findViewById(R.id.workbookMode);
        startButton = findViewById(R.id.start);
        downloadButton = findViewById(R.id.download);
        appendExisting = findViewById(R.id.appendExisting);
        if (excelName == null || fileList == null || emptyList == null
                || progressBar == null || statusView == null || etaView == null || formError == null
                || workbookMode == null || startButton == null || downloadButton == null
                || appendExisting == null || findViewById(R.id.pickPdfs) == null) {
            throw new IllegalStateException("Skärmen saknar en nödvändig vy.");
        }

        findViewById(R.id.pickPdfs).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickDrawings();
            }
        });
        findViewById(R.id.settings).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivityForResult(new Intent(MainActivity.this, SettingsActivity.class), REQ_SETTINGS);
            }
        });
        findViewById(R.id.reportError).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivityForResult(new Intent(MainActivity.this, ReportActivity.class), REQ_REPORT);
            }
        });
        findViewById(R.id.ventNames).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, VentNamesActivity.class));
            }
        });
        findViewById(R.id.appendLabel).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                appendExisting.toggle();
            }
        });
        appendExisting.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean checked) {
                if (ignoreSwitch) {
                    return;
                }
                if (checked) {
                    pickExistingWorkbook();
                } else {
                    clearExistingWorkbook();
                }
            }
        });
        startButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                start();
            }
        });
        downloadButton.setOnClickListener(v -> {
            int remaining = 0;
            ExtractionService.State current = ExtractionService.state();
            if (current.sheets != null) {
                for (fi.nyja.ventapp.engine.ProtocolXlsx.DrawingSheet s : current.sheets) {
                    for (fi.nyja.ventapp.engine.ProtocolRow row : s.rows) {
                        if (row.decision.isEmpty()) remaining++;
                    }
                }
            }
            if (remaining == 0) { saveExcel(); return; }
            new android.app.AlertDialog.Builder(this)
                    .setMessage(remaining + " rader är inte granskade. De följer med i Excel.")
                    .setPositiveButton("Granska", (dialog,which) -> findViewById(R.id.editRows).performClick())
                    .setNegativeButton("Spara ändå", (dialog,which) -> saveExcel()).show();
        });
        findViewById(R.id.editRows).setOnClickListener(v ->
                startActivityForResult(new Intent(this, RowReviewActivity.class), REQ_REPORT));
        ((android.widget.CheckBox)findViewById(R.id.fullOcr)).setChecked(
                getSharedPreferences("pdf_mode",0).getBoolean("force",false));
        ventExample = findViewById(R.id.ventExample);
        ventExample.setText(VentFormatStore.load(this));

        if (savedInstanceState != null) {
            ArrayList<DrawingEntry> saved = savedInstanceState.getParcelableArrayList("entries");
            if (saved != null) {
                entries.addAll(saved);
            }
            done = savedInstanceState.getBoolean("done", false);
            existingWorkbookUri = savedInstanceState.getString("existingWorkbookUri");
            existingWorkbookName = savedInstanceState.getString("existingWorkbookName");
            ignoreSwitch = true;
            appendExisting.setChecked(existingWorkbookUri != null);
            ignoreSwitch = false;
        }
        showWorkbookMode();
        renderList();
        refreshStartState();
        applyJob();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (excelName == null) {
            return;
        }
        ExtractionService.listen(jobListener);
        applyJob();
    }

    @Override
    protected void onStop() {
        ExtractionService.unlisten(jobListener);
        super.onStop();
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        ignoreSwitch = true;
        super.onRestoreInstanceState(savedInstanceState);
        if (appendExisting == null) {
            ignoreSwitch = false;
            return;
        }
        appendExisting.setChecked(existingWorkbookUri != null);
        ignoreSwitch = false;
        showWorkbookMode();
        refreshStartState();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putParcelableArrayList("entries", entries);
        outState.putBoolean("done", done);
        outState.putString("existingWorkbookUri", existingWorkbookUri);
        outState.putString("existingWorkbookName", existingWorkbookName);
    }

    private void pickDrawings() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "image/*"});
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        startActivityForResult(intent, REQ_DRAWINGS);
    }

    private void pickExistingWorkbook() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(XLSX_MIME);
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{XLSX_MIME});
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, REQ_WORKBOOK);
    }

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(AppLocale.wrap(newBase));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode==REQ_MASK || requestCode==REQ_MASK_START) {
            if (resultCode!=RESULT_OK || data==null) return;
            int pos=data.getIntExtra("position",-1);
            int[] codes=data.getIntArrayExtra("masks");
            if (pos<0 || pos>=entries.size() || codes==null || codes.length==0) return;
            entries.get(pos).masks=codes;
            onDrawingsChanged();
            if (requestCode==REQ_MASK_START) start();
            return;
        }
        if (requestCode == REQ_REPORT) {
            applyJob();
            return;
        }
        if (requestCode == REQ_SETTINGS) {
            ventExample.setText(VentFormatStore.load(this));
            recreate();
            return;
        }
        if (requestCode == REQ_DRAWINGS && resultCode == RESULT_OK && data != null) {
            addPickedDrawings(data);
        } else if (requestCode == REQ_WORKBOOK) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri uri = data.getData();
                persistRead(data, uri);
                existingWorkbookUri = uri.toString();
                existingWorkbookName = displayName(uri);
                showWorkbookMode();
            } else {
                clearExistingWorkbook();
            }
        }
    }

    private void addPickedDrawings(Intent data) {
        ArrayList<Uri> uris = OpenDocumentUris.collect(data);
        int before = entries.size();
        for (int i = 0; i < uris.size(); i++) {
            addDrawingUri(data, uris.get(i));
        }
        if (entries.size() != before) {
            onDrawingsChanged();
        }
    }

    private void addDrawingUri(Intent data, Uri uri) {
        if (uri == null) {
            return;
        }
        persistRead(data, uri);
        String mime = getContentResolver().getType(uri);
        String kind = mime != null && mime.startsWith("image/")
                ? DrawingEntry.KIND_IMAGE
                : DrawingEntry.KIND_PDF;
        entries.add(new DrawingEntry(displayName(uri), uri.toString(), kind, null));
    }

    private void persistRead(Intent data, Uri uri) {
        int granted = data.getFlags()
                & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if ((granted & Intent.FLAG_GRANT_READ_URI_PERMISSION) == 0) {
            granted = Intent.FLAG_GRANT_READ_URI_PERMISSION;
        }
        try {
            getContentResolver().takePersistableUriPermission(uri, granted);
        } catch (SecurityException first) {
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // The picker may only have granted temporary access for this session.
            }
        }
    }

    private String displayName(Uri uri) {
        Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
        if (cursor != null) {
            try {
                if (cursor.moveToFirst()) {
                    String name = cursor.getString(0);
                    if (name != null && name.trim().length() > 0) {
                        return name.trim();
                    }
                }
            } finally {
                cursor.close();
            }
        }
        String last = uri.getLastPathSegment();
        return last == null ? "ritning" : last;
    }

    private void clearExistingWorkbook() {
        existingWorkbookUri = null;
        existingWorkbookName = null;
        ignoreSwitch = true;
        appendExisting.setChecked(false);
        ignoreSwitch = false;
        showWorkbookMode();
    }

    private void showWorkbookMode() {
        if (existingWorkbookUri != null && existingWorkbookName != null) {
            workbookMode.setText(getString(R.string.existing_chosen, existingWorkbookName));
        } else {
            workbookMode.setText(R.string.new_workbook_hint);
        }
    }

    private void onDrawingsChanged() {
        ExtractionService.reset(this);
        done = false;
        formError.setText("");
        showResultActions(false);
        progressBar.setVisibility(View.GONE);
        statusView.setVisibility(View.GONE);
        etaView.setVisibility(View.GONE);
        progressBar.setProgress(0);
        statusView.setText(R.string.status_idle);
        etaView.setText(R.string.eta_idle);
        renderList();
        refreshStartState();
    }

    private void renderList() {
        fileList.removeAllViews();
        emptyList.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
        for (int i = 0; i < entries.size(); i++) {
            DrawingEntry e=entries.get(i);
            fileList.addView(createRow(e));
            Button mask=new Button(this);
            mask.setAllCaps(false);
            mask.setText(e.masks==null?"Kontrollera ritningshuvud":"Ändra skydd • "+e.masks.length+" sidor");
            mask.setOnClickListener(v->preview(e,false));
            fileList.addView(mask);
        }
    }

    private View createRow(final DrawingEntry entry) {
        View row = getLayoutInflater().inflate(R.layout.item_drawing, fileList, false);
        TextView name = row.findViewById(R.id.drawingName);
        name.setText("Ritning "+(entries.indexOf(entry)+1)+" · "+entry.name);
        row.findViewById(R.id.remove).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ExtractionService.state().running) return;
                entries.remove(entry);
                if (DrawingEntry.KIND_PHOTO.equals(entry.kind) && entry.photoPath != null) {
                    File photo = new File(entry.photoPath);
                    if (photo.exists() && !photo.delete()) {
                        photo.deleteOnExit();
                    }
                }
                onDrawingsChanged();
            }
        });
        return row;
    }

    private void preview(DrawingEntry entry,boolean startAfter) {
        if (ExtractionService.state().running) return;
        Intent i=new Intent(this,PrivacyActivity.class).putExtra("drawing",entry)
                .putExtra("position",entries.indexOf(entry));
        startActivityForResult(i,startAfter?REQ_MASK_START:REQ_MASK);
    }

    private boolean needsMask() {
        for (DrawingEntry entry:entries) if (entry.masks==null) return true;
        return false;
    }

    private void start() {
        if (ExtractionService.state().running) {
            onDrawingsChanged();
            return;
        }
        if (entries.isEmpty()) {
            pickDrawings();
            return;
        }
        for (DrawingEntry e:entries) if(e.masks==null) { preview(e,true); return; }
        ventExample.clearFocus();
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(startButton.getWindowToken(), 0);
        getSharedPreferences("pdf_mode",0).edit().putBoolean("force",
                ((android.widget.CheckBox)findViewById(R.id.fullOcr)).isChecked()).apply();
        VentFormatStore.save(this, ventExample.getText().toString());
        progressBar.setProgress(0);
        progressBar.setVisibility(View.VISIBLE);
        statusView.setVisibility(View.VISIBLE);
        statusView.setText(R.string.starting);
        etaView.setVisibility(View.GONE);
        excelName.setError(null);
        formError.setText("");
        done = false;
        showResultActions(false);
        startButton.setTag(true);
        startButton.setBackgroundResource(R.drawable.bg_cancel);
        startButton.setText(R.string.cancel_read);
        startButton.setEnabled(false);
        Intent intent = new Intent(this, ExtractionService.class);
        intent.putExtra(ExtractionService.EXTRA_EXCEL, SheetNames.workbookFileName(nameFromField()));
        intent.putExtra(ExtractionService.EXTRA_EXISTING, existingWorkbookUri);
        intent.putParcelableArrayListExtra(ExtractionService.EXTRA_ITEMS, new ArrayList<DrawingEntry>(entries));
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED
                && !getPreferences(MODE_PRIVATE).getBoolean("askedNotifications", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("askedNotifications", true).apply();
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 28);
        }
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(intent);
            } else {
                startService(intent);
            }
        } catch (RuntimeException error) {
            progressBar.setVisibility(View.GONE);
            statusView.setVisibility(View.GONE);
            refreshStartState();
            formError.setText(getString(R.string.start_error) + " " + error.getClass().getSimpleName());
        }
    }

    private String nameFromField() {
        return excelName.getText().toString().trim();
    }

    private void applyJob() {
        ExtractionService.State state = ExtractionService.state();
        if (state.running) {
            refreshStartState();
            showResultActions(false);
            int total = Math.max(1, state.fileCount);
            float overall = (state.fileIndex + state.fraction) / total;
            int percent = (int) Math.max(0, Math.min(99, overall * 100f));
            progressBar.setVisibility(View.VISIBLE);
            statusView.setVisibility(View.VISIBLE);
            etaView.setVisibility(overall < 0.02f || state.fraction >= .78f ? View.GONE : View.VISIBLE);
            progressBar.setProgress(percent);
            String phase = state.currentName.isEmpty() ? getString(R.string.starting) : state.currentName;
            statusView.setText(phase + " · " + (state.fileIndex + 1) + "/" + total + " · " + percent + "%");
            long elapsed = Math.max(1, SystemClock.elapsedRealtime() - state.startedAt);
            long remaining = overall < 0.02f ? 0 : (long) (elapsed * (1f - overall) / overall);
            long seconds = (remaining + 999) / 1000;
            etaView.setText("Beräknad tid kvar: " + (seconds / 60) + ":" + (seconds % 60 < 10 ? "0" : "") + (seconds % 60));
            return;
        }
        if (state.done && state.xlsx != null) {
            done = true;
            progressBar.setVisibility(View.GONE);
            statusView.setVisibility(View.VISIBLE);
            etaView.setVisibility(View.GONE);
            boolean problem = false;
            if (state.notes != null) {
                for (String note : state.notes) {
                    if (note.contains("inga rumsnummer") || note.contains("inga kända don")
                            || note.contains("kunde inte") || note.contains("inget textlager")) {
                        problem = true;
                    }
                }
            }
            statusView.setText(getString(problem ? R.string.review_notes : R.string.finished));
            showResultActions(true);
            refreshStartState();
            if (state.notes != null && !state.notes.isEmpty()) {
                StringBuilder notes = new StringBuilder();
                for (String note : state.notes) {
                    if (notes.length() > 0) {
                        notes.append('\n');
                    }
                    notes.append(note);
                }
                formError.setText(notes.toString());
            }
            return;
        }
        refreshStartState();
        if (state.error != null) {
            progressBar.setVisibility(View.GONE);
            statusView.setVisibility(View.GONE);
            etaView.setVisibility(View.GONE);
            formError.setText(state.error);
        }
    }

    private void saveExcel() {
        ExtractionService.State state = ExtractionService.state();
        if (state.xlsx == null) {
            return;
        }
        try {
            Uri uri = writeDownload(state.filename, state.xlsx);
            new android.app.AlertDialog.Builder(this).setTitle("Excel-filen är sparad")
                    .setMessage("Filen ligger i Hämtade filer. Om du öppnar den i en annan app får appen läsa innehållet.")
                    .setNegativeButton("Klar",null)
                    .setPositiveButton("Öppna i annan app",(d,w)->openWorkbook(uri)).show();
        } catch (Exception ex) {
            Toast.makeText(this,"Kunde inte spara Excel-filen.",Toast.LENGTH_LONG).show();
        }
    }

    private void openWorkbook(Uri uri) {
        try {
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(uri, XLSX_MIME);
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            view.setClipData(ClipData.newRawUri("excel", uri));
            try {
                startActivity(view);
            } catch (android.content.ActivityNotFoundException missing) {
                Toast.makeText(this, R.string.no_excel, Toast.LENGTH_LONG).show();
            }
        } catch (Exception ex) {
            Toast.makeText(this,"Kunde inte öppna Excel-filen.",Toast.LENGTH_LONG).show();
        }
    }

    private Uri writeDownload(String filename, byte[] bytes) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, filename);
            values.put(MediaStore.Downloads.MIME_TYPE, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                throw new IllegalStateException("Kunde inte skapa filen i Hämtade filer.");
            }
            OutputStream out = getContentResolver().openOutputStream(uri);
            if (out == null) {
                throw new IllegalStateException("Kunde inte skriva Excel-filen.");
            }
            try {
                out.write(bytes);
            } finally {
                out.close();
            }
            return uri;
        }
        File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (dir == null || (!dir.exists() && !dir.mkdirs())) {
            throw new IllegalStateException("Kunde inte skapa filen.");
        }
        File file = new File(dir, filename);
        FileOutputStream out = new FileOutputStream(file);
        try {
            out.write(bytes);
        } finally {
            out.close();
        }
        return FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
    }


    private void showResultActions(boolean ready) {
        downloadButton.setText(R.string.download);
        downloadButton.setEnabled(ready);
        downloadButton.setVisibility(ready ? View.VISIBLE : View.GONE);
        findViewById(R.id.editRows).setVisibility(ready ? View.VISIBLE : View.GONE);
        findViewById(R.id.reportError).setVisibility(ready ? View.VISIBLE : View.GONE);
    }

    private void refreshStartState() {
        boolean busy = ExtractionService.state().running;
        startButton.setEnabled(true);
        if (!Boolean.valueOf(busy).equals(startButton.getTag())) {
            startButton.setTag(busy);
            startButton.setBackgroundResource(busy ? R.drawable.bg_cancel : R.drawable.bg_button_primary);
        }
        findViewById(R.id.pickPdfs).setVisibility(entries.isEmpty() || busy ? View.GONE : View.VISIBLE);
        ventExample.setEnabled(!busy);
        findViewById(R.id.fullOcr).setEnabled(!busy);
        appendExisting.setEnabled(!busy);
        startButton.setText(busy ? R.string.cancel_read :
                (entries.isEmpty() ? R.string.pick_pdfs : R.string.start));
        if (!busy && needsMask()) startButton.setText("Kontrollera skydd och starta");
        if (!done && !busy) formError.setText("");
    }
}

package fi.nyja.ventapp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import fi.nyja.ventapp.engine.OcrGeometry;
import fi.nyja.ventapp.engine.OcrToken;
import fi.nyja.ventapp.engine.PendingSize;
import fi.nyja.ventapp.engine.ProtocolBuilder;
import fi.nyja.ventapp.engine.TokenCleanup;
import fi.nyja.ventapp.engine.ProtocolRow;
import fi.nyja.ventapp.engine.ProtocolXlsx;
import fi.nyja.ventapp.engine.Room;
import fi.nyja.ventapp.engine.RoomFormats;
import fi.nyja.ventapp.engine.SheetNames;
import fi.nyja.ventapp.engine.Vent;
import fi.nyja.ventapp.ocr.PpOcr;

/** Renders each drawing on the device, runs OCR, and writes the Excel file. */
public final class DrawingExtractor {
    public interface Progress {
        void onProgress(int fileIndex, int fileCount, float fraction, String message);
    }

    public static final class Outcome {
        public final byte[] xlsx;
        public final List<String> notes;
        public final List<ProtocolXlsx.DrawingSheet> sheets;
        public final List<PendingSize> pending;
        public final byte[] template;
        public final boolean fromTemplate;

        public Outcome(byte[] xlsx, List<String> notes, List<ProtocolXlsx.DrawingSheet> sheets,
                List<PendingSize> pending, byte[] template, boolean fromTemplate) {
            this.xlsx = xlsx;
            this.notes = notes;
            this.sheets = sheets;
            this.pending = pending;
            this.template = template;
            this.fromTemplate = fromTemplate;
        }
    }

    private DrawingExtractor() {
    }

    public static Outcome extract(Context context, List<DrawingEntry> drawings, String existingUri, Progress progress)
            throws Exception {
        VentNameStore.load(context);
        VentFormatStore.load(context);
        LearnedRuleStore.load(context);
        RoomFormats.use(java.util.Collections.<RoomFormats.Derived>emptyList());
        byte[] base = existingUri == null ? readAsset(context, "matprotokoll_grund.xlsx") : readUri(context, Uri.parse(existingUri));
        boolean fromTemplate = existingUri == null;
        PpOcr ocr = openOcr(context);
        List<ProtocolXlsx.DrawingSheet> sheets = new ArrayList<ProtocolXlsx.DrawingSheet>();
        List<PendingSize> pending = new ArrayList<PendingSize>();
        List<String> notes = new ArrayList<String>();
        List<String> usedNames = new ArrayList<String>();
        int count = drawings.size();
        try {
            for (int i = 0; i < count; i++) {
                if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
                DrawingEntry entry = drawings.get(i);
                final int index = i;
                try {
                    ocr.resetCounts();
                    List<OcrToken> tokens = readDrawing(context, ocr, entry, new TileProgress() {
                        @Override
                        public void onTile(float fraction) {
                            if (progress != null) {
                                progress.onProgress(index, count, fraction * 0.78f, context.getString(R.string.phase_scan));
                            }
                        }
                    }, notes);
                    if (progress != null) progress.onProgress(index, count, .82f, context.getString(R.string.phase_rooms));
                    List<Room> rooms = ProtocolBuilder.roomsFromTokens(tokens);
                    if (progress != null) progress.onProgress(index, count, .90f, context.getString(R.string.phase_vents));
                    List<Vent> vents = ProtocolBuilder.ventsFromTokens(tokens);
                    if (progress != null) progress.onProgress(index, count, .95f, context.getString(R.string.phase_pair));
                    ProtocolBuilder.Prepared prepared = ProtocolBuilder.prepare(rooms, vents);
                    List<ProtocolRow> rows = prepared.rows;
                    int sheetIndex = sheets.size();
                    for (int p = 0; p < prepared.pending.size(); p++) {
                        pending.add(prepared.pending.get(p).atSheet(sheetIndex));
                    }
                    if (rooms.isEmpty() && vents.isEmpty()) {
                        if (ocr.boxes == 0) {
                            notes.add(entry.name + ": OCR hittade 0 rutor. Ingen text att tolka.");
                        } else {
                            notes.add(entry.name + ": OCR " + ocr.boxes + " rutor, " + ocr.recognized
                                    + " texter, " + ocr.kept + " kvar efter filter. Inget rum eller don tolkades.");
                        }
                    }
                    String sheet = SheetNames.fromFileName(entry.name, usedNames);
                    usedNames.add(sheet);
                    ProtocolXlsx.DrawingSheet result = new ProtocolXlsx.DrawingSheet(sheet, rows);
                    sheets.add(result);
                    try {
                        result.correctionKey = DrawingMemory.key(context, entry, rows);
                        if (DrawingMemory.restore(context, result)) notes.add(sheet + " – sparade rättelser inlästa");
                    } catch (java.io.IOException | org.json.JSONException e) {
                        notes.add(sheet + " – kunde inte läsa sparade rättelser");
                    }
                    if (vents.isEmpty()) {
                        notes.add(entry.name + ": inga kända don hittades.");
                    }
                    if (rooms.isEmpty()) {
                        notes.add(entry.name + ": inga rumsnummer hittades.");
                    }
                } catch (java.util.concurrent.CancellationException cancelled) {
                    throw cancelled;
                } catch (Exception ex) {
                    notes.add(entry.name + ": " + message(ex));
                }
                if (progress != null) {
                    progress.onProgress(i, count, .97f, context.getString(R.string.phase_pair));
                }
            }
        } finally {
            ocr.close();
        }
        if (sheets.isEmpty()) {
            throw new IllegalStateException("Ingen ritning kunde läsas.");
        }
        if (progress != null) progress.onProgress(count - 1, count, .99f, context.getString(R.string.phase_excel));
        // Let the user open confirmed rows immediately, even before optional size review.
        byte[] xlsx = ProtocolXlsx.build(base, sheets, fromTemplate);
        return new Outcome(xlsx, notes, sheets, pending, base, fromTemplate);
    }

    private static PpOcr openOcr(Context context) throws Exception {
        byte[] det = readAsset(context, "ocr/det.onnx");
        byte[] rec = readAsset(context, "ocr/rec.onnx");
        return new PpOcr(det, rec, context.getAssets().open("ocr/ppocr_keys.txt"));
    }

    private static List<OcrToken> readDrawing(Context context, PpOcr ocr, DrawingEntry entry, TileProgress progress,
            List<String> notes) throws Exception {
        List<OcrToken> tokens;
        if (DrawingEntry.KIND_PHOTO.equals(entry.kind) && entry.photoPath != null) {
            tokens = readBitmapFile(ocr, entry.photoPath, progress);
        } else {
            Uri uri = Uri.parse(entry.uri);
            String name = entry.name == null ? "" : entry.name.toLowerCase();
            if (DrawingEntry.KIND_PDF.equals(entry.kind) || name.endsWith(".pdf")) {
                ParcelFileDescriptor fd = context.getContentResolver().openFileDescriptor(uri, "r");
                if (fd == null) {
                    throw new IllegalStateException("Kunde inte öppna PDF:en.");
                }
                try {
                    tokens = readPdf(context, ocr, fd, progress, notes, entry.name);
                } finally {
                    fd.close();
                }
            } else {
                InputStream in = context.getContentResolver().openInputStream(uri);
                if (in == null) {
                    throw new IllegalStateException("Kunde inte öppna bilden.");
                }
                Bitmap bitmap = BitmapFactory.decodeStream(in);
                in.close();
                if (bitmap == null) {
                    throw new IllegalStateException("Bilden gick inte att läsa.");
                }
                try {
                    tokens = readBitmap(ocr, bitmap, progress);
                } finally {
                    bitmap.recycle();
                }
            }
        }
        List<OcrToken> prepared = TokenCleanup.prepare(tokens);
        return prepared;
    }

    private static List<OcrToken> readBitmapFile(PpOcr ocr, String path, TileProgress progress)
            throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, bounds);
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample > 4500) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap bitmap = BitmapFactory.decodeFile(path, opts);
        if (bitmap == null) {
            throw new IllegalStateException("Fotot gick inte att läsa.");
        }
        try {
            return readBitmap(ocr, bitmap, progress);
        } finally {
            bitmap.recycle();
        }
    }

    private static List<OcrToken> readBitmap(PpOcr ocr, Bitmap bitmap, TileProgress progress)
            throws Exception {
        float pointsPerPixel = 1000f / Math.max(bitmap.getWidth(), bitmap.getHeight());
        return readTiled(ocr, bitmap, pointsPerPixel, 0, progress);
    }

    private static List<OcrToken> readPdf(Context context, PpOcr ocr, ParcelFileDescriptor fd, TileProgress progress,
            List<String> notes, String drawingName) throws Exception {
        List<OcrToken> tokens = new ArrayList<OcrToken>();
        String label = drawingName == null ? "PDF" : drawingName;
        try {
            ParcelFileDescriptor copy = fd.dup();
            byte[] pdf;
            try {
                java.io.FileInputStream in = new java.io.FileInputStream(copy.getFileDescriptor());
                try {
                    pdf = readAll(in);
                } finally {
                    in.close();
                }
            } finally {
                copy.close();
            }
            PdfTextLayer.Result text = PdfTextLayer.read(context, pdf);
            if (text.error != null) {
                String message = label + ": textlagret kunde inte läsas: " + text.error;
                notes.add(message);
            } else {
                tokens.addAll(text.tokens);
            }
        } catch (java.util.concurrent.CancellationException cancelled) {
            throw cancelled;
        } catch (Exception ex) {
            String message = label + ": textlagret kunde inte läsas: " + message(ex);
            notes.add(message);
        }
        try {
            PdfRenderer renderer = new PdfRenderer(fd);
            try {
            int pages = renderer.getPageCount();
            for (int p = 0; p < pages; p++) {
                PdfRenderer.Page page = renderer.openPage(p);
                try {
                    // 300 dpi: an 8 pt label is about 33 px tall, inside the 20–40 px band.
                    float scale = 300f / 72f;
                    int fullW = Math.max(1, Math.round(page.getWidth() * scale));
                    int fullH = Math.max(1, Math.round(page.getHeight() * scale));
                    int[] votes = new int[4];
                    int firstToken = tokens.size();
                    int tile = 1152;
                    int overlap = 430;
                    int step = Math.max(1, tile - overlap);
                    int tilesX = Math.max(1, (fullW + step - 1) / step);
                    int tilesY = Math.max(1, (fullH + step - 1) / step);
                    int total = Math.max(1, pages * tilesX * tilesY);
                    int done = p * tilesX * tilesY;
                    float yShift = p * (page.getHeight() + 40);
                    for (int ty = 0; ty < tilesY; ty++) {
                        for (int tx = 0; tx < tilesX; tx++) {
                            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
                            int ox = tx * step;
                            int oy = ty * step;
                            int tw = Math.min(tile, fullW - ox);
                            int th = Math.min(tile, fullH - oy);
                            done++;
                            if (tw < 32 || th < 32) {
                                continue;
                            }
                            Bitmap bitmap = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
                            Matrix matrix = new Matrix();
                            matrix.setScale(scale, scale);
                            matrix.postTranslate(-ox, -oy);
                            page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                            try {
                                if (!mostlyBlank(bitmap)) {
                                    tokens.addAll(readAngles(ocr, bitmap, ox / scale, oy / scale + yShift, scale, votes));
                                }
                            } catch (java.util.concurrent.CancellationException cancelled) {
                                throw cancelled;
                            } catch (Exception ex) {
                                String message = label + ": OCR-rutan misslyckades: " + message(ex);
                                notes.add(message);
                            }
                            bitmap.recycle();
                            if (progress != null) {
                                progress.onTile(Math.min(1f, done / (float) total));
                            }
                        }
                    }
                    // On a sideways scan orient the whole coordinate system, including
                    // the distance between text lines. Keep native PDF coordinates intact.
                    int turn = votes[1] > votes[3] ? 1 : 3;
                    if (pages == 1 && firstToken == 0 && votes[turn] >= 5
                            && votes[turn] > 2 * (votes[0] + votes[4-turn])) {
                        for (int k = firstToken; k < tokens.size(); k++) {
                            OcrToken t = tokens.get(k);
                            double[] pos = OcrGeometry.rotateClockwise(t.x,t.y,page.getWidth(),page.getHeight(),turn*90);
                            tokens.set(k,new OcrToken(t.text,pos[0],pos[1],t.confidence,t.w,t.h));
                        }
                    }
                } finally {
                    page.close();
                }
            }
            } finally {
                renderer.close();
            }
        } catch (java.util.concurrent.CancellationException cancelled) {
            throw cancelled;
        } catch (Exception ex) {
            String message = label + ": sidan kunde inte ritas: " + message(ex);
            notes.add(message);
        }
        return tokens;
    }

    private static List<OcrToken> readTiled(PpOcr ocr, Bitmap bitmap, float pointsPerPixel, float yShift,
            TileProgress progress) throws Exception {
        int tile = 960;
        int overlap = 240;
        int step = tile - overlap;
        int tilesX = Math.max(1, (bitmap.getWidth() + step - 1) / step);
        int tilesY = Math.max(1, (bitmap.getHeight() + step - 1) / step);
        List<OcrToken> tokens = new ArrayList<OcrToken>();
        int total = Math.max(1, tilesX * tilesY);
        int done = 0;
        for (int ty = 0; ty < tilesY; ty++) {
            for (int tx = 0; tx < tilesX; tx++) {
                if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
                int ox = tx * step;
                int oy = ty * step;
                int tw = Math.min(tile, bitmap.getWidth() - ox);
                int th = Math.min(tile, bitmap.getHeight() - oy);
                done++;
                if (tw < 32 || th < 32) {
                    continue;
                }
                Bitmap part = Bitmap.createBitmap(bitmap, ox, oy, tw, th);
                if (!mostlyBlank(part)) {
                    tokens.addAll(readAngles(ocr, part, ox * pointsPerPixel, oy * pointsPerPixel + yShift, 1f / pointsPerPixel, null));
                }
                part.recycle();
                if (progress != null) {
                    progress.onTile(Math.min(1f, done / (float) total));
                }
            }
        }
        return tokens;
    }

    private static List<OcrToken> readAngles(PpOcr ocr, Bitmap tile, double originX, double originY, float pixelsPerPoint, int[] votes)
            throws Exception {
        List<OcrToken> tokens = new ArrayList<OcrToken>();
        int[] angles = new int[]{0, 90, 270};
        for (int angle : angles) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            Bitmap view = angle == 0 ? tile : rotate(tile, angle);
            try {
                List<OcrToken> found = ocr.read(view, 0, 0, 1f);
                for (OcrToken token : found) {
                    if (votes != null && token.confidence >= .70 && token.text.length() >= 4
                            && token.text.matches(".*[a-zA-Z]{3}.*")) votes[angle / 90]++;
                    double[] point = OcrGeometry.unmapClockwise(token.x, token.y, tile.getWidth(), tile.getHeight(), angle);
                    tokens.add(new OcrToken(
                            token.text,
                            originX + point[0] / pixelsPerPoint,
                            originY + point[1] / pixelsPerPoint,
                            token.confidence,
                            token.w / pixelsPerPoint,
                            token.h / pixelsPerPoint));
                }
            } finally {
                if (view != tile) {
                    view.recycle();
                }
            }
        }
        return tokens;
    }

    private static Bitmap rotate(Bitmap source, int degrees) {
        Matrix matrix = new Matrix();
        matrix.postRotate(degrees);
        return Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
    }

    private static boolean mostlyBlank(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int step = Math.max(2, Math.min(width, height) / 120);
        int dark = 0;
        int count = 0;
        long sum = 0;
        for (int y = 0; y < height; y += step) {
            for (int x = 0; x < width; x += step) {
                int color = bitmap.getPixel(x, y);
                int gray = ((color >> 16) & 255);
                sum += gray;
                count++;
                if (gray < 210) {
                    dark++;
                }
            }
        }
        if (count == 0) {
            return true;
        }
        return dark < 2 && sum / (double) count > 248;
    }

    private static byte[] readAsset(Context context, String name) throws Exception {
        InputStream in = context.getAssets().open(name);
        try {
            return readAll(in);
        } finally {
            in.close();
        }
    }

    private static byte[] readUri(Context context, Uri uri) throws Exception {
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) {
            throw new IllegalStateException("Kunde inte öppna Excel-filen.");
        }
        try {
            return readAll(in);
        } finally {
            in.close();
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[8192];
        int n;
        while ((n = in.read(tmp)) > 0) {
            buf.write(tmp, 0, n);
        }
        return buf.toByteArray();
    }

    private static String message(Exception ex) {
        String text = ex.getMessage();
        if (text == null || text.trim().isEmpty()) {
            return "okänt fel";
        }
        return text;
    }

    private interface TileProgress {
        void onTile(float fraction);
    }
}

package fi.nyja.ventapp;

import android.content.Context;
import android.net.Uri;
import fi.nyja.ventapp.engine.ProtocolRow;
import fi.nyja.ventapp.engine.ProtocolXlsx.DrawingSheet;
import java.io.*;
import java.util.*;
import java.security.*;
import org.json.*;

final class DrawingMemory {
    static String key(Context c, DrawingEntry e, List<ProtocolRow> rows) throws IOException, JSONException {
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            try (InputStream input = DrawingEntry.KIND_PHOTO.equals(e.kind) && e.photoPath != null
                    ? new FileInputStream(e.photoPath) : c.getContentResolver().openInputStream(Uri.parse(e.uri))) {
                if (input == null) throw new IOException();
                byte[] buffer = new byte[65536];
                int n;
                while ((n = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
                    hash.update(buffer,0,n);
                }
            }
            byte[] file = hash.digest();
            hash.update(file);
            hash.update(("privacy-v1/"+Arrays.toString(e.masks)).getBytes("UTF-8"));
            hash.update(encode(rows).getBytes("UTF-8"));
            return android.util.Base64.encodeToString(hash.digest(),11);
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    static String encode(List<ProtocolRow> rows) throws JSONException {
        JSONArray data = new JSONArray();
        for (ProtocolRow r : rows) data.put(new JSONArray().put(r.room).put(r.exhaustName)
                .put(r.exhaustSize).put(r.exhaustBehov).put(r.supplyName).put(r.supplySize)
                .put(r.supplyBehov).put(r.unsure).put(r.unsureReason).put(r.raw).put(r.decision).put(r.page));
        return data.toString();
    }

    static boolean restore(Context c, DrawingSheet s) throws JSONException {
        String saved = c.getSharedPreferences("row_edits",0).getString(s.correctionKey,null);
        if (saved == null) return false;
        s.rows.clear();
        s.reviewRows = fi.nyja.ventapp.engine.ReviewItems.split(decode(saved));
        s.rows.addAll(fi.nyja.ventapp.engine.ReviewItems.excel(s.reviewRows));
        return true;
    }

    static Set<String> approved(Context context) {
        android.content.SharedPreferences prefs=context.getSharedPreferences("row_edits",0);
        Set<String> saved=prefs.getStringSet("approved_v1",null);
        if(saved!=null) return new HashSet<>(saved);
        Set<String> keys=new HashSet<>();
        for(Object value:prefs.getAll().values()) {
            if (!(value instanceof String)) continue;
            try {
                for(ProtocolRow row:decode((String)value)) {
                    if (!"ok".equals(row.decision) && !"edit".equals(row.decision)) continue;
                    String key=fi.nyja.ventapp.engine.ApprovedRows.key(row);
                    if(key!=null) keys.add(key);
                }
            } catch(JSONException ignored) { /* Skip unreadable old drawings. */ }
        }
        return keys;
    }

    private static List<ProtocolRow> decode(String saved) throws JSONException {
        JSONArray data = new JSONArray(saved);
        List<ProtocolRow> next = new ArrayList<>();
        for (int i=0;i<data.length();i++) {
            JSONArray a=data.getJSONArray(i);
            next.add(new ProtocolRow(a.getString(0),a.getString(1),a.isNull(2)?null:a.getString(2),
                    a.isNull(3)?null:a.getDouble(3),a.getString(4),a.isNull(5)?null:a.getString(5),
                    a.isNull(6)?null:a.getDouble(6),a.getBoolean(7),a.getString(8),
                    a.getBoolean(7)?.5:1,a.getString(9)).review(a.getString(0),a.optString(10,""),a.optInt(11,0)));
        }
        return next;
    }
}

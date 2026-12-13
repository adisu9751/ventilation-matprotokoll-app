package fi.nyja.ventapp;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import fi.nyja.ventapp.engine.PendingSize;
import fi.nyja.ventapp.engine.ProtocolXlsx;
import fi.nyja.ventapp.engine.SheetNames;

/** Keeps extraction alive across rotation and while the screen is locked. */
public class ExtractionService extends Service {
    public static final String EXTRA_EXCEL = "excel";
    public static final String EXTRA_EXISTING = "existing";
    public static final String EXTRA_ITEMS = "items";

    private static volatile State STATE = new State();
    private static final java.util.concurrent.ExecutorService WORKER =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private static java.util.concurrent.Future<?> task;

    // Called on the main thread. A detached job cannot overwrite a newer result.
    static void reset(android.content.Context context) {
        boolean active = STATE.running;
        STATE = new State();
        if (active) {
            if (task != null) task.cancel(true);
            context.stopService(new Intent(context, ExtractionService.class));
        }
        task = null;
    }
    private static final CopyOnWriteArrayList<Runnable> LISTENERS = new CopyOnWriteArrayList<Runnable>();

    public static void listen(Runnable listener) {
        LISTENERS.add(listener);
    }

    public static void unlisten(Runnable listener) {
        LISTENERS.remove(listener);
    }

    public static State state() {
        return STATE;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startInForeground();
        if (intent == null || STATE.running) {
            return START_NOT_STICKY;
        }
        final String excel = intent.getStringExtra(EXTRA_EXCEL);
        final String existing = intent.getStringExtra(EXTRA_EXISTING);
        final ArrayList<DrawingEntry> items = intent.getParcelableArrayListExtra(EXTRA_ITEMS);
        final State job = new State();
        job.fileCount = items == null ? 0 : items.size();
        job.running = true;
        job.filename = excel;
        STATE = job;
        job.startedAt = android.os.SystemClock.elapsedRealtime();
        notifyListeners();
        task = WORKER.submit(new Runnable() {
            @Override
            public void run() {
                try {
                    DrawingExtractor.Outcome outcome = DrawingExtractor.extract(
                            ExtractionService.this,
                            items,
                            existing,
                            new DrawingExtractor.Progress() {
                                @Override
                                public void onProgress(int fileIndex, int fileCount, float fraction, String message) {
                                    if (STATE != job) throw new java.util.concurrent.CancellationException();
                                    job.fileIndex = fileIndex;
                                    job.fileCount = fileCount;
                                    job.fraction = fraction;
                                    job.currentName = message;
                                    notifyListeners();
                                }
                            });
                    job.notes = outcome.notes;
                    job.sheets = outcome.sheets;
                    job.template = outcome.template;
                    job.fromTemplate = outcome.fromTemplate;
                    job.pending = outcome.pending == null
                            ? new ArrayList<PendingSize>() : outcome.pending;
                    job.needsSize = !job.pending.isEmpty();
                    job.xlsx = outcome.xlsx;
                    job.done = true;
                } catch (Exception | LinkageError ex) {
                    job.error = getString(R.string.start_error) + " " + (ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
                    job.done = true;
                } finally {
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                        if (STATE != job) return;
                        job.running = false;
                        stopForeground(true);
                        stopSelf(startId);
                        notifyListeners();
                    });
                }
            }
        });
        return START_NOT_STICKY;
    }

    private void startInForeground() {
        String channel = "matprotokoll";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel notificationChannel = new NotificationChannel(
                    channel, "Mätprotokoll", NotificationManager.IMPORTANCE_LOW);
            NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            manager.createNotificationChannel(notificationChannel);
            Notification notification = new Notification.Builder(this, channel)
                    .setContentTitle("Läser ritningar")
                    .setContentText("Mätprotokoll arbetar.")
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .build();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(7, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(7, notification);
            }
        }
    }

    private static void notifyListeners() {
        for (Runnable listener : LISTENERS) {
            listener.run();
        }
    }

    public static final class State {
        public volatile boolean running;
        public volatile boolean done;
        public volatile int fileIndex;
        public volatile int fileCount;
        public volatile float fraction;
        public volatile String currentName = "";
        public volatile String error;
        public volatile String filename = SheetNames.workbookFileName("matprotokoll");
        public volatile byte[] xlsx;
        public volatile boolean needsSize;
        public volatile boolean fromTemplate;
        public volatile byte[] template;
        public volatile List<ProtocolXlsx.DrawingSheet> sheets;
        public volatile List<PendingSize> pending = new ArrayList<PendingSize>();
        public volatile List<String> notes = new ArrayList<String>();
        public volatile long startedAt;
    }
}

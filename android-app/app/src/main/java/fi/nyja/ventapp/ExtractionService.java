package fi.nyja.ventapp;

import android.app.PendingIntent;
import android.os.PowerManager;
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

    private PowerManager.WakeLock cpu;
    private static final String CHANNEL = "reading_v2";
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
        if (intent == null || STATE.running) {
            return START_NOT_STICKY;
        }
        try {
            startInForeground();
            PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
            cpu = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VentApp:ReadDrawings");
            cpu.acquire(60 * 60 * 1000L);
        } catch (RuntimeException ex) {
            STATE = new State();
            STATE.error = getString(R.string.start_error) + " " + ex.getClass().getSimpleName();
            notifyListeners();
            stopSelf(startId);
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
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_FOREGROUND);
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
                    job.sources=items;
                    job.sheets = outcome.sheets;
                    job.template = outcome.template;
                    job.fromTemplate = outcome.fromTemplate;
                    job.pending = outcome.pending == null
                            ? new ArrayList<PendingSize>() : outcome.pending;
                    job.needsSize = !job.pending.isEmpty();
                    job.xlsx = outcome.xlsx;
                    job.done = true;
                } catch (Exception | LinkageError ex) {
                    job.error = getString(R.string.read_error) + " " + (ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
                    job.done = true;
                } catch (OutOfMemoryError | StackOverflowError exhausted) {
                    job.error = getString(R.string.memory_error);
                    job.done = true;
                } finally {
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                        if (STATE != job) return;
                        job.running = false;
                        releaseCpu();
                        stopForeground(true);
                        stopSelf(startId);
                        notifyListeners();
                        if (LISTENERS.isEmpty()) postResult(job);
                    });
                }
            }
        });
        return START_NOT_STICKY;
    }

    private void releaseCpu() {
        if (cpu != null && cpu.isHeld()) cpu.release();
        cpu = null;
    }

    @Override public void onDestroy() {
        releaseCpu();
        super.onDestroy();
    }

    private Notification notification(String text, boolean ongoing) {
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        return builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(PendingIntent.getActivity(this, 0, open, flags))
                .setContentTitle(getString(R.string.app_name)).setContentText(text)
                .setPriority(Notification.PRIORITY_HIGH).setOngoing(ongoing)
                .setAutoCancel(!ongoing).setOnlyAlertOnce(true).build();
    }

    private void startInForeground() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, getString(R.string.phase_scan),
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setSound(null, null);
            manager.createNotificationChannel(channel);
        }
        manager.cancel(8);
        Notification n = notification(getString(R.string.phase_scan), true);
        if (Build.VERSION.SDK_INT >= 29) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(7, n);
    }

    private void postResult(State job) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        manager.notify(8, notification(getString(job.xlsx == null ? R.string.read_error : R.string.finished), false));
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
        public volatile List<DrawingEntry> sources;
        public volatile List<ProtocolXlsx.DrawingSheet> sheets;
        public volatile List<PendingSize> pending = new ArrayList<PendingSize>();
        public volatile List<String> notes = new ArrayList<String>();
        public volatile long startedAt;
    }
}

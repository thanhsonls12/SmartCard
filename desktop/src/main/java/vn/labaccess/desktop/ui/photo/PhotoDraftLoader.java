package vn.labaccess.desktop.ui.photo;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

final class PhotoDraftLoader {
    private static final ThreadPoolExecutor WORKERS = new ThreadPoolExecutor(2, 2, 15, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(2), task -> {
                Thread thread = new Thread(task, "photo-import");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.AbortPolicy());

    static {
        WORKERS.allowCoreThreadTimeOut(true);
    }

    private PhotoDraftLoader() {
    }

    static void execute(Runnable task) {
        WORKERS.purge();
        WORKERS.execute(task);
    }
}

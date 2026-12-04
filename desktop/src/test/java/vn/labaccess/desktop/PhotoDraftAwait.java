package vn.labaccess.desktop;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.util.Duration;

public final class PhotoDraftAwait {
    private PhotoDraftAwait() {
    }

    public static boolean await(CompletableFuture<Boolean> completion) {
        if (completion.isDone()) {
            return completion.join();
        }
        if (!Platform.isFxApplicationThread()) {
            return completion.orTimeout(20, java.util.concurrent.TimeUnit.SECONDS).join();
        }
        Object key = new Object();
        AtomicBoolean waiting = new AtomicBoolean(true);
        PauseTransition timeout = new PauseTransition(Duration.seconds(20));
        timeout.setOnFinished(event -> {
            if (waiting.getAndSet(false)) {
                Platform.exitNestedEventLoop(key, false);
            }
        });
        completion.whenComplete((result, failure) -> Platform.runLater(() -> {
            if (waiting.getAndSet(false)) {
                timeout.stop();
                Platform.exitNestedEventLoop(key, failure == null && Boolean.TRUE.equals(result));
            }
        }));
        timeout.play();
        return Boolean.TRUE.equals(Platform.enterNestedEventLoop(key));
    }
}

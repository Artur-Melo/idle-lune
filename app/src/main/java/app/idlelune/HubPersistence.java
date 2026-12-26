package app.idlelune;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * Persistencia do HubStore em JSON: arquivo unico, escrita atomica (tmp + fsync + rename) e
 * debounce de 250 ms numa thread daemon. flush() grava imediatamente (onStop/onDestroy/testes).
 */
final class HubPersistence {
    static final long DEBOUNCE_MS = 250L;

    private final File file;
    private final ScheduledExecutorService executor;
    private final HubStore store;
    private ScheduledFuture<?> pending;
    private boolean dirty;

    private HubPersistence(File file) {
        this.file = file;
        ThreadFactory tf = r -> {
            Thread t = new Thread(r, "hub-store");
            t.setDaemon(true);
            return t;
        };
        this.executor = Executors.newSingleThreadScheduledExecutor(tf);
        this.store = readOrEmpty(file, this::scheduleSave);
    }

    static HubPersistence open(File file) {
        return new HubPersistence(file);
    }

    HubStore store() {
        return store;
    }

    synchronized void scheduleSave() {
        dirty = true;
        if (pending != null) pending.cancel(false);
        try {
            pending = executor.schedule(this::writePending, DEBOUNCE_MS, TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {
            // executor encerrado: flush() ainda grava se chamado
            pending = null;
        }
    }

    void flush() {
        synchronized (this) {
            if (pending != null) {
                pending.cancel(false);
                pending = null;
            }
            if (!dirty) return;
            writeNowLocked();
        }
    }

    void shutdown() {
        flush();
        executor.shutdownNow();
    }

    private void writePending() {
        synchronized (this) {
            pending = null;
            if (!dirty) return;
            writeNowLocked();
        }
    }

    /** Chamado com a trava de HubPersistence; onDirty do HubStore roda fora da trava do store. */
    private void writeNowLocked() {
        try {
            String data = store.toJson();
            writeAtomic(file, data);
            dirty = false;
        } catch (Exception e) {
            System.err.println("HubPersistence: falha ao gravar " + file + ": " + e);
        }
    }

    private static HubStore readOrEmpty(File file, Runnable onDirty) {
        if (file != null && file.exists()) {
            try {
                String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
                if (text.trim().isEmpty()) throw new IllegalArgumentException("arquivo vazio");
                return HubStore.fromJson(text, onDirty);
            } catch (Exception e) {
                System.err.println("HubPersistence: arquivo invalido " + file + ": " + e);
                File bad = new File(file.getParentFile(), file.getName() + ".bad");
                try {
                    Files.move(file.toPath(), bad.toPath(), StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception ignored) {
                }
            }
        }
        return HubStore.empty(onDirty);
    }

    static void writeAtomic(File target, String data) throws IOException {
        File parent = target.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs() && !parent.exists()) {
            throw new IOException("Sem diretorio para " + target);
        }
        File tmp = new File(parent, target.getName() + ".tmp");
        try {
            byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(bytes);
                fos.flush();
                try {
                    fos.getFD().sync();
                } catch (IOException ignored) {
                }
            }
            try {
                Files.move(tmp.toPath(), target.toPath(),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            if (tmp.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
            throw e;
        }
    }
}

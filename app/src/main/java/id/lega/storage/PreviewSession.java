package id.lega.storage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Holds the active preview navigation queue and triage callbacks between MainActivity and PreviewActivity
 * without exceeding Android Intent Binder payload limits.
 */
final class PreviewSession {
    interface SyncListener {
        void onProtectChanged(int revision, int id, boolean locked);
        void onSelectChanged(int revision, int id, boolean selected);
        void onRemoveFromPreview(int revision, int id, boolean useQuarantine, Consumer<Boolean> callback);
    }

    private static FileIndex activeIndex;
    private static int activeRevision;
    private static List<Integer> activeQueue = Collections.emptyList();
    private static int activeCursor;
    private static Set<Integer> selectedIds = new HashSet<>();
    private static Set<String> protectedPaths = new HashSet<>();
    private static SyncListener listener;

    static synchronized void open(FileIndex index, int revision, List<Integer> queue, int startId,
                                  Set<Integer> selected, Set<String> lockedPaths, SyncListener sync) {
        activeIndex = index;
        activeRevision = revision;
        activeQueue = queue == null || queue.isEmpty()
            ? Collections.singletonList(startId) : new ArrayList<>(queue);
        int idx = activeQueue.indexOf(startId);
        activeCursor = Math.max(0, idx);
        selectedIds = selected == null ? new HashSet<>() : new HashSet<>(selected);
        protectedPaths = lockedPaths == null ? new HashSet<>() : new HashSet<>(lockedPaths);
        listener = sync;
    }

    static synchronized void updateProtected(int revision, Set<String> lockedPaths) {
        if (revision == activeRevision) {
            protectedPaths = lockedPaths == null ? new HashSet<>() : new HashSet<>(lockedPaths);
        }
    }

    static synchronized void clear(SyncListener owner) {
        if (listener == owner) {
            listener = null;
            activeIndex = null;
            activeQueue = Collections.emptyList();
            selectedIds.clear();
        }
    }

    static synchronized boolean matches(int revision) {
        return activeIndex != null && revision == activeRevision && !activeQueue.isEmpty();
    }

    static synchronized int count(int revision) {
        return matches(revision) ? activeQueue.size() : 0;
    }

    static synchronized int cursor(int revision) {
        return matches(revision) ? activeCursor : 0;
    }

    static synchronized FileIndex.Entry move(int revision, int delta) {
        if (!matches(revision)) return null;
        int next = activeCursor + delta;
        while (next >= 0 && next < activeQueue.size()) {
            int id = activeQueue.get(next);
            if (id >= 0 && id < activeIndex.entries.size()) {
                FileIndex.Entry e = activeIndex.entries.get(id);
                if (!e.removed) {
                    activeCursor = next;
                    return e;
                }
            }
            next += delta >= 0 ? 1 : -1;
        }
        return null;
    }

    static synchronized boolean hasNeighbor(int revision, int delta) {
        if (!matches(revision)) return false;
        int next = activeCursor + delta;
        while (next >= 0 && next < activeQueue.size()) {
            int id = activeQueue.get(next);
            if (id >= 0 && id < activeIndex.entries.size() && !activeIndex.entries.get(id).removed) {
                return true;
            }
            next += delta >= 0 ? 1 : -1;
        }
        return false;
    }

    static synchronized int currentId(int revision) {
        if (!matches(revision)) return -1;
        return activeQueue.get(activeCursor);
    }

    static synchronized FileIndex.Entry currentEntry(int revision) {
        int id = currentId(revision);
        if (id < 0 || activeIndex == null || id >= activeIndex.entries.size()) return null;
        FileIndex.Entry e = activeIndex.entries.get(id);
        return e.removed ? null : e;
    }

    static synchronized boolean isLocked(int revision, FileIndex.Entry entry) {
        return entry != null && matches(revision) && protectedPaths.contains(entry.relative);
    }

    static synchronized boolean isSelected(int revision, int id) {
        return matches(revision) && selectedIds.contains(id);
    }

    static synchronized int selectedCount() {
        return selectedIds.size();
    }

    static synchronized boolean toggleProtect(int revision, int id) {
        if (!matches(revision) || id < 0 || id >= activeIndex.entries.size()) return false;
        FileIndex.Entry e = activeIndex.entries.get(id);
        if (e.removed) return false;
        boolean next = !protectedPaths.contains(e.relative);
        if (next) {
            protectedPaths.add(e.relative);
            selectedIds.remove(id);
        } else {
            protectedPaths.remove(e.relative);
        }
        if (listener != null) listener.onProtectChanged(revision, id, next);
        return next;
    }

    static synchronized boolean toggleSelect(int revision, int id) {
        if (!matches(revision) || id < 0 || id >= activeIndex.entries.size()) return false;
        FileIndex.Entry e = activeIndex.entries.get(id);
        if (e.removed || protectedPaths.contains(e.relative)) return false;
        boolean next = !selectedIds.contains(id);
        if (next) {
            if (selectedIds.size() >= 100) return false;
            selectedIds.add(id);
        } else {
            selectedIds.remove(id);
        }
        if (listener != null) listener.onSelectChanged(revision, id, next);
        return next;
    }

    static void requestRemove(int revision, int id, boolean useQuarantine, Consumer<Boolean> callback) {
        SyncListener sync;
        synchronized (PreviewSession.class) {
            if (!matches(revision) || listener == null) {
                if (callback != null) callback.accept(false);
                return;
            }
            selectedIds.remove(id);
            sync = listener;
        }
        sync.onRemoveFromPreview(revision, id, useQuarantine, callback);
    }
}

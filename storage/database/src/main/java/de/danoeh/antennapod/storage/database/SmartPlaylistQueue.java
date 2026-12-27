package de.danoeh.antennapod.storage.database;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import de.danoeh.antennapod.event.FeedItemEvent;
import de.danoeh.antennapod.event.QueueEvent;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedMedia;
import de.danoeh.antennapod.model.playlist.SmartPlaylist;
import de.danoeh.antennapod.net.download.serviceinterface.AutoDownloadManager;
import de.danoeh.antennapod.storage.preferences.PlaybackPreferences;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import org.greenrobot.eventbus.EventBus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;

public class SmartPlaylistQueue {
    private static final String TAG = "SmartPlaylistQueue";
    private static final long NO_ITEM = -1;

    private SmartPlaylistQueue() {
    }

    public static class Snapshot {
        private final List<FeedItem> queue = new ArrayList<>();
        private final List<FeedItem> newItems = new ArrayList<>();
        private long playlistId;
        private Set<Long> placedItems = Collections.emptySet();
    }

    @NonNull
    public static Snapshot replace(@NonNull Context context, long playlistId, @NonNull List<FeedItem> items) {
        Snapshot snapshot = new Snapshot();
        runAndWait(() -> {
            snapshot.queue.addAll(DBReader.getQueue());
            snapshot.playlistId = UserPreferences.getQueueSmartPlaylist();
            snapshot.placedItems = UserPreferences.getQueueSmartPlaylistItems();
            for (FeedItem item : items) {
                if (item.isNew()) {
                    snapshot.newItems.add(item);
                }
            }
            UserPreferences.setQueueSmartPlaylist(playlistId, getIds(items));
            writeQueue(context, snapshot.queue, items);
        });
        return snapshot;
    }

    public static void restore(@NonNull Context context, @NonNull Snapshot snapshot) {
        runAndWait(() -> {
            UserPreferences.setQueueSmartPlaylist(snapshot.playlistId, snapshot.placedItems);
            writeQueue(context, DBReader.getQueue(), snapshot.queue);
            List<FeedItem> newAgain = new ArrayList<>();
            for (FeedItem oldItem : snapshot.newItems) {
                FeedItem item = DBReader.getFeedItem(oldItem.getId());
                if (item != null && !item.isPlayed() && !snapshot.queue.contains(item)) {
                    newAgain.add(item);
                }
            }
            if (!newAgain.isEmpty()) {
                DBWriter.markItemsPlayed(FeedItem.NEW, false, newAgain);
            }
        });
    }

    public static boolean rebuild(@NonNull Context context, @NonNull SmartPlaylist playlist) {
        return rebuild(context, playlist, NO_ITEM) != null;
    }

    public static void rebuildAfterRefresh(@NonNull Context context) {
        SmartPlaylist playlist = SmartPlaylistStore.getDefaultPlaylist();
        if (playlist == null || !playlist.isRebuildOnRefresh()) {
            return;
        }
        if (UserPreferences.getQueueSmartPlaylist() != playlist.getId() && !DBReader.getQueue().isEmpty()) {
            Log.d(TAG, "Queue was not filled by the default playlist, not rebuilding");
            return;
        }
        rebuild(context, playlist);
    }

    @Nullable
    public static FeedItem rebuildAfterQueueEnd(@NonNull Context context, long finishedItemId) {
        SmartPlaylist playlist = SmartPlaylistStore.getDefaultPlaylist();
        if (playlist == null || !playlist.isRebuildWhenQueueEnds()) {
            return null;
        }
        for (FeedItem item : DBReader.getQueue()) {
            if (item.getId() != finishedItemId) {
                Log.d(TAG, "Queue still has other episodes, not rebuilding");
                return null;
            }
        }
        return rebuild(context, playlist, finishedItemId);
    }

    @Nullable
    private static FeedItem rebuild(Context context, SmartPlaylist playlist, long finishedItemId) {
        List<FeedItem> newQueue = new ArrayList<>();
        runAndWait(() -> {
            List<FeedItem> picked = new ArrayList<>();
            for (FeedItem item : SmartPlaylistPicker.pick(playlist).getItems()) {
                if (item.getId() != finishedItemId) {
                    picked.add(item);
                }
            }
            if (picked.isEmpty()) {
                return;
            }
            Set<Long> placed = getIds(picked);
            newQueue.addAll(picked);

            List<FeedItem> oldQueue = DBReader.getQueue();
            Set<Long> previouslyPlaced = UserPreferences.getQueueSmartPlaylistItems();
            FeedMedia currentMedia = finishedItemId != NO_ITEM ? null
                    : DBReader.getFeedMedia(PlaybackPreferences.getCurrentlyPlayingFeedMediaId());
            if (currentMedia != null && currentMedia.getItem() != null && !currentMedia.getItem().isPlayed()) {
                FeedItem current = DBReader.getFeedItem(currentMedia.getItem().getId());
                if (current != null) {
                    newQueue.remove(current);
                    newQueue.add(0, current);
                    if (previouslyPlaced.contains(current.getId())) {
                        placed.add(current.getId());
                    }
                }
            }
            Set<FeedItem> added = new HashSet<>(newQueue);
            for (FeedItem item : oldQueue) {
                if (!previouslyPlaced.contains(item.getId()) && item.getId() != finishedItemId
                        && added.add(item)) {
                    newQueue.add(item);
                }
            }
            UserPreferences.setQueueSmartPlaylist(playlist.getId(), placed);
            if (!newQueue.equals(oldQueue)) {
                writeQueue(context, oldQueue, newQueue);
            }
        });
        return newQueue.isEmpty() ? null : newQueue.get(0);
    }

    private static void writeQueue(Context context, List<FeedItem> oldQueue, List<FeedItem> newQueue) {
        PodDBAdapter adapter = PodDBAdapter.getInstance();
        adapter.open();
        adapter.setQueue(newQueue);
        adapter.close();

        List<FeedItem> updatedItems = new ArrayList<>(newQueue);
        List<FeedItem> newItems = new ArrayList<>();
        for (FeedItem item : newQueue) {
            item.addTag(FeedItem.TAG_QUEUE);
            if (item.isNew()) {
                newItems.add(item);
            }
        }
        Set<FeedItem> kept = new HashSet<>(newQueue);
        for (FeedItem item : oldQueue) {
            if (!kept.contains(item)) {
                item.removeTag(FeedItem.TAG_QUEUE);
                updatedItems.add(item);
            }
        }
        EventBus.getDefault().post(QueueEvent.setQueue(new ArrayList<>(newQueue)));
        EventBus.getDefault().post(new FeedItemEvent(updatedItems, false));
        if (!newItems.isEmpty()) {
            DBWriter.markItemsPlayed(FeedItem.UNPLAYED, false, newItems);
        }
        AutoDownloadManager.getInstance().autodownloadUndownloadedItems(context);
    }

    private static Set<Long> getIds(List<FeedItem> items) {
        Set<Long> ids = new LinkedHashSet<>();
        for (FeedItem item : items) {
            ids.add(item.getId());
        }
        return ids;
    }

    private static void runAndWait(Runnable runnable) {
        try {
            DBWriter.runOnDbThread(runnable).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            throw new IllegalStateException(e);
        }
    }
}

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
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;

public class SmartPlaylistQueue {
    private static final String TAG = "SmartPlaylistQueue";
    private static final long NO_ITEM = -1;

    private SmartPlaylistQueue() {
    }

    public static class Snapshot {
        private final Set<Long> queue = new LinkedHashSet<>();
        private final Set<Long> played = new HashSet<>();
        private final Set<Long> newItems = new HashSet<>();
        private final Set<Long> added = new HashSet<>();
        private final Set<Long> placedItems = new HashSet<>();
        private long playlistId;
        private long mediaId;
        private boolean wasPlaying;
        private boolean currentEpisodeKept;

        public long getMediaId() {
            return mediaId;
        }

        public boolean wasPlaying() {
            return wasPlaying;
        }

        public boolean isCurrentEpisodeKept() {
            return currentEpisodeKept;
        }

        private String toJson() throws JSONException {
            return new JSONObject()
                    .put("queue", new JSONArray(queue))
                    .put("played", new JSONArray(played))
                    .put("newItems", new JSONArray(newItems))
                    .put("added", new JSONArray(added))
                    .put("placedItems", new JSONArray(placedItems))
                    .put("playlistId", playlistId)
                    .put("mediaId", mediaId)
                    .put("wasPlaying", wasPlaying)
                    .toString();
        }

        private static Snapshot fromJson(String json) throws JSONException {
            JSONObject object = new JSONObject(json);
            Snapshot snapshot = new Snapshot();
            readIds(object.getJSONArray("queue"), snapshot.queue);
            readIds(object.getJSONArray("played"), snapshot.played);
            readIds(object.getJSONArray("newItems"), snapshot.newItems);
            readIds(object.getJSONArray("added"), snapshot.added);
            readIds(object.getJSONArray("placedItems"), snapshot.placedItems);
            snapshot.playlistId = object.getLong("playlistId");
            snapshot.mediaId = object.getLong("mediaId");
            snapshot.wasPlaying = object.getBoolean("wasPlaying");
            return snapshot;
        }

        private static void readIds(JSONArray array, Set<Long> ids) throws JSONException {
            for (int i = 0; i < array.length(); i++) {
                ids.add(array.getLong(i));
            }
        }
    }

    public static void replace(@NonNull Context context, long playlistId, @NonNull List<FeedItem> items) {
        runAndWait(() -> {
            List<FeedItem> oldQueue = DBReader.getQueue();
            Snapshot snapshot = new Snapshot();
            for (FeedItem item : oldQueue) {
                snapshot.queue.add(item.getId());
                if (item.isPlayed()) {
                    snapshot.played.add(item.getId());
                }
            }
            for (FeedItem item : items) {
                if (item.isNew()) {
                    snapshot.newItems.add(item.getId());
                }
            }
            snapshot.added.addAll(getIds(items));
            snapshot.playlistId = UserPreferences.getQueueSmartPlaylist();
            snapshot.placedItems.addAll(UserPreferences.getQueueSmartPlaylistItems());
            snapshot.mediaId = PlaybackPreferences.getCurrentlyPlayingFeedMediaId();
            snapshot.wasPlaying = PlaybackPreferences.getCurrentPlayerStatus()
                    == PlaybackPreferences.PLAYER_STATUS_PLAYING;
            try {
                UserPreferences.setQueueBeforeSmartPlaylist(snapshot.toJson());
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
            UserPreferences.setQueueSmartPlaylist(playlistId, getIds(items));
            writeQueue(context, oldQueue, items);
        });
    }

    public static boolean hasPreviousQueue() {
        Snapshot snapshot = loadSnapshot();
        return snapshot != null && !snapshot.queue.isEmpty();
    }

    @Nullable
    private static Snapshot loadSnapshot() {
        String json = UserPreferences.getQueueBeforeSmartPlaylist();
        if (json == null) {
            return null;
        }
        try {
            return Snapshot.fromJson(json);
        } catch (JSONException e) {
            Log.e(TAG, Log.getStackTraceString(e));
            return null;
        }
    }

    @Nullable
    public static Snapshot restore(@NonNull Context context) {
        AtomicReference<Snapshot> restored = new AtomicReference<>();
        runAndWait(() -> {
            Snapshot snapshot = loadSnapshot();
            if (snapshot == null) {
                return;
            }
            restored.set(snapshot);
            List<FeedItem> newQueue = new ArrayList<>();
            for (long id : snapshot.queue) {
                FeedItem item = DBReader.getFeedItem(id);
                if (item != null && (!item.isPlayed() || snapshot.played.contains(id))) {
                    newQueue.add(item);
                }
            }
            Set<Long> added = new HashSet<>(snapshot.added);
            added.addAll(UserPreferences.getQueueSmartPlaylistItems());
            long currentMediaId = PlaybackPreferences.getCurrentlyPlayingFeedMediaId();
            snapshot.currentEpisodeKept = currentMediaId == snapshot.mediaId;
            List<FeedItem> oldQueue = DBReader.getQueue();
            for (FeedItem item : oldQueue) {
                if (!added.contains(item.getId())) {
                    if (item.getMedia() != null && item.getMedia().getId() == currentMediaId) {
                        snapshot.currentEpisodeKept = true;
                    }
                    if (!newQueue.contains(item)) {
                        newQueue.add(item);
                    }
                }
            }
            UserPreferences.setQueueBeforeSmartPlaylist(null);
            UserPreferences.setQueueSmartPlaylist(snapshot.playlistId, snapshot.placedItems);
            writeQueue(context, oldQueue, newQueue);
            List<FeedItem> newAgain = new ArrayList<>();
            for (long id : snapshot.newItems) {
                FeedItem item = DBReader.getFeedItem(id);
                if (item != null && !item.isPlayed() && !newQueue.contains(item)) {
                    newAgain.add(item);
                }
            }
            if (!newAgain.isEmpty()) {
                DBWriter.markItemsPlayed(FeedItem.NEW, false, newAgain);
            }
        });
        return restored.get();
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

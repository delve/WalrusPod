package de.danoeh.antennapod.ui.screen.smartplaylist;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.media3.session.MediaController;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.event.MessageEvent;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedMedia;
import de.danoeh.antennapod.model.playlist.SmartPlaylist;
import de.danoeh.antennapod.net.common.NetworkUtils;
import de.danoeh.antennapod.playback.base.MediaItemAdapter;
import de.danoeh.antennapod.playback.service.PlaybackController;
import de.danoeh.antennapod.playback.service.PlaybackServiceStarter;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.storage.database.DBWriter;
import de.danoeh.antennapod.storage.database.SmartPlaylistPicker;
import de.danoeh.antennapod.storage.database.SmartPlaylistQueue;
import de.danoeh.antennapod.storage.database.SmartPlaylistStore;
import de.danoeh.antennapod.storage.preferences.PlaybackPreferences;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;
import org.greenrobot.eventbus.EventBus;

import java.util.ArrayList;
import java.util.List;

public class SmartPlaylistPlayer {
    private static final String TAG = "SmartPlaylistPlayer";

    private SmartPlaylistPlayer() {
    }

    public static void playById(@NonNull Context context, long playlistId) {
        Context appContext = context.getApplicationContext();
        play(appContext, Maybe.fromCallable(() -> SmartPlaylistStore.getPlaylist(playlistId)));
    }

    public static void playByName(@NonNull Context context, @NonNull String name) {
        Context appContext = context.getApplicationContext();
        play(appContext, Maybe.fromCallable(() -> SmartPlaylistStore.getPlaylistByName(name)));
    }

    private static void play(Context context, Maybe<SmartPlaylist> loader) {
        loader.subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io())
                .subscribe(
                        playlist -> play(context, playlist, SmartPlaylistPicker.pick(playlist).getItems()),
                        error -> Log.e(TAG, Log.getStackTraceString(error)),
                        () -> post(context.getString(R.string.smart_playlist_not_found)));
    }

    public static void play(@NonNull Context context, @NonNull SmartPlaylist playlist, @NonNull List<FeedItem> items) {
        if (items.isEmpty()) {
            post(context.getString(R.string.smart_playlist_no_match));
            return;
        }
        Context appContext = context.getApplicationContext();
        List<FeedItem> queue = new ArrayList<>(items);
        Single.fromCallable(() -> {
            PreviousState previous = new PreviousState();
            previous.media = DBReader.getFeedMedia(PlaybackPreferences.getCurrentlyPlayingFeedMediaId());
            previous.wasPlaying = PlaybackPreferences.getCurrentPlayerStatus()
                    == PlaybackPreferences.PLAYER_STATUS_PLAYING;
            previous.queue = SmartPlaylistQueue.replace(appContext, playlist.getId(), queue);
            return previous;
        })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(previous -> {
                    new PlaybackServiceStarter(appContext, queue.get(0).getMedia())
                            .callEvenIfRunning(true)
                            .start();
                    EventBus.getDefault().post(new MessageEvent(
                            appContext.getString(R.string.smart_playlist_playing, playlist.getName()),
                            c -> undo(appContext, previous), appContext.getString(R.string.undo)));
                }, error -> Log.e(TAG, Log.getStackTraceString(error)));
    }

    public static void addToQueue(@NonNull Context context, @NonNull List<FeedItem> items) {
        if (items.isEmpty()) {
            post(context.getString(R.string.smart_playlist_no_match));
            return;
        }
        DBWriter.addQueueItem(context.getApplicationContext(), items.toArray(new FeedItem[0]));
        post(context.getResources().getQuantityString(R.plurals.added_to_queue_message, items.size(), items.size()));
    }

    private static void undo(Context context, PreviousState previous) {
        Completable.fromAction(() -> SmartPlaylistQueue.restore(context, previous.queue))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(() -> {
                    if (previous.wasPlaying && previous.media != null) {
                        new PlaybackServiceStarter(context, previous.media).callEvenIfRunning(true).start();
                    } else if (previous.media != null
                            && (previous.media.fileExists() || NetworkUtils.isStreamingAllowed())) {
                        PlaybackController.bindToMedia3Service(context, controller -> {
                            controller.pause();
                            controller.setMediaItem(MediaItemAdapter.fromMediaIdStub(previous.media.getId()));
                            controller.prepare();
                        });
                    } else {
                        PlaybackController.bindToMedia3Service(context, MediaController::pause);
                    }
                }, error -> Log.e(TAG, Log.getStackTraceString(error)));
    }

    private static void post(String message) {
        EventBus.getDefault().post(new MessageEvent(message));
    }

    private static class PreviousState {
        private FeedMedia media;
        private boolean wasPlaying;
        private SmartPlaylistQueue.Snapshot queue;
    }
}

package de.danoeh.antennapod.ui.screen.smartplaylist;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import de.danoeh.antennapod.model.playlist.SmartPlaylist;
import de.danoeh.antennapod.storage.database.SmartPlaylistQueue;
import de.danoeh.antennapod.storage.database.SmartPlaylistStore;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class SmartPlaylistAutomationReceiver extends BroadcastReceiver {
    private static final String TAG = "SmartPlaylistAutomation";
    public static final String ACTION_PLAY = "io.github.delve.walruspod.action.PLAY_SMART_PLAYLIST";
    public static final String ACTION_REBUILD = "io.github.delve.walruspod.action.REBUILD_SMART_PLAYLIST";
    public static final String EXTRA_PLAYLIST = "playlist";

    @Override
    public void onReceive(Context context, Intent intent) {
        String name = intent.getStringExtra(EXTRA_PLAYLIST);
        if (!UserPreferences.isSmartPlaylistAutomationEnabled() || name == null) {
            Log.d(TAG, "Ignoring request");
            return;
        }
        if (ACTION_PLAY.equals(intent.getAction())) {
            SmartPlaylistPlayer.playByName(context, name);
        } else if (ACTION_REBUILD.equals(intent.getAction())) {
            Context appContext = context.getApplicationContext();
            PendingResult pendingResult = goAsync();
            Completable.fromAction(() -> {
                SmartPlaylist playlist = SmartPlaylistStore.getPlaylistByName(name);
                if (playlist != null) {
                    SmartPlaylistQueue.rebuild(appContext, playlist);
                }
            })
                    .subscribeOn(Schedulers.io())
                    .doFinally(() -> {
                        if (pendingResult != null) {
                            pendingResult.finish();
                        }
                    })
                    .subscribe(() -> { }, error -> Log.e(TAG, Log.getStackTraceString(error)));
        }
    }
}

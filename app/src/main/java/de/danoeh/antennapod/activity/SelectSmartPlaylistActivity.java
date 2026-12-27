package de.danoeh.antennapod.activity;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.databinding.SubscriptionSelectionActivityBinding;
import de.danoeh.antennapod.model.playlist.SmartPlaylist;
import de.danoeh.antennapod.storage.database.SmartPlaylistStore;
import de.danoeh.antennapod.ui.appstartintent.MainActivityStarter;
import de.danoeh.antennapod.ui.common.ThemeSwitcher;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

import java.util.ArrayList;
import java.util.List;

public class SelectSmartPlaylistActivity extends AppCompatActivity {
    private static final String TAG = "SelectSmartPlaylist";

    private final List<SmartPlaylist> playlists = new ArrayList<>();
    private Disposable disposable;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        setTheme(ThemeSwitcher.getTranslucentTheme(this));
        super.onCreate(savedInstanceState);

        SubscriptionSelectionActivityBinding viewBinding =
                SubscriptionSelectionActivityBinding.inflate(getLayoutInflater());
        setContentView(viewBinding.getRoot());
        setSupportActionBar(viewBinding.toolbar);
        setTitle(R.string.smart_playlist_select);
        viewBinding.transparentBackground.setOnClickListener(v -> finish());
        viewBinding.card.setOnClickListener(null);
        viewBinding.list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        viewBinding.shortcutBtn.setOnClickListener(view -> {
            int position = viewBinding.list.getCheckedItemPosition();
            if (position != ListView.INVALID_POSITION && Intent.ACTION_CREATE_SHORTCUT.equals(
                    getIntent().getAction())) {
                setResult(RESULT_OK, ShortcutManagerCompat.createShortcutResultIntent(this,
                        createShortcut(this, playlists.get(position))));
                finish();
            }
        });

        disposable = Single.fromCallable(SmartPlaylistStore::getPlaylists)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    playlists.addAll(result);
                    List<String> names = new ArrayList<>();
                    for (SmartPlaylist playlist : result) {
                        names.add(playlist.getName());
                    }
                    viewBinding.list.setAdapter(new ArrayAdapter<>(this,
                            R.layout.simple_list_item_multiple_choice_on_start, names));
                }, error -> Log.e(TAG, Log.getStackTraceString(error)));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (disposable != null) {
            disposable.dispose();
        }
    }

    @NonNull
    public static ShortcutInfoCompat createShortcut(@NonNull Context context, @NonNull SmartPlaylist playlist) {
        Intent intent = new Intent(context, MainActivity.class);
        intent.setAction(Intent.ACTION_MAIN);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra(MainActivityStarter.EXTRA_SMART_PLAYLIST_ID, playlist.getId());
        return new ShortcutInfoCompat.Builder(context, "smart-playlist-" + playlist.getId())
                .setShortLabel(playlist.getName())
                .setLongLabel(playlist.getName())
                .setIntent(intent)
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_playlist))
                .build();
    }
}

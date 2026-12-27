package de.danoeh.antennapod.ui.screen.smartplaylist;

import android.content.DialogInterface;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.activity.MainActivity;
import de.danoeh.antennapod.activity.SelectSmartPlaylistActivity;
import de.danoeh.antennapod.databinding.SmartPlaylistsFragmentBinding;
import de.danoeh.antennapod.event.FeedListUpdateEvent;
import de.danoeh.antennapod.event.SmartPlaylistsChangedEvent;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.playlist.SmartPlaylist;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.storage.database.SmartPlaylistPicker;
import de.danoeh.antennapod.storage.database.SmartPlaylistStore;
import de.danoeh.antennapod.ui.common.ConfirmationDialog;
import de.danoeh.antennapod.ui.common.EmptyViewHandler;
import de.danoeh.antennapod.ui.common.LiftOnScrollListener;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SmartPlaylistsFragment extends Fragment {
    public static final String TAG = "SmartPlaylistsFragment";
    private static final String KEY_UP_ARROW = "up_arrow";

    private final List<SmartPlaylist> playlists = new ArrayList<>();
    private SmartPlaylistsFragmentBinding viewBinding;
    private SmartPlaylistListAdapter adapter;
    private EmptyViewHandler emptyView;
    private Disposable disposable;
    private boolean displayUpArrow;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        viewBinding = SmartPlaylistsFragmentBinding.inflate(inflater, container, false);
        displayUpArrow = getParentFragmentManager().getBackStackEntryCount() != 0;
        if (savedInstanceState != null) {
            displayUpArrow = savedInstanceState.getBoolean(KEY_UP_ARROW);
        }
        ((MainActivity) requireActivity()).setupToolbarToggle(viewBinding.toolbar, displayUpArrow);

        adapter = new SmartPlaylistListAdapter(R.drawable.ic_play_24dp, R.string.play_label, true) {
            @Override
            void onItemClick(int position) {
                ((MainActivity) requireActivity()).loadChildFragment(
                        SmartPlaylistPreviewFragment.newInstance(playlists.get(position)));
            }

            @Override
            void onPrimaryClick(int position) {
                SmartPlaylistPlayer.playById(requireContext(), playlists.get(position).getId());
            }

            @Override
            void onMoreClick(View anchor, int position) {
                showMenu(anchor, playlists.get(position));
            }

            @Override
            void onItemMoved(int from, int to) {
                Collections.swap(playlists, from, to);
            }

            @Override
            void onMoveFinished() {
                List<Long> ids = new ArrayList<>();
                for (SmartPlaylist playlist : playlists) {
                    ids.add(playlist.getId());
                }
                SmartPlaylistStore.setOrder(ids);
            }
        };
        viewBinding.playlistsList.setLayoutManager(new LinearLayoutManager(getContext()));
        viewBinding.playlistsList.addOnScrollListener(new LiftOnScrollListener(viewBinding.appbar));
        adapter.attachTo(viewBinding.playlistsList);

        emptyView = new EmptyViewHandler(getContext());
        emptyView.attachToRecyclerView(viewBinding.playlistsList);
        emptyView.setIcon(R.drawable.ic_filter);
        emptyView.setTitle(R.string.smart_playlists_empty_title);
        emptyView.setMessage(R.string.smart_playlists_empty_message);
        emptyView.hide();

        viewBinding.addPlaylistButton.setOnClickListener(v -> openEditor(null));
        return viewBinding.getRoot();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putBoolean(KEY_UP_ARROW, displayUpArrow);
        super.onSaveInstanceState(outState);
    }

    @Override
    public void onStart() {
        super.onStart();
        EventBus.getDefault().register(this);
        loadPlaylists();
    }

    @Override
    public void onStop() {
        super.onStop();
        EventBus.getDefault().unregister(this);
        if (disposable != null) {
            disposable.dispose();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        viewBinding = null;
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onPlaylistsChanged(SmartPlaylistsChangedEvent event) {
        loadPlaylists();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onFeedListChanged(FeedListUpdateEvent event) {
        loadPlaylists();
    }

    private void openEditor(@Nullable SmartPlaylist playlist) {
        ((MainActivity) requireActivity()).loadChildFragment(SmartPlaylistEditFragment.newInstance(playlist));
    }

    private void showMenu(View anchor, SmartPlaylist playlist) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.inflate(R.menu.smart_playlist_context);
        menu.getMenu().findItem(R.id.shortcut_item).setVisible(
                ShortcutManagerCompat.isRequestPinShortcutSupported(requireContext()));
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.add_to_queue_item) {
                addToQueue(playlist);
            } else if (item.getItemId() == R.id.edit_item) {
                openEditor(playlist);
            } else if (item.getItemId() == R.id.duplicate_item) {
                SmartPlaylist copy = new SmartPlaylist(playlist);
                copy.setId(0);
                copy.setDefault(false);
                copy.setName(getUnusedCopyName(playlist.getName()));
                SmartPlaylistStore.save(copy);
            } else if (item.getItemId() == R.id.shortcut_item) {
                ShortcutManagerCompat.requestPinShortcut(requireContext(),
                        SelectSmartPlaylistActivity.createShortcut(requireContext(), playlist), null);
            } else if (item.getItemId() == R.id.delete_item) {
                confirmDelete(playlist);
            }
            return true;
        });
        menu.show();
    }

    private String getUnusedCopyName(String name) {
        String copyName = getString(R.string.smart_playlist_copy_name, name);
        for (SmartPlaylist playlist : playlists) {
            if (playlist.getName().equalsIgnoreCase(copyName)) {
                return getUnusedCopyName(copyName);
            }
        }
        return copyName;
    }

    private void addToQueue(SmartPlaylist playlist) {
        Single.fromCallable(() -> SmartPlaylistPicker.pick(playlist))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    if (getContext() != null) {
                        SmartPlaylistPlayer.addToQueue(getContext(), result.getItems());
                    }
                }, error -> Log.e(TAG, Log.getStackTraceString(error)));
    }

    private void confirmDelete(SmartPlaylist playlist) {
        new ConfirmationDialog(requireContext(), R.string.delete_label,
                getString(R.string.smart_playlist_delete_confirmation, playlist.getName())) {
            @Override
            public void onConfirmButtonPressed(DialogInterface dialog) {
                SmartPlaylistStore.delete(playlist.getId());
            }
        }.createNewDialog().show();
    }

    private void loadPlaylists() {
        if (disposable != null) {
            disposable.dispose();
        }
        disposable = Single.fromCallable(() -> {
            List<SmartPlaylist> loaded = SmartPlaylistStore.getPlaylists();
            List<Feed> feeds = DBReader.getFeedList();
            SmartPlaylistRuleFormatter formatter = new SmartPlaylistRuleFormatter(requireContext(), feeds);
            List<SmartPlaylistListAdapter.Row> rows = new ArrayList<>();
            for (SmartPlaylist playlist : loaded) {
                String title = playlist.isDefault()
                        ? playlist.getName() + " · " + getString(R.string.smart_playlist_default_marker)
                        : playlist.getName();
                rows.add(new SmartPlaylistListAdapter.Row(title, formatter.format(playlist),
                        SmartPlaylistPicker.hasUnavailableRule(playlist, feeds)));
            }
            return new Loaded(loaded, rows);
        })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    playlists.clear();
                    playlists.addAll(result.playlists);
                    adapter.setRows(result.rows);
                    emptyView.updateAdapter(adapter);
                }, error -> Log.e(TAG, Log.getStackTraceString(error)));
    }

    private static class Loaded {
        private final List<SmartPlaylist> playlists;
        private final List<SmartPlaylistListAdapter.Row> rows;

        Loaded(List<SmartPlaylist> playlists, List<SmartPlaylistListAdapter.Row> rows) {
            this.playlists = playlists;
            this.rows = rows;
        }
    }
}

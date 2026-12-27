package de.danoeh.antennapod.ui.screen.smartplaylist;

import android.os.Bundle;
import android.util.Log;
import android.view.ContextMenu;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.activity.MainActivity;
import de.danoeh.antennapod.databinding.SmartPlaylistPreviewFragmentBinding;
import de.danoeh.antennapod.event.SmartPlaylistsChangedEvent;
import de.danoeh.antennapod.model.playlist.SmartPlaylist;
import de.danoeh.antennapod.model.playlist.SmartPlaylistResult;
import de.danoeh.antennapod.storage.database.SmartPlaylistPicker;
import de.danoeh.antennapod.storage.database.SmartPlaylistStore;
import de.danoeh.antennapod.ui.common.Converter;
import de.danoeh.antennapod.ui.episodeslist.EpisodeItemListAdapter;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

public class SmartPlaylistPreviewFragment extends Fragment {
    private static final String TAG = "SmartPlaylistPreview";
    private static final String ARGUMENT_PLAYLIST_ID = "playlist_id";
    private static final String ARGUMENT_NAME = "name";

    private SmartPlaylistPreviewFragmentBinding viewBinding;
    private EpisodeItemListAdapter adapter;
    private Disposable disposable;
    private SmartPlaylist playlist;
    private SmartPlaylistResult result;

    public static SmartPlaylistPreviewFragment newInstance(@NonNull SmartPlaylist playlist) {
        SmartPlaylistPreviewFragment fragment = new SmartPlaylistPreviewFragment();
        Bundle arguments = new Bundle();
        arguments.putLong(ARGUMENT_PLAYLIST_ID, playlist.getId());
        arguments.putString(ARGUMENT_NAME, playlist.getName());
        fragment.setArguments(arguments);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        viewBinding = SmartPlaylistPreviewFragmentBinding.inflate(inflater, container, false);
        ((MainActivity) requireActivity()).setupToolbarToggle(viewBinding.toolbar, true);
        viewBinding.toolbar.setTitle(requireArguments().getString(ARGUMENT_NAME));
        viewBinding.toolbar.inflateMenu(R.menu.smart_playlist_preview);
        viewBinding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.refresh_item) {
                loadPreview();
                return true;
            } else if (item.getItemId() == R.id.edit_item) {
                if (playlist != null) {
                    ((MainActivity) requireActivity()).loadChildFragment(
                            SmartPlaylistEditFragment.newInstance(playlist));
                }
                return true;
            }
            return false;
        });
        adapter = new EpisodeItemListAdapter(requireActivity()) {
            @Override
            public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
            }
        };
        viewBinding.recyclerView.setAdapter(adapter);
        viewBinding.playButton.setOnClickListener(v -> {
            if (result != null) {
                SmartPlaylistPlayer.play(requireContext(), playlist, result.getItems());
            }
        });
        viewBinding.addToQueueButton.setOnClickListener(v -> {
            if (result != null) {
                SmartPlaylistPlayer.addToQueue(requireContext(), result.getItems());
            }
        });
        EventBus.getDefault().register(this);
        loadPreview();
        return viewBinding.getRoot();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        EventBus.getDefault().unregister(this);
        if (disposable != null) {
            disposable.dispose();
        }
        viewBinding = null;
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onPlaylistsChanged(SmartPlaylistsChangedEvent event) {
        loadPreview();
    }

    private void loadPreview() {
        if (disposable != null) {
            disposable.dispose();
        }
        result = null;
        viewBinding.progressBar.setVisibility(View.VISIBLE);
        viewBinding.playButton.setEnabled(false);
        viewBinding.addToQueueButton.setEnabled(false);
        long playlistId = requireArguments().getLong(ARGUMENT_PLAYLIST_ID);
        disposable = Maybe.fromCallable(() -> SmartPlaylistStore.getPlaylist(playlistId))
                .doOnSuccess(loaded -> playlist = loaded)
                .map(SmartPlaylistPicker::pick)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(this::showPreview, error -> Log.e(TAG, Log.getStackTraceString(error)),
                        () -> viewBinding.progressBar.setVisibility(View.GONE));
    }

    private void showPreview(SmartPlaylistResult newResult) {
        result = newResult;
        viewBinding.progressBar.setVisibility(View.GONE);
        viewBinding.toolbar.setTitle(playlist.getName());
        adapter.updateItems(newResult.getItems());
        int numItems = newResult.getItems().size();
        viewBinding.playButton.setEnabled(numItems > 0);
        viewBinding.addToQueueButton.setEnabled(numItems > 0);
        viewBinding.summaryLabel.setText(numItems == 0 ? getString(R.string.smart_playlist_preview_empty)
                : getString(R.string.smart_playlist_preview_summary,
                        getResources().getQuantityString(R.plurals.num_episodes, numItems, numItems),
                        Converter.getDurationStringLocalized(requireContext(), newResult.getTotalDuration())));
        String warning = "";
        if (!newResult.getUnavailableRules().isEmpty()) {
            warning = getString(R.string.smart_playlist_rule_unavailable);
        }
        int numUnknownLength = newResult.getNumUnknownLengthSkipped();
        if (numUnknownLength > 0) {
            warning += (warning.isEmpty() ? "" : "\n") + getResources().getQuantityString(
                    R.plurals.smart_playlist_unknown_length, numUnknownLength, numUnknownLength);
        }
        viewBinding.warningLabel.setText(warning);
        viewBinding.warningLabel.setVisibility(warning.isEmpty() ? View.GONE : View.VISIBLE);
    }
}

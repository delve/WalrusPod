package de.danoeh.antennapod.ui.screen.smartplaylist;

import android.content.DialogInterface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.activity.MainActivity;
import de.danoeh.antennapod.databinding.SmartPlaylistEditFragmentBinding;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedPreferences;
import de.danoeh.antennapod.model.playlist.SmartPlaylist;
import de.danoeh.antennapod.model.playlist.SmartPlaylistResult;
import de.danoeh.antennapod.model.playlist.SmartPlaylistRule;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.storage.database.NavDrawerData;
import de.danoeh.antennapod.storage.database.SmartPlaylistPicker;
import de.danoeh.antennapod.storage.database.SmartPlaylistStore;
import de.danoeh.antennapod.ui.common.ConfirmationDialog;
import de.danoeh.antennapod.ui.common.Converter;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

public class SmartPlaylistEditFragment extends Fragment {
    private static final String TAG = "SmartPlaylistEdit";
    private static final String KEY_PLAYLIST = "playlist";
    private static final String KEY_CHANGED = "changed";
    private static final int PREVIEW_DELAY_MS = 200;

    private SmartPlaylistEditFragmentBinding viewBinding;
    private SmartPlaylistListAdapter adapter;
    private OnBackPressedCallback backPressedCallback;
    private SmartPlaylist playlist;
    private boolean changed = false;
    private final List<Feed> allFeeds = new ArrayList<>();
    private final List<Feed> feeds = new ArrayList<>();
    private final List<String> tags = new ArrayList<>();
    private final Set<String> otherNames = new HashSet<>();
    private SmartPlaylistResult preview;
    private Disposable choicesDisposable;
    private Disposable previewDisposable;

    public static SmartPlaylistEditFragment newInstance(@Nullable SmartPlaylist playlist) {
        SmartPlaylistEditFragment fragment = new SmartPlaylistEditFragment();
        SmartPlaylist edited = playlist != null ? new SmartPlaylist(playlist) : new SmartPlaylist();
        if (playlist == null) {
            edited.getRules().add(new SmartPlaylistRule());
        }
        Bundle arguments = new Bundle();
        arguments.putSerializable(KEY_PLAYLIST, edited);
        fragment.setArguments(arguments);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        viewBinding = SmartPlaylistEditFragmentBinding.inflate(inflater, container, false);
        Bundle state = savedInstanceState != null ? savedInstanceState : requireArguments();
        playlist = new SmartPlaylist((SmartPlaylist) state.getSerializable(KEY_PLAYLIST));
        changed = state.getBoolean(KEY_CHANGED, false);

        ((MainActivity) requireActivity()).setupToolbarToggle(viewBinding.toolbar, true);
        viewBinding.toolbar.setNavigationOnClickListener(
                v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());
        viewBinding.toolbar.setTitle(playlist.getId() == 0
                ? R.string.smart_playlist_add : R.string.smart_playlist_edit);
        viewBinding.toolbar.inflateMenu(R.menu.smart_playlist_edit);
        viewBinding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.save_item) {
                save();
                return true;
            }
            return false;
        });

        adapter = new SmartPlaylistListAdapter(R.drawable.ic_delete, R.string.smart_playlist_remove_rule, false) {
            @Override
            void onItemClick(int position) {
                editRule(position);
            }

            @Override
            void onPrimaryClick(int position) {
                playlist.getRules().remove(position);
                onRulesChanged();
            }

            @Override
            void onItemMoved(int from, int to) {
                Collections.swap(playlist.getRules(), from, to);
            }

            @Override
            void onMoveFinished() {
                onRulesChanged();
            }
        };
        viewBinding.rulesList.setLayoutManager(new LinearLayoutManager(getContext()));
        adapter.attachTo(viewBinding.rulesList);
        viewBinding.addRuleButton.setOnClickListener(v -> addRule());
        viewBinding.previewLabel.setOnClickListener(v -> showPreviewedEpisodes());
        showValues();

        backPressedCallback = new OnBackPressedCallback(changed) {
            @Override
            public void handleOnBackPressed() {
                confirmDiscard();
            }
        };
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), backPressedCallback);
        loadChoices();
        return viewBinding.getRoot();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putSerializable(KEY_PLAYLIST, playlist);
        outState.putBoolean(KEY_CHANGED, changed);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (choicesDisposable != null) {
            choicesDisposable.dispose();
        }
        if (previewDisposable != null) {
            previewDisposable.dispose();
        }
        viewBinding = null;
    }

    private void showValues() {
        viewBinding.nameInput.setText(playlist.getName());
        viewBinding.timeLimitInput.setText(playlist.getTimeLimitMinutes() > 0
                ? String.format(Locale.US, "%d", playlist.getTimeLimitMinutes()) : "");
        viewBinding.autoDownloadCheckbox.setChecked(playlist.isAutoDownload());
        viewBinding.defaultCheckbox.setChecked(playlist.isDefault());
        viewBinding.rebuildAtEndCheckbox.setChecked(playlist.isRebuildWhenQueueEnds());
        viewBinding.rebuildOnRefreshCheckbox.setChecked(playlist.isRebuildOnRefresh());
        updateDefaultOptions();

        viewBinding.nameInput.addTextChangedListener(new AfterTextChanged(() -> {
            playlist.setName(viewBinding.nameInput.getText().toString().trim());
            viewBinding.nameLayout.setError(null);
            markChanged();
        }));
        viewBinding.timeLimitInput.addTextChangedListener(new AfterTextChanged(() -> {
            playlist.setTimeLimitMinutes(SmartPlaylistRuleDialog.parseNumber(viewBinding.timeLimitInput));
            markChanged();
            loadPreview();
        }));
        viewBinding.autoDownloadCheckbox.setOnCheckedChangeListener((button, isChecked) -> {
            playlist.setAutoDownload(isChecked);
            markChanged();
        });
        viewBinding.defaultCheckbox.setOnCheckedChangeListener((button, isChecked) -> {
            playlist.setDefault(isChecked);
            updateDefaultOptions();
            markChanged();
        });
        viewBinding.rebuildAtEndCheckbox.setOnCheckedChangeListener((button, isChecked) -> {
            playlist.setRebuildWhenQueueEnds(isChecked);
            markChanged();
        });
        viewBinding.rebuildOnRefreshCheckbox.setOnCheckedChangeListener((button, isChecked) -> {
            playlist.setRebuildOnRefresh(isChecked);
            markChanged();
        });
    }

    private void updateDefaultOptions() {
        viewBinding.rebuildAtEndCheckbox.setEnabled(playlist.isDefault());
        viewBinding.rebuildOnRefreshCheckbox.setEnabled(playlist.isDefault());
    }

    private void markChanged() {
        changed = true;
        if (backPressedCallback != null) {
            backPressedCallback.setEnabled(true);
        }
    }

    private void addRule() {
        new SmartPlaylistRuleDialog(requireContext(), new SmartPlaylistRule(), feeds, tags, rule -> {
            playlist.getRules().add(rule);
            onRulesChanged();
        }).show();
    }

    private void editRule(int position) {
        SmartPlaylistRule original = playlist.getRules().get(position);
        new SmartPlaylistRuleDialog(requireContext(), original, feeds, tags, rule -> {
            int currentPosition = playlist.getRules().indexOf(original);
            if (currentPosition >= 0) {
                playlist.getRules().set(currentPosition, rule);
                onRulesChanged();
            }
        }).show();
    }

    private void onRulesChanged() {
        markChanged();
        showRules();
        loadPreview();
    }

    private void showRules() {
        SmartPlaylistRuleFormatter formatter = new SmartPlaylistRuleFormatter(requireContext(), allFeeds);
        List<SmartPlaylistListAdapter.Row> rows = new ArrayList<>();
        for (SmartPlaylistRule rule : playlist.getRules()) {
            rows.add(new SmartPlaylistListAdapter.Row(formatter.format(rule), "",
                    SmartPlaylistPicker.isUnavailable(rule, allFeeds)));
        }
        adapter.setRows(rows);
    }

    private void loadChoices() {
        choicesDisposable = Single.fromCallable(() -> {
            Choices choices = new Choices();
            choices.feeds = DBReader.getFeedList();
            choices.tags = DBReader.getAllTags(Feed.STATE_SUBSCRIBED);
            choices.playlists = SmartPlaylistStore.getPlaylists();
            return choices;
        })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(choices -> {
                    allFeeds.clear();
                    allFeeds.addAll(choices.feeds);
                    feeds.clear();
                    for (Feed feed : choices.feeds) {
                        if (feed.getState() == Feed.STATE_SUBSCRIBED) {
                            feeds.add(feed);
                        }
                    }
                    tags.clear();
                    for (NavDrawerData.TagItem tag : choices.tags) {
                        if (!FeedPreferences.TAG_ROOT.equals(tag.getTitle())) {
                            tags.add(tag.getTitle());
                        }
                    }
                    otherNames.clear();
                    for (SmartPlaylist other : choices.playlists) {
                        if (other.getId() != playlist.getId()) {
                            otherNames.add(other.getName().toLowerCase(Locale.ROOT));
                        }
                    }
                    showRules();
                    loadPreview();
                }, error -> Log.e(TAG, Log.getStackTraceString(error)));
    }

    private void loadPreview() {
        if (previewDisposable != null) {
            previewDisposable.dispose();
        }
        SmartPlaylist snapshot = new SmartPlaylist(playlist);
        previewDisposable = Single.timer(PREVIEW_DELAY_MS, TimeUnit.MILLISECONDS, Schedulers.io())
                .map(ignored -> SmartPlaylistPicker.pick(snapshot))
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    preview = result;
                    int numItems = result.getItems().size();
                    viewBinding.previewLabel.setText(numItems == 0 ? getString(R.string.smart_playlist_preview_empty)
                            : getString(R.string.smart_playlist_preview_summary,
                                    getResources().getQuantityString(R.plurals.num_episodes, numItems, numItems),
                                    Converter.getDurationStringLocalized(requireContext(),
                                            result.getTotalDuration())));
                }, error -> Log.e(TAG, Log.getStackTraceString(error)));
    }

    private void showPreviewedEpisodes() {
        if (preview == null || preview.getItems().isEmpty()) {
            return;
        }
        List<String> titles = new ArrayList<>();
        for (FeedItem item : preview.getItems()) {
            titles.add(item.getTitle());
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(viewBinding.previewLabel.getText())
                .setItems(titles.toArray(new String[0]), null)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void save() {
        if (playlist.getName().isEmpty()) {
            showNameError(R.string.smart_playlist_name_missing);
            return;
        } else if (otherNames.contains(playlist.getName().toLowerCase(Locale.ROOT))) {
            showNameError(R.string.smart_playlist_name_taken);
            return;
        }
        SmartPlaylistStore.save(playlist);
        close();
    }

    private void showNameError(int message) {
        viewBinding.nameLayout.setError(getString(message));
        viewBinding.scrollView.smoothScrollTo(0, 0);
        viewBinding.nameInput.requestFocus();
    }

    private void confirmDiscard() {
        new ConfirmationDialog(requireContext(), R.string.smart_playlist_discard,
                R.string.smart_playlist_discard_changes) {
            @Override
            public void onConfirmButtonPressed(DialogInterface dialog) {
                close();
            }
        }.createNewDialog().show();
    }

    private void close() {
        backPressedCallback.setEnabled(false);
        getParentFragmentManager().popBackStack();
    }

    private static class Choices {
        private List<Feed> feeds;
        private List<NavDrawerData.TagItem> tags;
        private List<SmartPlaylist> playlists;
    }

    private static class AfterTextChanged implements TextWatcher {
        private final Runnable callback;

        AfterTextChanged(Runnable callback) {
            this.callback = callback;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }

        @Override
        public void afterTextChanged(Editable s) {
            callback.run();
        }
    }
}

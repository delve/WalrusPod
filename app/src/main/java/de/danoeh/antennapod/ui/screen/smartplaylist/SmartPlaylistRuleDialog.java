package de.danoeh.antennapod.ui.screen.smartplaylist;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import androidx.annotation.NonNull;
import androidx.core.util.Consumer;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.databinding.SmartPlaylistRuleDialogBinding;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.playlist.SmartPlaylistRule;

import java.util.ArrayList;
import java.util.List;

public class SmartPlaylistRuleDialog {
    private final Context context;
    private final SmartPlaylistRule rule;
    private final List<Feed> feeds;
    private final List<String> tags;
    private final Consumer<SmartPlaylistRule> onConfirmed;
    private final SmartPlaylistRuleDialogBinding viewBinding;

    public SmartPlaylistRuleDialog(@NonNull Context context, @NonNull SmartPlaylistRule rule, @NonNull List<Feed> feeds,
                                   @NonNull List<String> tags, @NonNull Consumer<SmartPlaylistRule> onConfirmed) {
        this.context = context;
        this.rule = new SmartPlaylistRule(rule);
        this.feeds = feeds;
        this.tags = tags;
        this.onConfirmed = onConfirmed;
        viewBinding = SmartPlaylistRuleDialogBinding.inflate(LayoutInflater.from(context));
    }

    public void show() {
        setChoices(viewBinding.sourceSpinner, List.of(context.getString(R.string.smart_playlist_source_all),
                context.getString(R.string.smart_playlist_source_feed),
                context.getString(R.string.smart_playlist_source_tag)));
        setChoices(viewBinding.orderSpinner, List.of(context.getString(R.string.smart_playlist_order_newest),
                context.getString(R.string.smart_playlist_order_oldest),
                context.getString(R.string.smart_playlist_order_random)));
        setChoices(viewBinding.mediaKindSpinner, List.of(context.getString(R.string.smart_playlist_media_any),
                context.getString(R.string.smart_playlist_media_audio),
                context.getString(R.string.smart_playlist_media_video)));

        viewBinding.sourceSpinner.setSelection(rule.getSource().ordinal());
        viewBinding.sourceSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                showSourceDetails(SmartPlaylistRule.Source.values()[position]);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        showSourceDetails(rule.getSource());
        viewBinding.orderSpinner.setSelection(rule.getOrder().ordinal());
        viewBinding.mediaKindSpinner.setSelection(rule.getMediaKind().ordinal());
        boolean takeAll = rule.getCount() == SmartPlaylistRule.COUNT_ALL;
        viewBinding.countInput.setText(String.valueOf(takeAll ? SmartPlaylistRule.DEFAULT_COUNT : rule.getCount()));
        viewBinding.countInput.setEnabled(!takeAll);
        viewBinding.allCheckbox.setChecked(takeAll);
        viewBinding.allCheckbox.setOnCheckedChangeListener(
                (button, isChecked) -> viewBinding.countInput.setEnabled(!isChecked));
        viewBinding.downloadedCheckbox.setChecked(rule.isDownloadedOnly());
        viewBinding.favoritesCheckbox.setChecked(rule.isFavoritesOnly());
        viewBinding.inProgressCheckbox.setChecked(rule.isInProgressOnly());
        viewBinding.maxAgeInput.setText(rule.getMaxAgeDays() > 0 ? String.valueOf(rule.getMaxAgeDays()) : "");
        viewBinding.titleWordsInput.setText(rule.getTitleWords());

        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.smart_playlist_edit_rule)
                .setView(viewBinding.getRoot())
                .setPositiveButton(android.R.string.ok, (dialog, which) -> confirm())
                .setNegativeButton(R.string.cancel_label, null)
                .show();
    }

    private void showSourceDetails(SmartPlaylistRule.Source source) {
        List<String> labels = new ArrayList<>();
        int selected = 0;
        if (source == SmartPlaylistRule.Source.FEED) {
            for (int i = 0; i < feeds.size(); i++) {
                labels.add(feeds.get(i).getTitle());
                if (feeds.get(i).getId() == rule.getFeedId()) {
                    selected = i;
                }
            }
        } else if (source == SmartPlaylistRule.Source.TAG) {
            for (int i = 0; i < tags.size(); i++) {
                labels.add(SmartPlaylistRuleFormatter.getTagLabel(context, tags.get(i)));
                if (tags.get(i).equals(rule.getTag())) {
                    selected = i;
                }
            }
        }
        setChoices(viewBinding.sourceDetailSpinner, labels);
        viewBinding.sourceDetailSpinner.setSelection(selected);
        viewBinding.sourceDetailSpinner.setVisibility(
                source == SmartPlaylistRule.Source.ALL ? View.GONE : View.VISIBLE);
    }

    private void confirm() {
        int detail = viewBinding.sourceDetailSpinner.getSelectedItemPosition();
        switch (SmartPlaylistRule.Source.values()[viewBinding.sourceSpinner.getSelectedItemPosition()]) {
            case FEED:
                if (detail >= 0 && detail < feeds.size()) {
                    rule.setSourceFeed(feeds.get(detail).getId());
                }
                break;
            case TAG:
                if (detail >= 0 && detail < tags.size()) {
                    rule.setSourceTag(tags.get(detail));
                }
                break;
            default:
                rule.setSourceAll();
                break;
        }
        rule.setOrder(SmartPlaylistRule.Order.values()[viewBinding.orderSpinner.getSelectedItemPosition()]);
        rule.setMediaKind(SmartPlaylistRule.MediaKind.values()[
                viewBinding.mediaKindSpinner.getSelectedItemPosition()]);
        rule.setCount(viewBinding.allCheckbox.isChecked() ? SmartPlaylistRule.COUNT_ALL
                : Math.max(1, parseNumber(viewBinding.countInput)));
        rule.setDownloadedOnly(viewBinding.downloadedCheckbox.isChecked());
        rule.setFavoritesOnly(viewBinding.favoritesCheckbox.isChecked());
        rule.setInProgressOnly(viewBinding.inProgressCheckbox.isChecked());
        rule.setMaxAgeDays(parseNumber(viewBinding.maxAgeInput));
        rule.setTitleWords(viewBinding.titleWordsInput.getText().toString().trim());
        onConfirmed.accept(rule);
    }

    private void setChoices(Spinner spinner, List<String> labels) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
    }

    static int parseNumber(EditText input) {
        try {
            return Integer.parseInt(input.getText().toString().trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}

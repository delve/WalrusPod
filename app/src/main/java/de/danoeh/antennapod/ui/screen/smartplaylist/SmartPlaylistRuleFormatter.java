package de.danoeh.antennapod.ui.screen.smartplaylist;

import android.content.Context;
import android.text.TextUtils;
import androidx.annotation.NonNull;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedPreferences;
import de.danoeh.antennapod.model.playlist.SmartPlaylist;
import de.danoeh.antennapod.model.playlist.SmartPlaylistRule;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class SmartPlaylistRuleFormatter {
    private final Context context;
    private final Map<Long, String> feedTitles = new HashMap<>();

    public SmartPlaylistRuleFormatter(@NonNull Context context, @NonNull List<Feed> feeds) {
        this.context = context;
        for (Feed feed : feeds) {
            feedTitles.put(feed.getId(), feed.getTitle());
        }
    }

    @NonNull
    public String format(@NonNull SmartPlaylist playlist) {
        List<String> rules = new ArrayList<>();
        for (SmartPlaylistRule rule : playlist.getRules()) {
            rules.add(format(rule));
        }
        return TextUtils.join("\n", rules);
    }

    @NonNull
    public String format(@NonNull SmartPlaylistRule rule) {
        List<String> parts = new ArrayList<>();
        parts.add(formatSentence(rule));
        if (rule.isDownloadedOnly()) {
            parts.add(context.getString(R.string.smart_playlist_filter_downloaded));
        }
        if (rule.isFavoritesOnly()) {
            parts.add(context.getString(R.string.smart_playlist_filter_favorites));
        }
        if (rule.isInProgressOnly()) {
            parts.add(context.getString(R.string.smart_playlist_filter_in_progress));
        }
        if (rule.getMediaKind() == SmartPlaylistRule.MediaKind.AUDIO) {
            parts.add(context.getString(R.string.smart_playlist_filter_audio));
        } else if (rule.getMediaKind() == SmartPlaylistRule.MediaKind.VIDEO) {
            parts.add(context.getString(R.string.smart_playlist_filter_video));
        }
        if (rule.getMaxAgeDays() > 0) {
            parts.add(context.getResources().getQuantityString(R.plurals.smart_playlist_filter_max_age,
                    rule.getMaxAgeDays(), rule.getMaxAgeDays()));
        }
        if (!rule.getTitleWords().isEmpty()) {
            parts.add(context.getString(R.string.smart_playlist_filter_title_words, rule.getTitleWords()));
        }
        return TextUtils.join(" · ", parts);
    }

    private String formatSentence(SmartPlaylistRule rule) {
        String source = formatSource(rule);
        if (rule.getCount() == SmartPlaylistRule.COUNT_ALL) {
            return switch (rule.getOrder()) {
                case OLDEST -> context.getString(R.string.smart_playlist_sentence_all_oldest, source);
                case RANDOM -> context.getString(R.string.smart_playlist_sentence_all_random, source);
                default -> context.getString(R.string.smart_playlist_sentence_all_newest, source);
            };
        }
        return switch (rule.getOrder()) {
            case OLDEST -> context.getString(R.string.smart_playlist_sentence_oldest, rule.getCount(), source);
            case RANDOM -> context.getString(R.string.smart_playlist_sentence_random, rule.getCount(), source);
            default -> context.getString(R.string.smart_playlist_sentence_newest, rule.getCount(), source);
        };
    }

    private String formatSource(SmartPlaylistRule rule) {
        switch (rule.getSource()) {
            case FEED:
                String title = feedTitles.get(rule.getFeedId());
                return title != null ? title : context.getString(R.string.smart_playlist_source_missing);
            case TAG:
                return context.getString(R.string.smart_playlist_source_tag_name, getTagLabel(context, rule.getTag()));
            default:
                return context.getString(R.string.smart_playlist_source_all).toLowerCase(Locale.getDefault());
        }
    }

    static String getTagLabel(Context context, String tag) {
        return FeedPreferences.TAG_UNTAGGED.equals(tag) ? context.getString(R.string.tag_untagged) : tag;
    }
}

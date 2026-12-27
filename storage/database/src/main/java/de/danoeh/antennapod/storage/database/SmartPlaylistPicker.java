package de.danoeh.antennapod.storage.database;

import android.database.DatabaseUtils;
import android.text.TextUtils;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedItemFilter;
import de.danoeh.antennapod.model.feed.FeedPreferences;
import de.danoeh.antennapod.model.playlist.SmartPlaylist;
import de.danoeh.antennapod.model.playlist.SmartPlaylistResult;
import de.danoeh.antennapod.model.playlist.SmartPlaylistRule;
import de.danoeh.antennapod.storage.database.mapper.FeedItemCursor;
import de.danoeh.antennapod.storage.database.mapper.FeedItemFilterQuery;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

public class SmartPlaylistPicker {
    private static final String KEY_PUBDATE = PodDBAdapter.TABLE_NAME_FEED_ITEMS + "." + PodDBAdapter.KEY_PUBDATE;
    private static final String KEY_ITEM_ID = PodDBAdapter.TABLE_NAME_FEED_ITEMS + "." + PodDBAdapter.KEY_ID;

    private SmartPlaylistPicker() {
    }

    @NonNull
    public static SmartPlaylistResult pick(@NonNull SmartPlaylist playlist) {
        List<Feed> feeds = getSubscribed(DBReader.getFeedList());
        List<FeedItem> picked = new ArrayList<>();
        Set<Long> pickedIds = new HashSet<>();
        Set<Integer> unavailableRules = new HashSet<>();
        for (int i = 0; i < playlist.getRules().size(); i++) {
            SmartPlaylistRule rule = playlist.getRules().get(i);
            List<Long> feedIds = getFeedIds(rule, feeds);
            if (feedIds != null && feedIds.isEmpty()) {
                unavailableRules.add(i);
                continue;
            }
            int limit = rule.getCount() == SmartPlaylistRule.COUNT_ALL ? -1 : rule.getCount() + pickedIds.size();
            int numPicked = 0;
            for (FeedItem item : loadMatches(rule, feedIds, limit)) {
                if (rule.getCount() != SmartPlaylistRule.COUNT_ALL && numPicked >= rule.getCount()) {
                    break;
                }
                if (pickedIds.add(item.getId())) {
                    picked.add(item);
                    numPicked++;
                }
            }
        }

        int numUnknownLengthSkipped = 0;
        if (playlist.getTimeLimitMinutes() > 0) {
            long timeLeft = TimeUnit.MINUTES.toMillis(playlist.getTimeLimitMinutes());
            List<FeedItem> fitting = new ArrayList<>();
            for (FeedItem item : picked) {
                if (item.getMedia().getDuration() <= 0) {
                    numUnknownLengthSkipped++;
                    continue;
                }
                long duration = SmartPlaylistResult.getRemainingDuration(item);
                if (duration <= timeLeft) {
                    fitting.add(item);
                    timeLeft -= duration;
                }
            }
            picked = fitting;
        }
        DBReader.loadFeedDataOfFeedItemList(picked);
        return new SmartPlaylistResult(picked, unavailableRules, numUnknownLengthSkipped);
    }

    @NonNull
    public static List<FeedItem> getDownloadCandidates() {
        List<FeedItem> candidates = new ArrayList<>();
        for (SmartPlaylist playlist : SmartPlaylistStore.getPlaylists()) {
            if (!playlist.isAutoDownload()) {
                continue;
            }
            for (SmartPlaylistRule rule : new ArrayList<>(playlist.getRules())) {
                if (rule.getOrder() == SmartPlaylistRule.Order.RANDOM) {
                    playlist.getRules().remove(rule);
                }
            }
            for (FeedItem item : pick(playlist).getItems()) {
                if (!item.isDownloaded() && !candidates.contains(item)) {
                    candidates.add(item);
                }
            }
        }
        return candidates;
    }

    public static boolean isUnavailable(@NonNull SmartPlaylistRule rule, @NonNull List<Feed> feeds) {
        List<Long> feedIds = getFeedIds(rule, getSubscribed(feeds));
        return feedIds != null && feedIds.isEmpty();
    }

    public static boolean hasUnavailableRule(@NonNull SmartPlaylist playlist, @NonNull List<Feed> feeds) {
        for (SmartPlaylistRule rule : playlist.getRules()) {
            if (isUnavailable(rule, feeds)) {
                return true;
            }
        }
        return false;
    }

    public static boolean belongsToTag(@NonNull Feed feed, @NonNull String tag) {
        Set<String> tags = feed.getPreferences().getTags();
        if (FeedPreferences.TAG_UNTAGGED.equals(tag)) {
            return tags.isEmpty() || (tags.size() == 1 && tags.contains(FeedPreferences.TAG_ROOT));
        }
        return tags.contains(tag);
    }

    private static List<Feed> getSubscribed(List<Feed> feeds) {
        List<Feed> subscribed = new ArrayList<>();
        for (Feed feed : feeds) {
            if (feed.getState() == Feed.STATE_SUBSCRIBED) {
                subscribed.add(feed);
            }
        }
        return subscribed;
    }

    @Nullable
    private static List<Long> getFeedIds(SmartPlaylistRule rule, List<Feed> feeds) {
        if (rule.getSource() == SmartPlaylistRule.Source.ALL) {
            return null;
        }
        List<Long> feedIds = new ArrayList<>();
        for (Feed feed : feeds) {
            if (rule.getSource() == SmartPlaylistRule.Source.FEED
                    ? feed.getId() == rule.getFeedId() : belongsToTag(feed, rule.getTag())) {
                feedIds.add(feed.getId());
            }
        }
        return feedIds;
    }

    private static List<FeedItem> loadMatches(SmartPlaylistRule rule, @Nullable List<Long> feedIds, int limit) {
        List<String> filters = new ArrayList<>();
        filters.add(FeedItemFilter.UNPLAYED);
        filters.add(FeedItemFilter.HAS_MEDIA);
        if (rule.isDownloadedOnly()) {
            filters.add(FeedItemFilter.DOWNLOADED);
        }
        if (rule.isFavoritesOnly()) {
            filters.add(FeedItemFilter.IS_FAVORITE);
        }
        if (rule.isInProgressOnly()) {
            filters.add(FeedItemFilter.PAUSED);
        }
        StringBuilder where = new StringBuilder(FeedItemFilterQuery.generateFrom(
                new FeedItemFilter(filters.toArray(new String[0]))));
        if (feedIds != null) {
            where.append(" AND ").append(PodDBAdapter.TABLE_NAME_FEED_ITEMS).append(".").append(PodDBAdapter.KEY_FEED)
                    .append(" IN (").append(TextUtils.join(",", feedIds)).append(")");
        }
        if (rule.getMaxAgeDays() > 0) {
            where.append(" AND ").append(KEY_PUBDATE).append(" >= ")
                    .append(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(rule.getMaxAgeDays()));
        }
        for (String word : rule.getTitleWords().trim().split("\\s+")) {
            if (!word.isEmpty()) {
                String escaped = word.replace("!", "!!").replace("%", "!%").replace("_", "!_");
                where.append(" AND ").append(PodDBAdapter.TABLE_NAME_FEED_ITEMS).append(".")
                        .append(PodDBAdapter.KEY_TITLE).append(" LIKE ")
                        .append(DatabaseUtils.sqlEscapeString("%" + escaped + "%")).append(" ESCAPE '!'");
            }
        }
        if (rule.getMediaKind() != SmartPlaylistRule.MediaKind.ANY) {
            String mimeType = PodDBAdapter.TABLE_NAME_FEED_MEDIA + "." + PodDBAdapter.KEY_MIME_TYPE;
            where.append(" AND IFNULL(").append(mimeType).append(", '')")
                    .append(rule.getMediaKind() == SmartPlaylistRule.MediaKind.VIDEO ? "" : " NOT")
                    .append(" LIKE 'video/%'");
        }
        String order = switch (rule.getOrder()) {
            case OLDEST -> KEY_PUBDATE + " ASC, " + KEY_ITEM_ID + " ASC";
            case RANDOM -> "RANDOM()";
            default -> KEY_PUBDATE + " DESC, " + KEY_ITEM_ID + " DESC";
        };
        return loadItems(where.toString(), order, limit);
    }

    static List<FeedItem> loadItems(String where, String order, int limit) {
        PodDBAdapter adapter = PodDBAdapter.getInstance();
        adapter.open();
        List<FeedItem> items = new ArrayList<>();
        try (FeedItemCursor cursor = new FeedItemCursor(adapter.getDatabase().rawQuery(
                PodDBAdapter.SELECT_FEED_ITEMS_AND_MEDIA + " WHERE " + where
                        + " ORDER BY " + order + " LIMIT " + limit, null))) {
            while (cursor.moveToNext()) {
                items.add(cursor.getFeedItem());
            }
        } finally {
            adapter.close();
        }
        return items;
    }
}

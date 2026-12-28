package de.danoeh.antennapod.storage.database;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import androidx.annotation.NonNull;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedItemFilter;
import de.danoeh.antennapod.storage.database.mapper.FeedItemFilterQuery;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;

public class OldestFirstDownloads {
    public static final int DEFAULT_COUNT = 3;

    private OldestFirstDownloads() {
    }

    @NonNull
    public static Map<Long, Integer> getCounts() {
        SQLiteDatabase db = PodDBAdapter.getInstance().open().getDatabase();
        Map<Long, Integer> counts = new HashMap<>();
        try (Cursor cursor = db.query(SmartPlaylistTables.TABLE_NAME_OLDEST_FIRST,
                new String[]{SmartPlaylistTables.KEY_FEED, SmartPlaylistTables.KEY_COUNT},
                null, null, null, null, null)) {
            while (cursor.moveToNext()) {
                counts.put(cursor.getLong(0), cursor.getInt(1));
            }
        }
        return counts;
    }

    public static Future<?> setCount(long feedId, int count) {
        return DBWriter.runOnDbThread(() -> {
            SQLiteDatabase db = PodDBAdapter.getInstance().open().getDatabase();
            if (count <= 0) {
                db.delete(SmartPlaylistTables.TABLE_NAME_OLDEST_FIRST,
                        SmartPlaylistTables.KEY_FEED + "=?", new String[]{String.valueOf(feedId)});
                return;
            }
            ContentValues values = new ContentValues();
            values.put(SmartPlaylistTables.KEY_FEED, feedId);
            values.put(SmartPlaylistTables.KEY_COUNT, count);
            db.insertWithOnConflict(SmartPlaylistTables.TABLE_NAME_OLDEST_FIRST, null, values,
                    SQLiteDatabase.CONFLICT_REPLACE);
        });
    }

    @NonNull
    public static List<FeedItem> getDownloadCandidates() {
        List<FeedItem> candidates = new ArrayList<>();
        for (Map.Entry<Long, Integer> entry : getCounts().entrySet()) {
            int numKept = 0;
            for (FeedItem item : loadUnplayedOldestFirst(entry.getKey())) {
                if (numKept >= entry.getValue()) {
                    break;
                }
                if (item.isDownloaded()) {
                    if (item.getMedia().fileExists()) {
                        numKept++;
                    }
                } else if (item.getFeed().getPreferences().getFilter().shouldAutoDownload(item)) {
                    candidates.add(item);
                    numKept++;
                }
            }
        }
        return candidates;
    }

    private static List<FeedItem> loadUnplayedOldestFirst(long feedId) {
        String where = FeedItemFilterQuery.generateFrom(
                new FeedItemFilter(FeedItemFilter.UNPLAYED, FeedItemFilter.HAS_MEDIA))
                + " AND " + PodDBAdapter.TABLE_NAME_FEED_ITEMS + "." + PodDBAdapter.KEY_FEED + "=" + feedId
                + " AND (" + PodDBAdapter.TABLE_NAME_FEED_ITEMS + "." + PodDBAdapter.KEY_AUTO_DOWNLOAD_ENABLED + "!=0"
                + " OR " + PodDBAdapter.TABLE_NAME_FEED_MEDIA + "." + PodDBAdapter.KEY_DOWNLOAD_DATE + ">0)";
        List<FeedItem> items = SmartPlaylistPicker.loadItems(where, PodDBAdapter.TABLE_NAME_FEED_ITEMS + "."
                + PodDBAdapter.KEY_PUBDATE + " ASC", -1);
        DBReader.loadFeedDataOfFeedItemList(items);
        return items;
    }
}

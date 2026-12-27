package de.danoeh.antennapod.storage.database;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import de.danoeh.antennapod.event.SmartPlaylistsChangedEvent;
import de.danoeh.antennapod.model.playlist.SmartPlaylist;
import de.danoeh.antennapod.model.playlist.SmartPlaylistRule;
import org.greenrobot.eventbus.EventBus;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;

public class SmartPlaylistStore {
    private SmartPlaylistStore() {
    }

    @NonNull
    public static List<SmartPlaylist> getPlaylists() {
        SQLiteDatabase db = PodDBAdapter.getInstance().open().getDatabase();
        List<SmartPlaylist> playlists = new ArrayList<>();
        try (Cursor cursor = db.query(SmartPlaylistTables.TABLE_NAME_PLAYLISTS, null, null, null, null, null,
                SmartPlaylistTables.KEY_POSITION + ", " + SmartPlaylistTables.KEY_ID)) {
            while (cursor.moveToNext()) {
                SmartPlaylist playlist = new SmartPlaylist();
                playlist.setId(getLong(cursor, SmartPlaylistTables.KEY_ID));
                playlist.setName(getString(cursor, SmartPlaylistTables.KEY_NAME));
                playlist.setDefault(getBoolean(cursor, SmartPlaylistTables.KEY_IS_DEFAULT));
                playlist.setRebuildWhenQueueEnds(getBoolean(cursor, SmartPlaylistTables.KEY_REBUILD_AT_END));
                playlist.setRebuildOnRefresh(getBoolean(cursor, SmartPlaylistTables.KEY_REBUILD_ON_REFRESH));
                playlist.setTimeLimitMinutes((int) getLong(cursor, SmartPlaylistTables.KEY_TIME_LIMIT));
                playlist.setAutoDownload(getBoolean(cursor, SmartPlaylistTables.KEY_AUTO_DOWNLOAD));
                playlists.add(playlist);
            }
        }
        for (SmartPlaylist playlist : playlists) {
            loadRules(db, playlist);
        }
        return playlists;
    }

    @Nullable
    public static SmartPlaylist getPlaylist(long id) {
        for (SmartPlaylist playlist : getPlaylists()) {
            if (playlist.getId() == id) {
                return playlist;
            }
        }
        return null;
    }

    @Nullable
    public static SmartPlaylist getPlaylistByName(@NonNull String name) {
        for (SmartPlaylist playlist : getPlaylists()) {
            if (playlist.getName().equalsIgnoreCase(name.trim())) {
                return playlist;
            }
        }
        return null;
    }

    @Nullable
    public static SmartPlaylist getDefaultPlaylist() {
        for (SmartPlaylist playlist : getPlaylists()) {
            if (playlist.isDefault()) {
                return playlist;
            }
        }
        return null;
    }

    public static Future<?> save(@NonNull SmartPlaylist original) {
        SmartPlaylist playlist = new SmartPlaylist(original);
        return write(db -> {
            ContentValues values = new ContentValues();
            values.put(SmartPlaylistTables.KEY_NAME, playlist.getName());
            values.put(SmartPlaylistTables.KEY_IS_DEFAULT, playlist.isDefault());
            values.put(SmartPlaylistTables.KEY_REBUILD_AT_END, playlist.isRebuildWhenQueueEnds());
            values.put(SmartPlaylistTables.KEY_REBUILD_ON_REFRESH, playlist.isRebuildOnRefresh());
            values.put(SmartPlaylistTables.KEY_TIME_LIMIT, playlist.getTimeLimitMinutes());
            values.put(SmartPlaylistTables.KEY_AUTO_DOWNLOAD, playlist.isAutoDownload());
            if (playlist.isDefault()) {
                ContentValues notDefault = new ContentValues();
                notDefault.put(SmartPlaylistTables.KEY_IS_DEFAULT, false);
                db.update(SmartPlaylistTables.TABLE_NAME_PLAYLISTS, notDefault, null, null);
            }
            if (playlist.getId() == 0) {
                values.put(SmartPlaylistTables.KEY_POSITION, getNextPosition(db));
                playlist.setId(db.insertOrThrow(SmartPlaylistTables.TABLE_NAME_PLAYLISTS, null, values));
            } else {
                db.update(SmartPlaylistTables.TABLE_NAME_PLAYLISTS, values,
                        SmartPlaylistTables.KEY_ID + "=?", new String[]{String.valueOf(playlist.getId())});
                db.delete(SmartPlaylistTables.TABLE_NAME_RULES,
                        SmartPlaylistTables.KEY_PLAYLIST + "=?", new String[]{String.valueOf(playlist.getId())});
            }
            saveRules(db, playlist);
        });
    }

    public static Future<?> delete(long id) {
        return write(db -> {
            String[] args = {String.valueOf(id)};
            db.delete(SmartPlaylistTables.TABLE_NAME_RULES, SmartPlaylistTables.KEY_PLAYLIST + "=?", args);
            db.delete(SmartPlaylistTables.TABLE_NAME_PLAYLISTS, SmartPlaylistTables.KEY_ID + "=?", args);
        });
    }

    public static Future<?> setOrder(@NonNull List<Long> playlistIds) {
        List<Long> ids = new ArrayList<>(playlistIds);
        return write(db -> {
            for (int i = 0; i < ids.size(); i++) {
                ContentValues values = new ContentValues();
                values.put(SmartPlaylistTables.KEY_POSITION, i);
                db.update(SmartPlaylistTables.TABLE_NAME_PLAYLISTS, values,
                        SmartPlaylistTables.KEY_ID + "=?", new String[]{String.valueOf(ids.get(i))});
            }
        });
    }

    public static Future<?> renameTag(@NonNull String oldTag, @NonNull String newTag) {
        return write(db -> {
            ContentValues values = new ContentValues();
            values.put(SmartPlaylistTables.KEY_TAG, newTag);
            db.update(SmartPlaylistTables.TABLE_NAME_RULES, values,
                    SmartPlaylistTables.KEY_SOURCE + "=? AND " + SmartPlaylistTables.KEY_TAG + "=?",
                    new String[]{SmartPlaylistRule.Source.TAG.name(), oldTag});
        });
    }

    private static void loadRules(SQLiteDatabase db, SmartPlaylist playlist) {
        try (Cursor cursor = db.query(SmartPlaylistTables.TABLE_NAME_RULES, null,
                SmartPlaylistTables.KEY_PLAYLIST + "=?", new String[]{String.valueOf(playlist.getId())},
                null, null, SmartPlaylistTables.KEY_POSITION)) {
            while (cursor.moveToNext()) {
                SmartPlaylistRule rule = new SmartPlaylistRule();
                switch (parse(SmartPlaylistRule.Source.class, getString(cursor, SmartPlaylistTables.KEY_SOURCE),
                        SmartPlaylistRule.Source.ALL)) {
                    case FEED:
                        rule.setSourceFeed(getLong(cursor, SmartPlaylistTables.KEY_FEED));
                        break;
                    case TAG:
                        rule.setSourceTag(getString(cursor, SmartPlaylistTables.KEY_TAG));
                        break;
                    default:
                        rule.setSourceAll();
                        break;
                }
                rule.setOrder(parse(SmartPlaylistRule.Order.class,
                        getString(cursor, SmartPlaylistTables.KEY_ORDER), SmartPlaylistRule.Order.NEWEST));
                rule.setCount((int) getLong(cursor, SmartPlaylistTables.KEY_COUNT));
                rule.setDownloadedOnly(getBoolean(cursor, SmartPlaylistTables.KEY_DOWNLOADED));
                rule.setFavoritesOnly(getBoolean(cursor, SmartPlaylistTables.KEY_FAVORITES));
                rule.setInProgressOnly(getBoolean(cursor, SmartPlaylistTables.KEY_IN_PROGRESS));
                rule.setMaxAgeDays((int) getLong(cursor, SmartPlaylistTables.KEY_MAX_AGE));
                rule.setTitleWords(getString(cursor, SmartPlaylistTables.KEY_TITLE_WORDS));
                rule.setMediaKind(parse(SmartPlaylistRule.MediaKind.class,
                        getString(cursor, SmartPlaylistTables.KEY_MEDIA_KIND), SmartPlaylistRule.MediaKind.ANY));
                playlist.getRules().add(rule);
            }
        }
    }

    private static void saveRules(SQLiteDatabase db, SmartPlaylist playlist) {
        for (int i = 0; i < playlist.getRules().size(); i++) {
            SmartPlaylistRule rule = playlist.getRules().get(i);
            ContentValues values = new ContentValues();
            values.put(SmartPlaylistTables.KEY_PLAYLIST, playlist.getId());
            values.put(SmartPlaylistTables.KEY_POSITION, i);
            values.put(SmartPlaylistTables.KEY_SOURCE, rule.getSource().name());
            values.put(SmartPlaylistTables.KEY_FEED, rule.getFeedId());
            values.put(SmartPlaylistTables.KEY_TAG, rule.getTag());
            values.put(SmartPlaylistTables.KEY_ORDER, rule.getOrder().name());
            values.put(SmartPlaylistTables.KEY_COUNT, rule.getCount());
            values.put(SmartPlaylistTables.KEY_DOWNLOADED, rule.isDownloadedOnly());
            values.put(SmartPlaylistTables.KEY_FAVORITES, rule.isFavoritesOnly());
            values.put(SmartPlaylistTables.KEY_IN_PROGRESS, rule.isInProgressOnly());
            values.put(SmartPlaylistTables.KEY_MAX_AGE, rule.getMaxAgeDays());
            values.put(SmartPlaylistTables.KEY_TITLE_WORDS, rule.getTitleWords());
            values.put(SmartPlaylistTables.KEY_MEDIA_KIND, rule.getMediaKind().name());
            db.insertOrThrow(SmartPlaylistTables.TABLE_NAME_RULES, null, values);
        }
    }

    private static int getNextPosition(SQLiteDatabase db) {
        try (Cursor cursor = db.rawQuery("SELECT IFNULL(MAX(" + SmartPlaylistTables.KEY_POSITION + "), -1) + 1 FROM "
                + SmartPlaylistTables.TABLE_NAME_PLAYLISTS, null)) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    private static Future<?> write(DatabaseWrite operation) {
        return DBWriter.runOnDbThread(() -> {
            SQLiteDatabase db = PodDBAdapter.getInstance().open().getDatabase();
            db.beginTransactionNonExclusive();
            try {
                operation.run(db);
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            EventBus.getDefault().post(new SmartPlaylistsChangedEvent());
        });
    }

    private static <T extends Enum<T>> T parse(Class<T> type, String name, T fallback) {
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private static long getLong(Cursor cursor, String column) {
        return cursor.getLong(cursor.getColumnIndexOrThrow(column));
    }

    private static boolean getBoolean(Cursor cursor, String column) {
        return getLong(cursor, column) != 0;
    }

    private static String getString(Cursor cursor, String column) {
        return cursor.getString(cursor.getColumnIndexOrThrow(column));
    }

    private interface DatabaseWrite {
        void run(SQLiteDatabase db);
    }
}

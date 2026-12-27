package de.danoeh.antennapod.storage.database;

import android.database.sqlite.SQLiteDatabase;

abstract class SmartPlaylistTables {
    static final String TABLE_NAME_PLAYLISTS = "SmartPlaylists";
    static final String TABLE_NAME_RULES = "SmartPlaylistRules";
    static final String TABLE_NAME_OLDEST_FIRST = "OldestFirstDownloads";

    static final String KEY_ID = "id";
    static final String KEY_NAME = "name";
    static final String KEY_POSITION = "position";
    static final String KEY_IS_DEFAULT = "is_default";
    static final String KEY_REBUILD_AT_END = "rebuild_at_end";
    static final String KEY_REBUILD_ON_REFRESH = "rebuild_on_refresh";
    static final String KEY_TIME_LIMIT = "time_limit";
    static final String KEY_AUTO_DOWNLOAD = "auto_download";
    static final String KEY_PLAYLIST = "playlist";
    static final String KEY_SOURCE = "source";
    static final String KEY_FEED = "feed";
    static final String KEY_TAG = "tag";
    static final String KEY_ORDER = "episode_order";
    static final String KEY_COUNT = "episode_count";
    static final String KEY_DOWNLOADED = "downloaded_only";
    static final String KEY_FAVORITES = "favorites_only";
    static final String KEY_IN_PROGRESS = "in_progress_only";
    static final String KEY_MAX_AGE = "max_age_days";
    static final String KEY_TITLE_WORDS = "title_words";
    static final String KEY_MEDIA_KIND = "media_kind";

    static void createIfMissing(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_NAME_PLAYLISTS + " ("
                + KEY_ID + " INTEGER PRIMARY KEY AUTOINCREMENT,"
                + KEY_NAME + " TEXT NOT NULL,"
                + KEY_POSITION + " INTEGER NOT NULL DEFAULT 0,"
                + KEY_IS_DEFAULT + " INTEGER NOT NULL DEFAULT 0,"
                + KEY_REBUILD_AT_END + " INTEGER NOT NULL DEFAULT 0,"
                + KEY_REBUILD_ON_REFRESH + " INTEGER NOT NULL DEFAULT 0,"
                + KEY_TIME_LIMIT + " INTEGER NOT NULL DEFAULT 0,"
                + KEY_AUTO_DOWNLOAD + " INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_NAME_RULES + " ("
                + KEY_ID + " INTEGER PRIMARY KEY AUTOINCREMENT,"
                + KEY_PLAYLIST + " INTEGER NOT NULL,"
                + KEY_POSITION + " INTEGER NOT NULL DEFAULT 0,"
                + KEY_SOURCE + " TEXT NOT NULL,"
                + KEY_FEED + " INTEGER NOT NULL DEFAULT 0,"
                + KEY_TAG + " TEXT NOT NULL DEFAULT '',"
                + KEY_ORDER + " TEXT NOT NULL,"
                + KEY_COUNT + " INTEGER NOT NULL DEFAULT 0,"
                + KEY_DOWNLOADED + " INTEGER NOT NULL DEFAULT 0,"
                + KEY_FAVORITES + " INTEGER NOT NULL DEFAULT 0,"
                + KEY_IN_PROGRESS + " INTEGER NOT NULL DEFAULT 0,"
                + KEY_MAX_AGE + " INTEGER NOT NULL DEFAULT 0,"
                + KEY_TITLE_WORDS + " TEXT NOT NULL DEFAULT '',"
                + KEY_MEDIA_KIND + " TEXT NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_NAME_OLDEST_FIRST + " ("
                + KEY_FEED + " INTEGER PRIMARY KEY,"
                + KEY_COUNT + " INTEGER NOT NULL)");
    }
}

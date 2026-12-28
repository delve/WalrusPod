package de.danoeh.antennapod.storage.database;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import com.google.common.util.concurrent.Futures;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedItemFilter;
import de.danoeh.antennapod.model.feed.FeedMedia;
import de.danoeh.antennapod.model.feed.FeedPreferences;
import de.danoeh.antennapod.model.feed.SortOrder;
import de.danoeh.antennapod.model.feed.VolumeAdaptionSetting;
import de.danoeh.antennapod.model.playlist.SmartPlaylist;
import de.danoeh.antennapod.model.playlist.SmartPlaylistResult;
import de.danoeh.antennapod.model.playlist.SmartPlaylistRule;
import de.danoeh.antennapod.net.download.serviceinterface.AutoDownloadManager;
import de.danoeh.antennapod.net.download.serviceinterface.DownloadServiceInterface;
import de.danoeh.antennapod.net.download.serviceinterface.DownloadServiceInterfaceStub;
import de.danoeh.antennapod.net.sync.serviceinterface.SynchronizationQueue;
import de.danoeh.antennapod.net.sync.serviceinterface.SynchronizationQueueStub;
import de.danoeh.antennapod.storage.preferences.PlaybackPreferences;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
public class SmartPlaylistTest {
    private static final long NOW = System.currentTimeMillis();
    private static final int TEN_MINUTES = 10 * 60 * 1000;

    private Context context;
    private Feed feedA;
    private Feed feedB;
    private Feed feedC;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        UserPreferences.init(context);
        PlaybackPreferences.init(context);
        PodDBAdapter.init(context);
        PodDBAdapter.deleteDatabase();
        SynchronizationQueue.setInstance(new SynchronizationQueueStub());
        DownloadServiceInterface.setImpl(new DownloadServiceInterfaceStub());
        AutoDownloadManager.setInstance(new AutoDownloadManager() {
            @Override
            public Future<?> autodownloadUndownloadedItems(Context context) {
                return Futures.immediateFuture(null);
            }

            @Override
            public void performAutoCleanup(Context context) {
            }
        });
        feedA = addFeed("A", 5, "News");
        feedB = addFeed("B", 5);
        feedC = addFeed("C", 5, "News", "Tech");
    }

    @After
    public void tearDown() {
        DBWriter.tearDownTests();
        PodDBAdapter.tearDownTests();
    }

    @Test
    public void testWorkedExampleFromRequirements() {
        SmartPlaylist playlist = playlist(
                feedRule(feedA, SmartPlaylistRule.Order.NEWEST, 2),
                feedRule(feedB, SmartPlaylistRule.Order.OLDEST, 1),
                tagRule("News", SmartPlaylistRule.Order.NEWEST, 3));
        assertEquals(Arrays.asList("A4", "A3", "B0", "C4", "C3", "C2"), pick(playlist));
    }

    @Test
    public void testAllPodcastsAndAllEpisodes() {
        SmartPlaylistRule rule = new SmartPlaylistRule();
        rule.setCount(SmartPlaylistRule.COUNT_ALL);
        assertEquals(15, pick(playlist(rule)).size());
        rule.setOrder(SmartPlaylistRule.Order.RANDOM);
        assertEquals(15, new HashSet<>(pick(playlist(rule))).size());
        rule.setCount(4);
        assertEquals(4, new HashSet<>(pick(playlist(rule))).size());
    }

    @Test
    public void testUntaggedPodcasts() {
        assertEquals(Collections.singletonList("B4"),
                pick(playlist(tagRule(FeedPreferences.TAG_UNTAGGED, SmartPlaylistRule.Order.NEWEST, 1))));
    }

    @Test
    public void testSkipsPlayedArchivedAndWithoutMedia() throws Exception {
        DBWriter.markItemsPlayed(FeedItem.PLAYED, false, Collections.singletonList(feedA.getItems().get(4))).get();
        FeedItem noMedia = new FeedItem(0, "text", "text", "link", new Date(NOW), FeedItem.UNPLAYED, feedA);
        PodDBAdapter.getInstance().open().setSingleFeedItem(noMedia);
        assertEquals(Collections.singletonList("A3"),
                pick(playlist(feedRule(feedA, SmartPlaylistRule.Order.NEWEST, 1))));

        DBWriter.setFeedState(context, feedB, Feed.STATE_ARCHIVED).get();
        SmartPlaylistResult result = SmartPlaylistPicker.pick(playlist(
                feedRule(feedB, SmartPlaylistRule.Order.NEWEST, 1), new SmartPlaylistRule()));
        assertEquals(Collections.singleton(0), result.getUnavailableRules());
        assertEquals(3, result.getItems().size());
    }

    @Test
    public void testExtraFilters() throws Exception {
        SmartPlaylistRule rule = new SmartPlaylistRule();
        rule.setCount(SmartPlaylistRule.COUNT_ALL);
        rule.setTitleWords("a 3");
        assertEquals(Collections.singletonList("A3"), pick(playlist(rule)));
        rule.setTitleWords("%");
        assertTrue(pick(playlist(rule)).isEmpty());
        rule.setTitleWords("");
        rule.setMaxAgeDays(2);
        assertEquals(6, pick(playlist(rule)).size());
        rule.setMaxAgeDays(0);
        rule.setMediaKind(SmartPlaylistRule.MediaKind.VIDEO);
        assertEquals(Arrays.asList("C0", "B0", "A0"), pick(playlist(rule)));
        rule.setMediaKind(SmartPlaylistRule.MediaKind.AUDIO);
        assertEquals(12, pick(playlist(rule)).size());
        rule.setMediaKind(SmartPlaylistRule.MediaKind.ANY);

        rule.setFavoritesOnly(true);
        DBWriter.addFavoriteItems(Collections.singletonList(feedB.getItems().get(2))).get();
        assertEquals(Collections.singletonList("B2"), pick(playlist(rule)));
        rule.setFavoritesOnly(false);

        rule.setInProgressOnly(true);
        FeedMedia media = feedC.getItems().get(1).getMedia();
        media.setPosition(5000);
        media.setLastPlayedTimeHistory(new Date(NOW));
        DBWriter.setFeedMediaPlaybackInformation(media).get();
        assertEquals(Collections.singletonList("C1"), pick(playlist(rule)));
        rule.setInProgressOnly(false);

        rule.setDownloadedOnly(true);
        assertTrue(pick(playlist(rule)).isEmpty());
        setDownloaded(feedA.getItems().get(1));
        assertEquals(Collections.singletonList("A1"), pick(playlist(rule)));
    }

    @Test
    public void testTimeLimit() {
        SmartPlaylist playlist = playlist(feedRule(feedA, SmartPlaylistRule.Order.OLDEST, 5));
        playlist.setTimeLimitMinutes(25);
        SmartPlaylistResult result = SmartPlaylistPicker.pick(playlist);
        assertEquals(Arrays.asList("A0", "A1"), titles(result.getItems()));
        assertEquals(2L * TEN_MINUTES, result.getTotalDuration());

        FeedMedia media = feedA.getItems().get(0).getMedia();
        media.setDuration(0);
        PodDBAdapter.getInstance().open().setMedia(media);
        result = SmartPlaylistPicker.pick(playlist);
        assertEquals(Arrays.asList("A1", "A2"), titles(result.getItems()));
        assertEquals(1, result.getNumUnknownLengthSkipped());
    }

    @Test
    public void testStoreRoundTrip() throws Exception {
        SmartPlaylistRule rule = tagRule("Tech", SmartPlaylistRule.Order.RANDOM, 7);
        rule.setDownloadedOnly(true);
        rule.setFavoritesOnly(true);
        rule.setInProgressOnly(true);
        rule.setMaxAgeDays(14);
        rule.setTitleWords("it's");
        rule.setMediaKind(SmartPlaylistRule.MediaKind.VIDEO);
        SmartPlaylist playlist = playlist(rule, feedRule(feedB, SmartPlaylistRule.Order.OLDEST, 1));
        playlist.setName("Commute");
        playlist.setDefault(true);
        playlist.setRebuildOnRefresh(true);
        playlist.setRebuildWhenQueueEnds(true);
        playlist.setTimeLimitMinutes(45);
        playlist.setAutoDownload(true);
        SmartPlaylistStore.save(playlist).get();

        SmartPlaylist loaded = SmartPlaylistStore.getPlaylistByName("commute");
        assertNotNull(loaded);
        assertTrue(loaded.isDefault() && loaded.isRebuildOnRefresh() && loaded.isRebuildWhenQueueEnds()
                && loaded.isAutoDownload());
        assertEquals(45, loaded.getTimeLimitMinutes());
        assertEquals(2, loaded.getRules().size());
        SmartPlaylistRule loadedRule = loaded.getRules().get(0);
        assertEquals("Tech", loadedRule.getTag());
        assertEquals(SmartPlaylistRule.Order.RANDOM, loadedRule.getOrder());
        assertEquals(7, loadedRule.getCount());
        assertTrue(loadedRule.isDownloadedOnly() && loadedRule.isFavoritesOnly() && loadedRule.isInProgressOnly());
        assertEquals(14, loadedRule.getMaxAgeDays());
        assertEquals("it's", loadedRule.getTitleWords());
        assertEquals(SmartPlaylistRule.MediaKind.VIDEO, loadedRule.getMediaKind());
        assertEquals(feedB.getId(), loaded.getRules().get(1).getFeedId());
    }

    @Test
    public void testOnlyOneDefaultReorderAndDelete() throws Exception {
        for (String name : new String[]{"One", "Two", "Three"}) {
            SmartPlaylist playlist = playlist(new SmartPlaylistRule());
            playlist.setName(name);
            playlist.setDefault(true);
            SmartPlaylistStore.save(playlist).get();
        }
        List<SmartPlaylist> playlists = SmartPlaylistStore.getPlaylists();
        assertFalse(playlists.get(0).isDefault());
        assertFalse(playlists.get(1).isDefault());
        assertTrue(playlists.get(2).isDefault());

        SmartPlaylistStore.setOrder(Arrays.asList(
                playlists.get(2).getId(), playlists.get(0).getId(), playlists.get(1).getId())).get();
        assertEquals("Three", SmartPlaylistStore.getPlaylists().get(0).getName());
        SmartPlaylistStore.delete(playlists.get(2).getId()).get();
        assertEquals("One", SmartPlaylistStore.getPlaylists().get(0).getName());
        assertNull(SmartPlaylistStore.getDefaultPlaylist());
    }

    @Test
    public void testRenameTag() throws Exception {
        SmartPlaylist playlist = playlist(tagRule("News", SmartPlaylistRule.Order.NEWEST, 1));
        playlist.setName("Test");
        SmartPlaylistStore.save(playlist).get();
        SmartPlaylistStore.renameTag("News", "Daily").get();
        SmartPlaylist loaded = SmartPlaylistStore.getPlaylistByName("Test");
        assertEquals("Daily", loaded.getRules().get(0).getTag());
        assertEquals(Collections.singleton(0), SmartPlaylistPicker.pick(loaded).getUnavailableRules());
    }

    @Test
    public void testTablesAreAddedToPlainDatabase() {
        SQLiteDatabase db = PodDBAdapter.getInstance().open().getDatabase();
        db.execSQL("DROP TABLE " + SmartPlaylistTables.TABLE_NAME_PLAYLISTS);
        db.execSQL("DROP TABLE " + SmartPlaylistTables.TABLE_NAME_RULES);
        db.execSQL("DROP TABLE " + SmartPlaylistTables.TABLE_NAME_OLDEST_FIRST);
        PodDBAdapter.tearDownTests();
        assertTrue(SmartPlaylistStore.getPlaylists().isEmpty());
        assertTrue(OldestFirstDownloads.getCounts().isEmpty());
        assertEquals(3, DBReader.getFeedList().size());
    }

    @Test
    public void testReplaceAndRestoreQueue() throws Exception {
        List<FeedItem> oldQueue = Arrays.asList(feedB.getItems().get(3), feedB.getItems().get(1));
        DBWriter.addQueueItem(context, oldQueue.toArray(new FeedItem[0])).get();
        DBWriter.markItemsPlayed(FeedItem.NEW, false, Collections.singletonList(feedA.getItems().get(4))).get();

        SmartPlaylistQueue.replace(context, 1, SmartPlaylistPicker.pick(
                playlist(feedRule(feedA, SmartPlaylistRule.Order.NEWEST, 2))).getItems());
        assertEquals(Arrays.asList("A4", "A3"), queue());
        assertFalse(DBReader.getFeedItem(feedA.getItems().get(4).getId()).isNew());

        assertTrue(SmartPlaylistQueue.hasPreviousQueue());

        SmartPlaylistQueue.restore(context);
        assertFalse(SmartPlaylistQueue.hasPreviousQueue());
        assertEquals(Arrays.asList("B3", "B1"), queue());
        assertTrue(DBReader.getFeedItem(feedA.getItems().get(4).getId()).isNew());
        assertEquals(0, UserPreferences.getQueueSmartPlaylist());
    }

    @Test
    public void testRestoreQueueAfterListening() throws Exception {
        DBWriter.addQueueItem(context, feedB.getItems().get(3), feedB.getItems().get(1)).get();
        PlaybackPreferences.writeMediaPlaying(DBReader.getFeedItem(feedB.getItems().get(3).getId()).getMedia());
        SmartPlaylistQueue.replace(context, 1, Arrays.asList(
                feedB.getItems().get(1), feedA.getItems().get(4), feedA.getItems().get(3)));
        DBWriter.reorderQueue(SortOrder.DATE_OLD_NEW, false).get();
        DBWriter.addQueueItem(context, feedC.getItems().get(0)).get();
        DBWriter.markItemsPlayed(FeedItem.PLAYED, false,
                Collections.singletonList(feedB.getItems().get(1))).get();
        PlaybackPreferences.writeMediaPlaying(DBReader.getFeedItem(feedA.getItems().get(4).getId()).getMedia());

        SmartPlaylistQueue.Snapshot snapshot = SmartPlaylistQueue.restore(context);
        assertEquals(Arrays.asList("B3", "C0"), queue());
        assertEquals(DBReader.getFeedItem(feedB.getItems().get(3).getId()).getMedia().getId(), snapshot.getMediaId());
        assertFalse(snapshot.isCurrentEpisodeKept());
        assertNull(SmartPlaylistQueue.restore(context));
        assertEquals(Arrays.asList("B3", "C0"), queue());
    }

    @Test
    public void testRestoreQueueKeepsPlayingManualEpisode() throws Exception {
        DBWriter.addQueueItem(context, feedB.getItems().get(3)).get();
        SmartPlaylistQueue.replace(context, 1, Collections.singletonList(feedA.getItems().get(4)));
        DBWriter.addQueueItem(context, feedC.getItems().get(0)).get();
        PlaybackPreferences.writeMediaPlaying(DBReader.getFeedItem(feedC.getItems().get(0).getId()).getMedia());
        assertTrue(SmartPlaylistQueue.restore(context).isCurrentEpisodeKept());
        assertEquals(Arrays.asList("B3", "C0"), queue());
    }

    @Test
    public void testKeepSortedLeavesSmartPlaylistAlone() throws Exception {
        UserPreferences.setQueueKeepSorted(true);
        UserPreferences.setQueueKeepSortedOrder(SortOrder.DATE_OLD_NEW);
        SmartPlaylistQueue.replace(context, 1, SmartPlaylistPicker.pick(
                playlist(feedRule(feedA, SmartPlaylistRule.Order.NEWEST, 3))).getItems());
        DBWriter.addQueueItem(context, feedB.getItems().get(0)).get();
        assertEquals(Arrays.asList("A4", "A3", "A2", "B0"), queue());

        DBWriter.clearQueue().get();
        DBWriter.addQueueItem(context, feedA.getItems().get(4)).get();
        DBWriter.addQueueItem(context, feedA.getItems().get(1)).get();
        assertEquals(Arrays.asList("A1", "A4"), queue());
    }

    @Test
    public void testRebuildAfterRefreshKeepsCurrentAndManualEpisodes() throws Exception {
        SmartPlaylist playlist = saveDefault(feedRule(feedA, SmartPlaylistRule.Order.NEWEST, 2));
        SmartPlaylistQueue.replace(context, playlist.getId(), SmartPlaylistPicker.pick(playlist).getItems());
        DBWriter.addQueueItem(context, feedB.getItems().get(0)).get();
        PlaybackPreferences.writeMediaPlaying(DBReader.getFeedItem(feedA.getItems().get(3).getId()).getMedia());

        addItem(feedA, 5);
        SmartPlaylistQueue.rebuildAfterRefresh(context);
        assertEquals(Arrays.asList("A3", "A5", "A4", "B0"), queue());
        PlaybackPreferences.writeNoMediaPlaying();
        SmartPlaylistQueue.rebuildAfterRefresh(context);
        assertEquals(Arrays.asList("A5", "A4", "B0"), queue());
    }

    @Test
    public void testRebuildAfterRefreshIgnoresOtherQueues() throws Exception {
        saveDefault(feedRule(feedA, SmartPlaylistRule.Order.NEWEST, 2));
        DBWriter.addQueueItem(context, feedB.getItems().get(0)).get();
        SmartPlaylistQueue.rebuildAfterRefresh(context);
        assertEquals(Collections.singletonList("B0"), queue());
        DBWriter.clearQueue().get();
        SmartPlaylistQueue.rebuildAfterRefresh(context);
        assertEquals(Arrays.asList("A4", "A3"), queue());
    }

    @Test
    public void testRebuildAfterQueueEnd() throws Exception {
        assertNull(SmartPlaylistQueue.rebuildAfterQueueEnd(context, feedA.getItems().get(4).getId()));
        saveDefault(feedRule(feedA, SmartPlaylistRule.Order.NEWEST, 3));
        FeedItem next = SmartPlaylistQueue.rebuildAfterQueueEnd(context, feedA.getItems().get(4).getId());
        assertEquals("A3", next.getTitle());
        assertEquals(Arrays.asList("A3", "A2"), queue());

        assertNull(SmartPlaylistQueue.rebuildAfterQueueEnd(context, feedB.getItems().get(0).getId()));
        assertEquals(Arrays.asList("A3", "A2"), queue());
    }

    @Test
    public void testNoMatchLeavesQueueAlone() throws Exception {
        DBWriter.addQueueItem(context, feedB.getItems().get(0)).get();
        assertFalse(SmartPlaylistQueue.rebuild(context,
                playlist(tagRule("gone", SmartPlaylistRule.Order.NEWEST, 3))));
        assertEquals(Collections.singletonList("B0"), queue());
    }

    @Test
    public void testOldestFirstDownloads() throws Exception {
        assertTrue(OldestFirstDownloads.getDownloadCandidates().isEmpty());
        OldestFirstDownloads.setCount(feedA.getId(), 3).get();
        assertEquals(Arrays.asList("A0", "A1", "A2"), titles(OldestFirstDownloads.getDownloadCandidates()));

        setDownloaded(feedA.getItems().get(0));
        assertEquals(Arrays.asList("A1", "A2", "A3"), titles(OldestFirstDownloads.getDownloadCandidates()));
        feedA.getItems().get(0).getMedia().setLocalFileUrl(
                File.createTempFile("episode", ".mp3", context.getCacheDir()).getAbsolutePath());
        PodDBAdapter.getInstance().open().setMedia(feedA.getItems().get(0).getMedia());
        assertEquals(Arrays.asList("A1", "A2"), titles(OldestFirstDownloads.getDownloadCandidates()));
        DBWriter.markItemsPlayed(FeedItem.PLAYED, false, Collections.singletonList(feedA.getItems().get(0))).get();
        assertEquals(Arrays.asList("A1", "A2", "A3"), titles(OldestFirstDownloads.getDownloadCandidates()));

        OldestFirstDownloads.setCount(feedA.getId(), 0).get();
        assertTrue(OldestFirstDownloads.getDownloadCandidates().isEmpty());
    }

    @Test
    public void testPlaylistDownloadCandidates() throws Exception {
        SmartPlaylist playlist = playlist(feedRule(feedA, SmartPlaylistRule.Order.NEWEST, 2),
                feedRule(feedB, SmartPlaylistRule.Order.RANDOM, 2));
        playlist.setName("Test");
        SmartPlaylistStore.save(playlist).get();
        assertTrue(SmartPlaylistPicker.getDownloadCandidates().isEmpty());
        playlist = SmartPlaylistStore.getPlaylistByName("Test");
        playlist.setAutoDownload(true);
        SmartPlaylistStore.save(playlist).get();
        assertEquals(Arrays.asList("A4", "A3"), titles(SmartPlaylistPicker.getDownloadCandidates()));
    }

    @Test
    public void testNewestItemId() {
        long before = DBReader.getNewestItemId();
        addItem(feedA, 6);
        assertTrue(DBReader.getNewestItemId() > before);
        assertEquals(16, DBReader.getTotalEpisodeCount(FeedItemFilter.unfiltered()));
    }

    private SmartPlaylist saveDefault(SmartPlaylistRule... rules) throws Exception {
        SmartPlaylist playlist = playlist(rules);
        playlist.setName("Default");
        playlist.setDefault(true);
        playlist.setRebuildOnRefresh(true);
        playlist.setRebuildWhenQueueEnds(true);
        SmartPlaylistStore.save(playlist).get();
        return SmartPlaylistStore.getDefaultPlaylist();
    }

    private Feed addFeed(String title, int numItems, String... tags) {
        Feed feed = new Feed(0, null, title, "link", "", null, null, null, null, "id" + title,
                null, null, "url" + title, NOW);
        FeedPreferences preferences = new FeedPreferences(0, FeedPreferences.AutoDownloadSetting.GLOBAL,
                FeedPreferences.AutoDeleteAction.GLOBAL, VolumeAdaptionSetting.OFF,
                FeedPreferences.NewEpisodesAction.GLOBAL, null, null);
        preferences.getTags().addAll(Arrays.asList(tags));
        feed.setPreferences(preferences);
        feed.setItems(new ArrayList<>());
        for (int i = 0; i < numItems; i++) {
            feed.getItems().add(createItem(feed, i));
        }
        PodDBAdapter.getInstance().open().setCompleteFeed(feed);
        return feed;
    }

    private void addItem(Feed feed, int index) {
        FeedItem item = createItem(feed, index);
        PodDBAdapter.getInstance().open().setSingleFeedItem(item);
    }

    private FeedItem createItem(Feed feed, int index) {
        int feedOffset = "ABC".indexOf(feed.getFeedTitle());
        Date date = new Date(NOW - TimeUnit.DAYS.toMillis(5 - index) + 1000L * (feedOffset + 60));
        String title = feed.getFeedTitle() + index;
        FeedItem item = new FeedItem(0, title, title, "link", date, FeedItem.UNPLAYED, feed);
        item.setMedia(new FeedMedia(0, item, TEN_MINUTES, 0, 1, index == 0 ? "video/mp4" : "audio/mp3",
                null, "url" + title, 0, null, 0, 0));
        return item;
    }

    private void setDownloaded(FeedItem item) {
        item.getMedia().setLocalFileUrl("file");
        item.getMedia().setDownloaded(true, NOW);
        PodDBAdapter.getInstance().open().setMedia(item.getMedia());
    }

    private static SmartPlaylist playlist(SmartPlaylistRule... rules) {
        SmartPlaylist playlist = new SmartPlaylist();
        playlist.getRules().addAll(Arrays.asList(rules));
        return playlist;
    }

    private static SmartPlaylistRule feedRule(Feed feed, SmartPlaylistRule.Order order, int count) {
        SmartPlaylistRule rule = new SmartPlaylistRule();
        rule.setSourceFeed(feed.getId());
        rule.setOrder(order);
        rule.setCount(count);
        return rule;
    }

    private static SmartPlaylistRule tagRule(String tag, SmartPlaylistRule.Order order, int count) {
        SmartPlaylistRule rule = new SmartPlaylistRule();
        rule.setSourceTag(tag);
        rule.setOrder(order);
        rule.setCount(count);
        return rule;
    }

    private static List<String> pick(SmartPlaylist playlist) {
        return titles(SmartPlaylistPicker.pick(playlist).getItems());
    }

    private static List<String> queue() {
        return titles(DBReader.getQueue());
    }

    private static List<String> titles(List<FeedItem> items) {
        List<String> titles = new ArrayList<>();
        for (FeedItem item : items) {
            titles.add(item.getTitle());
        }
        return titles;
    }
}

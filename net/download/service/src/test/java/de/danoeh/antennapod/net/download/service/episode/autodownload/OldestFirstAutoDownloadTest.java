package de.danoeh.antennapod.net.download.service.episode.autodownload;

import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import androidx.preference.PreferenceManager;
import androidx.test.platform.app.InstrumentationRegistry;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.net.common.NetworkUtils;
import de.danoeh.antennapod.net.download.serviceinterface.DownloadServiceInterface;
import de.danoeh.antennapod.net.download.serviceinterface.DownloadServiceInterfaceStub;
import de.danoeh.antennapod.storage.database.DBWriter;
import de.danoeh.antennapod.storage.database.OldestFirstDownloads;
import de.danoeh.antennapod.storage.database.PodDBAdapter;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowNetworkInfo;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
public class OldestFirstAutoDownloadTest {
    private final List<String> downloads = new ArrayList<>();
    private Context context;
    private Feed feed;

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        UserPreferences.init(context);
        NetworkUtils.init(context);
        PodDBAdapter.init(context);
        PodDBAdapter.deleteDatabase();
        ConnectivityManager connectivityManager =
                (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        shadowOf(connectivityManager).setActiveNetworkInfo(ShadowNetworkInfo.newInstance(
                NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_WIFI, 0, true,
                NetworkInfo.State.CONNECTED));
        shadowOf(connectivityManager).setDefaultNetworkActive(true);
        context.sendStickyBroadcast(new Intent(Intent.ACTION_BATTERY_CHANGED));
        DownloadServiceInterface.setImpl(new DownloadServiceInterfaceStub() {
            @Override
            public void download(Context context, FeedItem item) {
                downloads.add(item.getTitle());
            }
        });
        feed = DbTestUtils.saveFeedlist(1, 10, true).get(0);
        DBWriter.markItemsPlayed(FeedItem.UNPLAYED, false, feed.getItems()).get();
        OldestFirstDownloads.setCount(feed.getId(), 3).get();
    }

    @After
    public void tearDown() {
        DBWriter.tearDownTests();
        PodDBAdapter.tearDownTests();
    }

    @Test
    public void testDownloadsOldestUnplayedEpisodes() throws Exception {
        assertEquals(Arrays.asList("item 0", "item 1", "item 2"), runAutoDownload());

        File file = File.createTempFile("episode", ".mp3", context.getCacheDir());
        setDownloaded(0, file.getAbsolutePath());
        assertEquals(Arrays.asList("item 1", "item 2"), runAutoDownload());
        DBWriter.markItemsPlayed(FeedItem.PLAYED, false, Collections.singletonList(feed.getItems().get(0))).get();
        assertEquals(Arrays.asList("item 1", "item 2", "item 3"), runAutoDownload());
    }

    @Test
    public void testMissingFilesDoNotCountAsKept() {
        for (int i = 0; i < 3; i++) {
            setDownloaded(i, "/missing/" + i + ".mp3");
        }
        assertEquals(Arrays.asList("item 3", "item 4", "item 5"), runAutoDownload());
    }

    @Test
    public void testStopsAtEpisodeLimit() {
        setEpisodeLimit(5);
        for (int i = 5; i < 8; i++) {
            setDownloaded(i, "/missing/" + i + ".mp3");
        }
        assertFalse(EpisodeCleanupAlgorithmFactory.build().isEpisodeLimitReached());
        assertEquals(Arrays.asList("item 0", "item 1"), runAutoDownload());

        setDownloaded(8, "/missing/8.mp3");
        setDownloaded(9, "/missing/9.mp3");
        assertTrue(EpisodeCleanupAlgorithmFactory.build().isEpisodeLimitReached());
        assertTrue(runAutoDownload().isEmpty());

        setEpisodeLimit(UserPreferences.EPISODE_CACHE_SIZE_UNLIMITED);
        assertFalse(EpisodeCleanupAlgorithmFactory.build().isEpisodeLimitReached());
        assertEquals(Arrays.asList("item 0", "item 1", "item 2"), runAutoDownload());
    }

    private List<String> runAutoDownload() {
        downloads.clear();
        new AutomaticDownloadAlgorithm().autoDownloadUndownloadedItems(context).run();
        return downloads;
    }

    private void setEpisodeLimit(int limit) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putString(UserPreferences.PREF_EPISODE_CACHE_SIZE, "" + limit).commit();
    }

    private void setDownloaded(int index, String path) {
        FeedItem item = feed.getItems().get(index);
        item.getMedia().setLocalFileUrl(path);
        item.getMedia().setDownloaded(true, System.currentTimeMillis());
        PodDBAdapter.getInstance().open().setMedia(item.getMedia());
    }
}

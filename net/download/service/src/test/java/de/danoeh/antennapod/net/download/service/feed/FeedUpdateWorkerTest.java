package de.danoeh.antennapod.net.download.service.feed;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.work.Data;
import androidx.work.WorkerParameters;
import com.google.common.util.concurrent.Futures;
import de.danoeh.antennapod.event.MessageEvent;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedPreferences;
import de.danoeh.antennapod.model.feed.VolumeAdaptionSetting;
import de.danoeh.antennapod.net.download.serviceinterface.AutoDownloadManager;
import de.danoeh.antennapod.net.sync.serviceinterface.SynchronizationQueue;
import de.danoeh.antennapod.net.sync.serviceinterface.SynchronizationQueueStub;
import de.danoeh.antennapod.storage.database.DBWriter;
import de.danoeh.antennapod.storage.database.PodDBAdapter;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Future;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@RunWith(RobolectricTestRunner.class)
public class FeedUpdateWorkerTest {
    private final List<String> messages = new ArrayList<>();
    private Context context;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        UserPreferences.init(context);
        PodDBAdapter.init(context);
        PodDBAdapter.deleteDatabase();
        SynchronizationQueue.setInstance(new SynchronizationQueueStub());
        AutoDownloadManager.setInstance(new AutoDownloadManager() {
            @Override
            public Future<?> autodownloadUndownloadedItems(Context context) {
                return Futures.immediateFuture(null);
            }

            @Override
            public void performAutoCleanup(Context context) {
            }
        });
        EventBus.getDefault().register(this);
        addFeed("A", "News");
        addFeed("B", "News", "Tech");
        addFeed("C", "Tech");
        addFeed("D");
    }

    @After
    public void tearDown() {
        EventBus.getDefault().unregister(this);
        DBWriter.tearDownTests();
        PodDBAdapter.tearDownTests();
    }

    @Test
    public void testRefreshesOnlySelectedTag() {
        assertEquals(new HashSet<>(Arrays.asList("A", "B")), refresh("News"));
        assertEquals("Checked 2 podcasts in \"News\"", messages.get(0));
        assertEquals(Collections.singleton("D"), refresh(FeedPreferences.TAG_UNTAGGED));
        assertEquals("Checked 1 podcast in \"Untagged\"", messages.get(1));
    }

    @Test
    public void testRefreshesEverythingWithoutTag() {
        assertEquals(new HashSet<>(Arrays.asList("A", "B", "C", "D")), refresh(null));
        assertTrue(messages.isEmpty());
    }

    @Subscribe
    public void onMessage(MessageEvent event) {
        messages.add(event.message);
    }

    private Set<String> refresh(String tag) {
        Data.Builder data = new Data.Builder()
                .putBoolean(FeedUpdateManagerImpl.EXTRA_MANUAL, true)
                .putBoolean(FeedUpdateManagerImpl.EXTRA_EVEN_ON_MOBILE, true);
        if (tag != null) {
            data.putString(FeedUpdateManagerImpl.EXTRA_TAG, tag);
        }
        WorkerParameters parameters = mock(WorkerParameters.class);
        when(parameters.getInputData()).thenReturn(data.build());
        Set<String> refreshed = Collections.synchronizedSet(new HashSet<>());
        new FeedUpdateWorker(context, parameters) {
            @Override
            Feed refreshFeed(@NonNull Feed feed, boolean force) {
                refreshed.add(feed.getTitle());
                return null;
            }
        }.doWork();
        return refreshed;
    }

    private void addFeed(String title, String... tags) {
        Feed feed = new Feed(0, null, title, "link", "", null, null, null, null, "id" + title,
                null, null, "url" + title, System.currentTimeMillis());
        FeedPreferences preferences = new FeedPreferences(0, FeedPreferences.AutoDownloadSetting.GLOBAL,
                FeedPreferences.AutoDeleteAction.GLOBAL, VolumeAdaptionSetting.OFF,
                FeedPreferences.NewEpisodesAction.GLOBAL, null, null);
        preferences.getTags().addAll(Arrays.asList(tags));
        feed.setPreferences(preferences);
        feed.setItems(new ArrayList<>());
        PodDBAdapter.getInstance().open().setCompleteFeed(feed);
    }
}

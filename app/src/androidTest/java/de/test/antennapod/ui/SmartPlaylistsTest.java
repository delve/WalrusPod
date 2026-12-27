package de.test.antennapod.ui;

import android.content.Intent;
import androidx.test.espresso.intent.rule.IntentsTestRule;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.activity.MainActivity;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.storage.database.DBWriter;
import de.danoeh.antennapod.storage.database.SmartPlaylistStore;
import de.danoeh.antennapod.ui.screen.smartplaylist.SmartPlaylistsFragment;
import de.test.antennapod.EspressoTestUtils;
import org.awaitility.Awaitility;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.TimeUnit;

import static androidx.test.espresso.Espresso.closeSoftKeyboard;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isEnabled;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static de.test.antennapod.EspressoTestUtils.waitForViewGlobally;
import static org.hamcrest.CoreMatchers.allOf;

@RunWith(AndroidJUnit4.class)
public class SmartPlaylistsTest {
    private UITestUtils uiTestUtils;

    @Rule
    public IntentsTestRule<MainActivity> activityRule = new IntentsTestRule<>(MainActivity.class, false, false);

    @Before
    public void setUp() throws Exception {
        uiTestUtils = new UITestUtils(InstrumentationRegistry.getInstrumentation().getTargetContext());
        uiTestUtils.setup();
        EspressoTestUtils.clearPreferences();
        EspressoTestUtils.clearDatabase();
        uiTestUtils.addLocalFeedData(false);
        DBWriter.clearQueue().get();
        EspressoTestUtils.setLaunchScreen(SmartPlaylistsFragment.TAG);
        activityRule.launchActivity(new Intent());
    }

    @After
    public void tearDown() throws Exception {
        uiTestUtils.tearDown();
    }

    @Test
    public void testCreatePreviewAndAddToQueue() {
        onView(withId(R.id.addPlaylistButton)).perform(click());
        waitForViewGlobally(allOf(withId(R.id.nameInput), isDisplayed()), 2000);
        onView(withId(R.id.nameInput)).perform(replaceText("Commute"));
        closeSoftKeyboard();
        onView(withId(R.id.addRuleButton)).perform(scrollTo(), click());
        onView(withText(android.R.string.ok)).perform(click());
        onView(withId(R.id.save_item)).perform(click());

        waitForViewGlobally(allOf(withText("Commute"), isDisplayed()), 2000);
        Awaitility.await().atMost(2, TimeUnit.SECONDS).until(
                () -> SmartPlaylistStore.getPlaylistByName("Commute").getRules().size() == 2);
        onView(allOf(withText("Commute"), isDisplayed())).perform(click());
        waitForViewGlobally(allOf(withId(R.id.addToQueueButton), isDisplayed(), isEnabled()), 2000);
        onView(withId(R.id.addToQueueButton)).perform(click());
        Awaitility.await().atMost(2, TimeUnit.SECONDS).until(() -> DBReader.getQueue().size() == 5);
    }
}

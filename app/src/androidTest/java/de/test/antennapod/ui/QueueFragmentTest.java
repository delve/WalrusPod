package de.test.antennapod.ui;

import android.content.Context;
import android.content.Intent;
import androidx.test.espresso.intent.rule.IntentsTestRule;
import androidx.test.espresso.matcher.ViewMatchers;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.activity.MainActivity;
import de.danoeh.antennapod.ui.screen.queue.QueueFragment;
import de.test.antennapod.EspressoTestUtils;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.longClick;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.hasDescendant;
import static androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isRoot;
import static androidx.test.espresso.matcher.ViewMatchers.withClassName;
import static androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static de.test.antennapod.NthMatcher.first;
import static de.test.antennapod.EspressoTestUtils.waitForView;
import static de.test.antennapod.EspressoTestUtils.waitForViewToDisappear;
import static org.hamcrest.CoreMatchers.allOf;
import static org.hamcrest.CoreMatchers.endsWith;

/**
 * User interface tests for queue fragment.
 */
@RunWith(AndroidJUnit4.class)
public class QueueFragmentTest {

    @Rule
    public IntentsTestRule<MainActivity> activityRule = new IntentsTestRule<>(MainActivity.class, false, false);

    @Before
    public void setUp() {
        EspressoTestUtils.clearPreferences();
        EspressoTestUtils.clearDatabase();
        EspressoTestUtils.setLaunchScreen(QueueFragment.TAG);
        activityRule.launchActivity(new Intent());
    }

    @Test
    public void testLockEmptyQueue() {
        onView(first(EspressoTestUtils.actionBarOverflow())).perform(click());
        onView(withText(R.string.lock_queue)).perform(click());
        onView(allOf(withClassName(endsWith("Button")), withText(R.string.lock_queue))).perform(click());
        onView(first(EspressoTestUtils.actionBarOverflow())).perform(click());
        onView(withText(R.string.lock_queue)).perform(click());
    }

    @Test
    public void testSortEmptyQueue() {
        onView(first(EspressoTestUtils.actionBarOverflow())).perform(click());
        onView(withText(R.string.sort)).perform(click());
        onView(withText(R.string.random)).perform(click());
    }

    @Test
    public void testKeepEmptyQueueSorted() {
        onView(first(EspressoTestUtils.actionBarOverflow())).perform(click());
        onView(withText(R.string.sort)).perform(click());
        onView(withText(R.string.keep_sorted)).perform(click());
    }

    @Test
    public void testLongPressStartsMultiSelect() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        UITestUtils uiTestUtils = new UITestUtils(context);
        uiTestUtils.setup();
        try {
            uiTestUtils.addLocalFeedData(false);
            String firstTitle = uiTestUtils.hostedFeeds.get(0).getItems().get(0).getTitle();
            String secondTitle = uiTestUtils.hostedFeeds.get(1).getItems().get(0).getTitle();
            String oneSelected = context.getResources().getQuantityString(R.plurals.num_selected_label, 1,
                    1, uiTestUtils.hostedFeeds.size());

            onView(isRoot()).perform(waitForView(allOf(withText(firstTitle), isDisplayed()), 5000));
            onView(allOf(withId(R.id.drag_handle), isDescendantOfA(allOf(withId(R.id.container),
                    hasDescendant(withText(firstTitle)))))).perform(longClick());
            onView(isRoot()).perform(waitForView(allOf(withText(oneSelected), isDisplayed()), 2000));
            onView(withText(R.string.move_to_bottom_label))
                    .check(matches(withEffectiveVisibility(ViewMatchers.Visibility.VISIBLE)));

            pressBack();
            waitForViewToDisappear(withText(oneSelected), 2000);
            onView(allOf(withText(secondTitle), isDisplayed())).perform(longClick());
            onView(isRoot()).perform(waitForView(allOf(withText(oneSelected), isDisplayed()), 2000));
        } finally {
            uiTestUtils.tearDown();
        }
    }
}

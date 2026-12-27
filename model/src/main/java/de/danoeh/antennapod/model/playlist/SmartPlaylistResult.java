package de.danoeh.antennapod.model.playlist;

import androidx.annotation.NonNull;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedMedia;

import java.util.List;
import java.util.Set;

public class SmartPlaylistResult {
    private final List<FeedItem> items;
    private final Set<Integer> unavailableRules;
    private final int numUnknownLengthSkipped;

    public SmartPlaylistResult(@NonNull List<FeedItem> items, @NonNull Set<Integer> unavailableRules,
                               int numUnknownLengthSkipped) {
        this.items = items;
        this.unavailableRules = unavailableRules;
        this.numUnknownLengthSkipped = numUnknownLengthSkipped;
    }

    @NonNull
    public List<FeedItem> getItems() {
        return items;
    }

    @NonNull
    public Set<Integer> getUnavailableRules() {
        return unavailableRules;
    }

    public int getNumUnknownLengthSkipped() {
        return numUnknownLengthSkipped;
    }

    public long getTotalDuration() {
        long total = 0;
        for (FeedItem item : items) {
            total += getRemainingDuration(item);
        }
        return total;
    }

    public static long getRemainingDuration(@NonNull FeedItem item) {
        FeedMedia media = item.getMedia();
        if (media == null || media.getDuration() <= 0) {
            return 0;
        }
        return Math.max(0, media.getDuration() - media.getPosition());
    }
}

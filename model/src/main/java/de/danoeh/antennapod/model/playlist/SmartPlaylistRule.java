package de.danoeh.antennapod.model.playlist;

import androidx.annotation.NonNull;

import java.io.Serializable;

public class SmartPlaylistRule implements Serializable {
    private static final long serialVersionUID = 1L;
    public static final int COUNT_ALL = 0;
    public static final int DEFAULT_COUNT = 3;

    public enum Source {
        ALL, FEED, TAG
    }

    public enum Order {
        NEWEST, OLDEST, RANDOM
    }

    public enum MediaKind {
        ANY, AUDIO, VIDEO
    }

    private Source source = Source.ALL;
    private long feedId = 0;
    private String tag = "";
    private Order order = Order.NEWEST;
    private int count = DEFAULT_COUNT;
    private boolean downloadedOnly = false;
    private boolean favoritesOnly = false;
    private boolean inProgressOnly = false;
    private int maxAgeDays = 0;
    private String titleWords = "";
    private MediaKind mediaKind = MediaKind.ANY;

    public SmartPlaylistRule() {
    }

    public SmartPlaylistRule(@NonNull SmartPlaylistRule other) {
        source = other.source;
        feedId = other.feedId;
        tag = other.tag;
        order = other.order;
        count = other.count;
        downloadedOnly = other.downloadedOnly;
        favoritesOnly = other.favoritesOnly;
        inProgressOnly = other.inProgressOnly;
        maxAgeDays = other.maxAgeDays;
        titleWords = other.titleWords;
        mediaKind = other.mediaKind;
    }

    @NonNull
    public Source getSource() {
        return source;
    }

    public void setSourceAll() {
        source = Source.ALL;
        feedId = 0;
        tag = "";
    }

    public void setSourceFeed(long feedId) {
        source = Source.FEED;
        this.feedId = feedId;
        tag = "";
    }

    public void setSourceTag(@NonNull String tag) {
        source = Source.TAG;
        feedId = 0;
        this.tag = tag;
    }

    public long getFeedId() {
        return feedId;
    }

    @NonNull
    public String getTag() {
        return tag;
    }

    @NonNull
    public Order getOrder() {
        return order;
    }

    public void setOrder(@NonNull Order order) {
        this.order = order;
    }

    public int getCount() {
        return count;
    }

    public void setCount(int count) {
        this.count = count;
    }

    public boolean isDownloadedOnly() {
        return downloadedOnly;
    }

    public void setDownloadedOnly(boolean downloadedOnly) {
        this.downloadedOnly = downloadedOnly;
    }

    public boolean isFavoritesOnly() {
        return favoritesOnly;
    }

    public void setFavoritesOnly(boolean favoritesOnly) {
        this.favoritesOnly = favoritesOnly;
    }

    public boolean isInProgressOnly() {
        return inProgressOnly;
    }

    public void setInProgressOnly(boolean inProgressOnly) {
        this.inProgressOnly = inProgressOnly;
    }

    public int getMaxAgeDays() {
        return maxAgeDays;
    }

    public void setMaxAgeDays(int maxAgeDays) {
        this.maxAgeDays = maxAgeDays;
    }

    @NonNull
    public String getTitleWords() {
        return titleWords;
    }

    public void setTitleWords(@NonNull String titleWords) {
        this.titleWords = titleWords;
    }

    @NonNull
    public MediaKind getMediaKind() {
        return mediaKind;
    }

    public void setMediaKind(@NonNull MediaKind mediaKind) {
        this.mediaKind = mediaKind;
    }
}

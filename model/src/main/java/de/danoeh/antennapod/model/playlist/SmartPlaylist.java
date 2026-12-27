package de.danoeh.antennapod.model.playlist;

import androidx.annotation.NonNull;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class SmartPlaylist implements Serializable {
    private static final long serialVersionUID = 1L;

    private long id = 0;
    private String name = "";
    private boolean isDefault = false;
    private boolean rebuildWhenQueueEnds = false;
    private boolean rebuildOnRefresh = false;
    private int timeLimitMinutes = 0;
    private boolean autoDownload = false;
    private final ArrayList<SmartPlaylistRule> rules = new ArrayList<>();

    public SmartPlaylist() {
    }

    public SmartPlaylist(@NonNull SmartPlaylist other) {
        id = other.id;
        name = other.name;
        isDefault = other.isDefault;
        rebuildWhenQueueEnds = other.rebuildWhenQueueEnds;
        rebuildOnRefresh = other.rebuildOnRefresh;
        timeLimitMinutes = other.timeLimitMinutes;
        autoDownload = other.autoDownload;
        for (SmartPlaylistRule rule : other.rules) {
            rules.add(new SmartPlaylistRule(rule));
        }
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    @NonNull
    public String getName() {
        return name;
    }

    public void setName(@NonNull String name) {
        this.name = name;
    }

    public boolean isDefault() {
        return isDefault;
    }

    public void setDefault(boolean isDefault) {
        this.isDefault = isDefault;
    }

    public boolean isRebuildWhenQueueEnds() {
        return rebuildWhenQueueEnds;
    }

    public void setRebuildWhenQueueEnds(boolean rebuildWhenQueueEnds) {
        this.rebuildWhenQueueEnds = rebuildWhenQueueEnds;
    }

    public boolean isRebuildOnRefresh() {
        return rebuildOnRefresh;
    }

    public void setRebuildOnRefresh(boolean rebuildOnRefresh) {
        this.rebuildOnRefresh = rebuildOnRefresh;
    }

    public int getTimeLimitMinutes() {
        return timeLimitMinutes;
    }

    public void setTimeLimitMinutes(int timeLimitMinutes) {
        this.timeLimitMinutes = timeLimitMinutes;
    }

    public boolean isAutoDownload() {
        return autoDownload;
    }

    public void setAutoDownload(boolean autoDownload) {
        this.autoDownload = autoDownload;
    }

    @NonNull
    public List<SmartPlaylistRule> getRules() {
        return rules;
    }
}

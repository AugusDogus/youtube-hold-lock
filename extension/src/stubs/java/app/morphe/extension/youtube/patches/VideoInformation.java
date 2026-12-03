package app.morphe.extension.youtube.patches;

import app.morphe.extension.youtube.shared.Event;

public final class VideoInformation {
    public static final Event<Float> onPlaybackSpeedChange = null;
    public static final Event<String> onVideoIdChange = null;
    public static float getPlaybackSpeed() { throw new UnsupportedOperationException(); }
    public static void setShortsPlaybackSpeed(float speed) { throw new UnsupportedOperationException(); }
    public static void changePlaybackSpeed(float playbackSpeed) { throw new UnsupportedOperationException(); }
}

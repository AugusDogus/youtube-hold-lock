package app.morphe.extension.youtube.shared;

public enum PlayerType {
    NONE, HIDDEN, WATCH_WHILE_MINIMIZED, WATCH_WHILE_MAXIMIZED, WATCH_WHILE_FULLSCREEN;

    public static Event<PlayerType> getOnChange() { throw new UnsupportedOperationException(); }
    public static PlayerType getCurrent() { throw new UnsupportedOperationException(); }
    public boolean isMaximizedOrFullscreen() { throw new UnsupportedOperationException(); }
}

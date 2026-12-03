package app.morphe.extension.youtube.shared;

import java.util.function.Consumer;

public final class Event<T> {
    public void addObserver(Consumer<T> observer) { throw new UnsupportedOperationException(); }
    public void removeObserver(Consumer<T> observer) { throw new UnsupportedOperationException(); }
}

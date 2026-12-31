package app.t2t.offlinevoice;

interface SpeechInput extends AutoCloseable {
    interface Listener {
        void partial(String text);
        void processing();
        void result(String text);
        default void result(String text, short[] audio) { result(text); }
        void error(int code);
    }

    boolean available();
    void start(Language language, Listener listener);
    void stop(Listener listener);
    void cancel();
    @Override void close();
}

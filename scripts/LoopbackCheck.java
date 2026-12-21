import java.nio.channels.Selector;
class LoopbackCheck {
    public static void main(String[] args) throws Exception {
        try (var selector = Selector.open()) {
            if (!selector.isOpen()) throw new IllegalStateException("selector unavailable");
        }
    }
}

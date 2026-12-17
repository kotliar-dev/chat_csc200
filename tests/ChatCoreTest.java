import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public class ChatCoreTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        Path env = Files.createTempFile("chat-config", ".env");
        try {
            Files.write(env, Arrays.asList("CHAT_HOST=127.0.0.1", "CHAT_BIND_HOST=127.0.0.1", "CHAT_PORT=8000"), StandardCharsets.UTF_8);
            ChatConfig config = ChatConfig.load(env, Collections.emptyMap());
            check(config.port == 8000 && config.host.equals("127.0.0.1"), "dotenv load");
            check(ChatConfig.load(env, Collections.singletonMap("CHAT_PORT", "9000")).port == 9000, "env override");
            try { ChatConfig.load(env, Collections.singletonMap("CHAT_PORT", "70000")); throw new AssertionError("invalid port accepted"); }
            catch (java.io.IOException expected) { }
            System.out.println("PASS configuration and invalid port");
        } finally { Files.deleteIfExists(env); }
        try (ChatServer server = new ChatServer("127.0.0.1", 0)) {
            Thread t = new Thread(() -> { try { server.start(); } catch (Exception e) { throw new RuntimeException(e); } });
            t.setDaemon(true); t.start();
            BlockingQueue<String> a = new LinkedBlockingQueue<>(), b = new LinkedBlockingQueue<>(), c = new LinkedBlockingQueue<>();
            try (ChatClient first = new ChatClient("127.0.0.1", server.getPort());
                 ChatClient second = new ChatClient("127.0.0.1", server.getPort());
                 ChatClient third = new ChatClient("127.0.0.1", server.getPort())) {
                first.startListening(a::add, e -> { throw new RuntimeException(e); }, () -> {});
                second.startListening(b::add, e -> { throw new RuntimeException(e); }, () -> {});
                third.startListening(c::add, e -> { throw new RuntimeException(e); }, () -> {});
                long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (server.getClientCount() != 3 && System.nanoTime() < until) Thread.sleep(10);
                check(server.getClientCount() == 3, "three clients registered");
                String text = "Ron says привет 🐈";
                first.sendMessage(text);
                check(text.equals(b.poll(2, TimeUnit.SECONDS)), "second receives");
                check(text.equals(c.poll(2, TimeUnit.SECONDS)), "third receives");
                check(a.poll(300, TimeUnit.MILLISECONDS) == null, "sender gets no echo");
                second.sendMessage("reply");
                check("reply".equals(a.poll(2, TimeUnit.SECONDS)), "first receives reply");
                check("reply".equals(c.poll(2, TimeUnit.SECONDS)), "third receives reply");
                check(b.poll(300, TimeUnit.MILLISECONDS) == null, "second gets no echo");
                System.out.println("PASS three clients, UTF-8, bidirectional delivery and no sender echo");
            }
        }
    }
}

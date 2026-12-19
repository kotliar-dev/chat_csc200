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
            BlockingQueue<ChatMessage> a = new LinkedBlockingQueue<>(), b = new LinkedBlockingQueue<>(), c = new LinkedBlockingQueue<>();
            try (ChatClient first = new ChatClient("127.0.0.1", server.getPort(), "Ron");
                 ChatClient second = new ChatClient("127.0.0.1", server.getPort(), "Plushka");
                 ChatClient third = new ChatClient("127.0.0.1", server.getPort(), "Nastia")) {
                first.startListening(a::add, e -> { throw new RuntimeException(e); }, () -> {});
                second.startListening(b::add, e -> { throw new RuntimeException(e); }, () -> {});
                third.startListening(c::add, e -> { throw new RuntimeException(e); }, () -> {});
                long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (server.getClientCount() != 3 && System.nanoTime() < until) Thread.sleep(10);
                check(server.getClientCount() == 3, "three clients registered");
                try (ChatClient duplicate = new ChatClient("127.0.0.1", server.getPort(), "rON")) {
                    throw new AssertionError("duplicate username accepted");
                } catch (java.io.IOException expected) {
                    check(expected.getMessage().contains("already in use"), "duplicate rejection");
                }
                try (ChatClient invalid = new ChatClient("127.0.0.1", server.getPort(), "bad:name")) {
                    throw new AssertionError("invalid username accepted");
                } catch (java.io.IOException expected) { }
                try (java.net.Socket raw = new java.net.Socket("127.0.0.1", server.getPort())) {
                    raw.setSoTimeout(2000);
                    raw.getOutputStream().write("bad:name\n".getBytes(StandardCharsets.UTF_8));
                    raw.getOutputStream().flush();
                    java.io.BufferedReader response = new java.io.BufferedReader(new java.io.InputStreamReader(raw.getInputStream(), StandardCharsets.UTF_8));
                    check(response.readLine().startsWith("ERROR "), "server rejects invalid username");
                }
                String text = "Ron says привет 🐈";
                first.sendMessage(text);
                check(new ChatMessage("Ron", text).equals(b.poll(2, TimeUnit.SECONDS)), "second receives");
                check(new ChatMessage("Ron", text).equals(c.poll(2, TimeUnit.SECONDS)), "third receives");
                check(a.poll(300, TimeUnit.MILLISECONDS) == null, "sender gets no echo");
                second.sendMessage("reply");
                check(new ChatMessage("Plushka", "reply").equals(a.poll(2, TimeUnit.SECONDS)), "first receives reply");
                check(new ChatMessage("Plushka", "reply").equals(c.poll(2, TimeUnit.SECONDS)), "third receives reply");
                check(b.poll(300, TimeUnit.MILLISECONDS) == null, "second gets no echo");
                first.sendMessage("Plushka\tpretend sender");
                check(new ChatMessage("Ron", "Plushka\tpretend sender").equals(b.poll(2, TimeUnit.SECONDS)), "sender label comes from server");
                first.close();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (server.getClientCount() != 2 && System.nanoTime() < deadline) Thread.sleep(10);
                check(server.getClientCount() == 2, "username released on disconnect");
                try (ChatClient reconnected = new ChatClient("127.0.0.1", server.getPort(), "Ron")) {
                    reconnected.sendMessage("back");
                    check(new ChatMessage("Ron", "back").equals(b.poll(2, TimeUnit.SECONDS)), "username reuse and delivery");
                }
                System.out.println("PASS three clients, named messages, UTF-8, bidirectional delivery, no echo, validation, duplicate rejection, server-assigned labels and username reuse");
            }
        }
    }
}

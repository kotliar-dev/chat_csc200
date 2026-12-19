import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;

public class ChatCoreTest {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static class Peer implements AutoCloseable {
        final ChatClient client;
        final BlockingQueue<ChatClient.Event> events = new LinkedBlockingQueue<>();
        final BlockingQueue<IOException> errors = new LinkedBlockingQueue<>();
        Peer(int port, String name) throws IOException {
            client = new ChatClient("127.0.0.1", port, name);
            client.startListening(events::add, errors::add, () -> {});
        }
        ChatClient.Event waitFor(Predicate<ChatClient.Event> match) throws Exception {
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (System.nanoTime() < end) {
                ChatClient.Event event = events.poll(50, TimeUnit.MILLISECONDS);
                if (event != null && match.test(event)) return event;
            }
            throw new AssertionError("Expected event missing; errors=" + errors);
        }
        void users(String... expected) throws Exception {
            waitFor(e -> e instanceof ChatClient.Users u && new HashSet<>(u.names()).equals(Set.of(expected)));
        }
        void sent(String id) throws Exception { waitFor(e -> e.equals(new ChatClient.Sent(id))); }
        void message(String sender, String to, String text) throws Exception { waitFor(e -> e.equals(new ChatClient.Received(new ChatMessage(sender,to,text)))); }
        void noMessage() throws Exception {
            long end = System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(350);
            while (System.nanoTime()<end) {
                ChatClient.Event e=events.poll(25,TimeUnit.MILLISECONDS);
                check(!(e instanceof ChatClient.Received), "Unexpected delivery: " + e);
            }
            check(errors.isEmpty(), "Connection error: " + errors);
        }
        @Override public void close() throws IOException { client.close(); }
    }
    public static void main(String[] args) throws Exception {
        Path env=Files.createTempFile("chat", ".env");
        try {
            Files.writeString(env,"CHAT_HOST=127.0.0.1\nCHAT_BIND_HOST=127.0.0.1\nCHAT_PORT=8000\n");
            check(ChatConfig.load(env,Map.of()).port==8000,"config");
            check(ChatConfig.load(env,Map.of("CHAT_PORT","9000")).port==9000,"override");
            try { ChatConfig.load(env,Map.of("CHAT_PORT","70000")); throw new AssertionError("bad port"); } catch(IOException expected){}
        } finally { Files.deleteIfExists(env); }
        try(ChatServer server=new ChatServer("127.0.0.1",0)) {
            Thread t=new Thread(() -> {try {server.start();} catch(IOException e){throw new RuntimeException(e);}});t.setDaemon(true);t.start();
            int port=server.getPort();
            try(Peer ron=new Peer(port,"Ron"); Peer plushka=new Peer(port,"Plushka"); Peer nastia=new Peer(port,"Nastia")) {
                ron.users("Ron","Plushka","Nastia"); plushka.users("Ron","Plushka","Nastia"); nastia.users("Ron","Plushka","Nastia");
                try(ChatClient duplicate=new ChatClient("127.0.0.1",port,"rON")) {throw new AssertionError("duplicate");} catch(IOException e){check(e.getMessage().contains("already in use"),"duplicate name");}
                ron.client.sendMessage("1","pLuShKa","Secret 🐈\tПривет");
                plushka.message("Ron","Plushka","Secret 🐈\tПривет"); ron.sent("1"); nastia.noMessage(); ron.noMessage();
                System.out.println("PASS private delivery, case-insensitive lookup, no third-party delivery or sender echo, UTF-8");
                plushka.client.sendMessage("2","Ron","Reply"); ron.message("Plushka","Ron","Reply"); plushka.sent("2"); nastia.noMessage();
                nastia.client.sendMessage("3","*","Hi all"); ron.message("Nastia","*","Hi all"); plushka.message("Nastia","*","Hi all"); nastia.sent("3"); nastia.noMessage();
                System.out.println("PASS bidirectional private and group delivery");
                plushka.close(); ron.users("Ron","Nastia"); nastia.users("Ron","Nastia");
                ron.client.sendMessage("4","Plushka","Offline"); ron.waitFor(e -> e instanceof ChatClient.Rejected r && r.id().equals("4")); nastia.noMessage();
                ron.client.sendMessage("5","Ron","Self"); ron.waitFor(e -> e instanceof ChatClient.Rejected r && r.id().equals("5"));
                try(Peer back=new Peer(port,"Plushka")) {ron.users("Ron","Nastia","Plushka"); back.users("Ron","Nastia","Plushka"); ron.client.sendMessage("6","Plushka","Welcome back"); back.message("Ron","Plushka","Welcome back"); ron.sent("6");}
                System.out.println("PASS online list join/leave, offline rejection, self rejection and username reuse");
                Thread.sleep(5100); ron.client.sendMessage("7","Nastia","Still connected"); nastia.message("Ron","Nastia","Still connected"); ron.sent("7");
                System.out.println("PASS idle connection survives handshake timeout");
            }
        }
    }
}

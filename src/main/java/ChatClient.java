import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

/** UI-independent client. Events arrive on its background reader thread. */
public class ChatClient implements AutoCloseable {
    public interface Event {}
    public record Received(ChatMessage message) implements Event {}
    public record Users(List<String> names) implements Event {}
    public record Sent(String id) implements Event {}
    public record Rejected(String id, String reason) implements Event {}
    private final Socket socket;
    private final BufferedReader input;
    private final BufferedWriter output;
    private Thread readerThread;

    public ChatClient(String host, int port, String username) throws IOException {
        if (username == null || !ChatMessage.validUsername(username.trim())) throw new IOException("Invalid username");
        socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), 5000);
            input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            socket.setSoTimeout(5000);
            write("CHAT4\t" + username.trim());
            String response = input.readLine();
            if (!"OK4".equals(response)) throw new IOException(response != null && response.startsWith("ERROR ") ? response.substring(6) : "Wrong server version (requires V4)");
            socket.setSoTimeout(0);
        } catch (IOException e) { try { socket.close(); } catch (IOException ignored) {} throw e; }
    }
    private static Event parse(String line) throws IOException {
        if (line.startsWith("MSG\t")) return new Received(ChatMessage.parse(line));
        String[] p = line.split("\t", -1);
        switch (p[0]) {
            case "USERS":
                List<String> names = new ArrayList<>();
                for (int i=1; i<p.length; i++) {
                    if (!ChatMessage.validUsername(p[i])) throw new IOException("Invalid user list");
                    names.add(p[i]);
                }
                return new Users(List.copyOf(names));
            case "SENT": if (p.length == 2) return new Sent(p[1]); break;
            case "REJECT": if (p.length == 3) return new Rejected(p[1], p[2]); break;
        }
        throw new IOException("Unknown server event: " + p[0]);
    }
    public synchronized void startListening(Consumer<Event> onEvent, Consumer<IOException> onError, Runnable onDisconnected) {
        if (readerThread != null) throw new IllegalStateException("Already listening");
        readerThread = new Thread(() -> {
            try {
                String line;
                while ((line = input.readLine()) != null) onEvent.accept(parse(line));
                if (!socket.isClosed()) throw new EOFException("Server closed connection");
            } catch (IOException e) { if (!socket.isClosed()) onError.accept(e); }
            finally { try { close(); } catch (IOException ignored) {} onDisconnected.run(); }
        }, "chat-reader");
        readerThread.setDaemon(true);
        readerThread.start();
    }
    public void sendMessage(String id, String recipient, String text) throws IOException {
        if (id == null || !id.matches("[0-9]{1,18}") || !ChatMessage.validRecipient(recipient) || !ChatMessage.validText(text)) throw new IOException("Invalid message");
        write("SEND\t" + id + "\t" + recipient + "\t" + text);
    }
    private synchronized void write(String line) throws IOException {
        output.write(line); output.newLine(); output.flush();
    }
    @Override public void close() throws IOException { socket.close(); }
}

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.function.Consumer;

/** UI-independent client. Callbacks execute on its background reader thread. */
public class ChatClient implements AutoCloseable {
    private final Socket socket;
    private final BufferedReader input;
    private final BufferedWriter output;
    private Thread readerThread;

    public ChatClient(String host, int port, String username) throws IOException {
        if (username == null || !ChatMessage.validUsername(username.trim())) {
            throw new IOException("Use 1-24 characters: letters, numbers, spaces, _ or -");
        }
        socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), 5000);
            input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            socket.setSoTimeout(5000);
            sendMessage(username.trim());
            String response = input.readLine();
            if (!"OK".equals(response)) {
                throw new IOException(response != null && response.startsWith("ERROR ")
                        ? response.substring(6) : "Server did not accept username (check server version)");
            }
            socket.setSoTimeout(0);
        } catch (IOException e) {
            try { socket.close(); } catch (IOException ignored) { }
            throw e;
        }
    }

    /** Begin receiving messages. Call once per connection. */
    public synchronized void startListening(Consumer<ChatMessage> onMessage,
                                            Consumer<IOException> onError,
                                            Runnable onDisconnected) {
        Objects.requireNonNull(onMessage);
        Objects.requireNonNull(onError);
        Objects.requireNonNull(onDisconnected);
        if (readerThread != null) throw new IllegalStateException("Already listening");
        readerThread = new Thread(() -> {
            try {
                String message;
                while ((message = input.readLine()) != null) onMessage.accept(ChatMessage.parse(message));
            } catch (IOException e) {
                if (!socket.isClosed()) onError.accept(e);
            } finally {
                try { close(); } catch (IOException ignored) { }
                onDisconnected.run();
            }
        }, "chat-reader");
        readerThread.setDaemon(true);
        readerThread.start();
    }

    /** Each message occupies exactly one line in the TCP stream. */
    public synchronized void sendMessage(String message) throws IOException {
        Objects.requireNonNull(message);
        if (message.contains("\n") || message.contains("\r")) {
            throw new IllegalArgumentException("Messages must be a single line");
        }
        if (message.trim().isEmpty()) return;
        output.write(message);
        output.newLine();
        output.flush();
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}

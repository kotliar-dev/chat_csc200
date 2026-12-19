import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.Map;
import java.util.HashMap;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/** Receives messages and broadcasts them to other connected clients. */
public class ChatServer implements AutoCloseable {
    private final ServerSocket serverSocket;
    private final Set<ClientHandler> clients = ConcurrentHashMap.newKeySet();
    // Accessed only while holding the server monitor.
    private final Map<String, ClientHandler> usernames = new HashMap<>();

    public ChatServer(String bindHost, int port) throws IOException {
        // Local development only; do not expose this raw socket to the web.
        serverSocket = new ServerSocket(port, 50, InetAddress.getByName(bindHost));
    }

    public int getPort() {
        return serverSocket.getLocalPort();
    }

    synchronized int getClientCount() { return usernames.size(); }

    private synchronized boolean register(ClientHandler client, String name) throws IOException {
        if (serverSocket.isClosed()) return false;
        String key = name.toLowerCase(Locale.ROOT);
        if (usernames.containsKey(key)) {
            client.send("ERROR Username already in use");
            return false;
        }
        client.send("OK");
        client.username = name;
        usernames.put(key, client);
        return true;
    }

    private synchronized void unregister(ClientHandler client) {
        clients.remove(client);
        if (client.username != null) {
            usernames.remove(client.username.toLowerCase(Locale.ROOT), client);
        }
    }

    public void start() throws IOException {
        System.out.println("Chat server listening on " + serverSocket.getInetAddress().getHostAddress() + ":" + getPort());
        while (!serverSocket.isClosed()) {
            Socket socket;
            try {
                socket = serverSocket.accept();
            } catch (SocketException e) {
                if (serverSocket.isClosed()) break;
                throw e;
            }
            try {
                ClientHandler client = new ClientHandler(socket);
                synchronized (this) {
                    if (serverSocket.isClosed()) {
                        client.close();
                        break;
                    }
                    clients.add(client);
                    new Thread(client, "chat-client-handler").start();
                }
            } catch (IOException e) {
                socket.close();
                System.err.println("Could not initialize client: " + e.getMessage());
            }
        }
    }

    private synchronized void broadcast(String message, ClientHandler sender) {
        for (ClientHandler client : new java.util.ArrayList<>(usernames.values())) {
            if (client == sender) continue;
            try {
                client.send(sender.username + "\t" + message);
            } catch (IOException e) {
                unregister(client);
                client.close();
            }
        }
    }

    @Override
    public synchronized void close() throws IOException {
        serverSocket.close();
        for (ClientHandler client : clients) client.close();
        clients.clear();
        usernames.clear();
    }

    /** One instance and one reader thread for each connected client. */
    private class ClientHandler implements Runnable {
        private final Socket socket;
        private final BufferedReader input;
        private final BufferedWriter output;
        private String username;

        ClientHandler(Socket socket) throws IOException {
            this.socket = socket;
            input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        }

        @Override
        public void run() {
            try {
                socket.setSoTimeout(5000);
                String name = input.readLine();
                if (name == null) return;
                name = name.trim();
                if (!ChatMessage.validUsername(name)) {
                    send("ERROR Use 1-24 characters: letters, numbers, spaces, _ or -");
                    return;
                }
                if (!register(this, name)) return;
                socket.setSoTimeout(0);
                String message;
                while ((message = input.readLine()) != null) {
                    if (!message.trim().isEmpty()) broadcast(message, this);
                }
            } catch (IOException e) {
                if (!socket.isClosed()) System.err.println("Client disconnected: " + e.getMessage());
            } finally {
                unregister(this);
                close();
            }
        }

        void send(String message) throws IOException {
            output.write(message);
            output.newLine();
            output.flush();
        }

        void close() {
            try { socket.close(); } catch (IOException ignored) { }
        }
    }

    public static void main(String[] args) throws IOException {
        ChatConfig config = ChatConfig.load();
        try (ChatServer server = new ChatServer(config.bindHost, config.port)) {
            server.start();
        }
    }
}

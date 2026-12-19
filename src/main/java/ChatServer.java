import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.Map;
import java.util.HashMap;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/** Routes group and private messages and publishes online users. */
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
        client.send("OK4");
        client.username = name;
        usernames.put(key, client);
        publishUsers();
        return true;
    }

    private synchronized void unregister(ClientHandler client) {
        if (remove(client)) publishUsers();
    }

    private boolean remove(ClientHandler client) {
        clients.remove(client);
        return client.username != null && usernames.remove(ChatMessage.key(client.username), client);
    }

    // All writes to registered clients occur under the server monitor.
    private void publishUsers() {
        boolean changed;
        do {
            changed = false;
            String list = "USERS";
            for (String name : usernames.values().stream().map(c -> c.username).sorted(String.CASE_INSENSITIVE_ORDER).toList()) list += "\t" + name;
            for (ClientHandler client : new java.util.ArrayList<>(usernames.values())) {
                try { client.send(list); }
                catch (IOException e) { changed |= remove(client); client.close(); }
            }
        } while (changed);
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

    private synchronized void route(String line, ClientHandler sender) throws IOException {
        if (usernames.get(ChatMessage.key(sender.username)) != sender) return;
        String[] p = line.split("\t", 4);
        if (p.length != 4 || !p[0].equals("SEND") || !p[1].matches("[0-9]{1,18}")) throw new IOException("Invalid V4 request");
        String id = p[1], destination = p[2], text = p[3];
        if (!ChatMessage.validRecipient(destination) || !ChatMessage.validText(text)) {
            sender.send("REJECT\t" + id + "\tInvalid message"); return;
        }
        if (ChatMessage.EVERYONE.equals(destination)) {
            boolean changed = false;
            for (ClientHandler target : new java.util.ArrayList<>(usernames.values())) {
                if (target == sender) continue;
                try { target.send(new ChatMessage(sender.username, destination, text).wire()); }
                catch (IOException e) { changed |= remove(target); target.close(); }
            }
            if (changed) publishUsers();
        } else {
            ClientHandler target = usernames.get(ChatMessage.key(destination));
            if (target == null || target == sender) {
                sender.send("REJECT\t" + id + "\tRecipient unavailable"); return;
            }
            try { target.send(new ChatMessage(sender.username, target.username, text).wire()); }
            catch (IOException e) {
                remove(target); target.close(); publishUsers();
                sender.send("REJECT\t" + id + "\tRecipient disconnected"); return;
            }
        }
        // Acknowledgment only, not a copy of the message. No sender echo.
        sender.send("SENT\t" + id);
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
                if (!name.startsWith("CHAT4\t")) { send("ERROR Requires V4 client"); return; }
                name = name.substring(6).trim();
                if (!ChatMessage.validUsername(name)) {
                    send("ERROR Use 1-24 characters: letters, numbers, spaces, _ or -");
                    return;
                }
                if (!register(this, name)) return;
                socket.setSoTimeout(0);
                String message;
                while ((message = input.readLine()) != null) {
                    route(message, this);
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

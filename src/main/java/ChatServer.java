import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Receives messages and broadcasts them to other connected clients. */
public class ChatServer implements AutoCloseable {
    private final ServerSocket serverSocket;
    private final Set<ClientHandler> clients = ConcurrentHashMap.newKeySet();

    public ChatServer(String bindHost, int port) throws IOException {
        // Local development only; do not expose this raw socket to the web.
        serverSocket = new ServerSocket(port, 50, InetAddress.getByName(bindHost));
    }

    public int getPort() {
        return serverSocket.getLocalPort();
    }

    int getClientCount() { return clients.size(); }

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
        for (ClientHandler client : clients) {
            if (client == sender) continue;
            try {
                client.send(message);
            } catch (IOException e) {
                clients.remove(client);
                client.close();
            }
        }
    }

    @Override
    public synchronized void close() throws IOException {
        serverSocket.close();
        for (ClientHandler client : clients) client.close();
        clients.clear();
    }

    /** One instance and one reader thread for each connected client. */
    private class ClientHandler implements Runnable {
        private final Socket socket;
        private final BufferedReader input;
        private final BufferedWriter output;

        ClientHandler(Socket socket) throws IOException {
            this.socket = socket;
            input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        }

        @Override
        public void run() {
            try {
                String message;
                while ((message = input.readLine()) != null) {
                    if (!message.trim().isEmpty()) broadcast(message, this);
                }
            } catch (IOException e) {
                if (!socket.isClosed()) System.err.println("Client disconnected: " + e.getMessage());
            } finally {
                clients.remove(this);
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

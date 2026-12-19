import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** JavaFX view. Networking is asynchronous; history and UI are owned by the FX thread. */
public class ChatApplication extends Application {
    private final VBox messages = new VBox(10);
    private final TextField usernameInput = new TextField();
    private final TextField messageInput = new TextField();
    private final Button send = new Button("Send");
    private final Button connect = new Button("Connect");
    private final Label status = new Label("Offline");
    private final Label conversationTitle = new Label("Everyone (group)");
    private final ScrollPane scroll = new ScrollPane(messages);
    private final ListView<String> contacts = new ListView<>();
    private final Map<String, List<ChatMessage>> histories = new HashMap<>();
    private final Map<String, ChatMessage> pending = new HashMap<>();
    private final Map<String, String> drafts = new HashMap<>();
    private final Map<String, String> knownNames = new HashMap<>();
    private final Set<String> online = new HashSet<>();
    private long sequence;
    private String username = "";
    private String selected = ChatMessage.EVERYONE;
    private boolean connectedUI;
    private boolean refreshing;
    private final ExecutorService network = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "chat-network"); t.setDaemon(true); return t;
    });
    private volatile ChatClient client;
    private volatile boolean stopping;

    @Override public void start(Stage stage) {
        Label title = new Label("Portfolio chat");
        title.getStyleClass().add("heading");
        status.getStyleClass().add("status");
        usernameInput.setPromptText("Choose a username");
        HBox.setHgrow(usernameInput, Priority.ALWAYS);
        HBox identity = new HBox(10, usernameInput, connect);
        identity.setAlignment(Pos.CENTER_LEFT);
        VBox header = new VBox(12, new VBox(4, title, status), identity);
        header.getStyleClass().add("header");

        contacts.getStyleClass().add("contacts");
        contacts.setPrefWidth(158);
        contacts.setCellFactory(list -> new ListCell<>() {
            @Override protected void updateItem(String key, boolean empty) {
                super.updateItem(key, empty);
                if (empty || key == null) setText(null);
                else if (key.equals(ChatMessage.EVERYONE)) setText("Everyone (group)");
                else setText((online.contains(key) ? "● " : "○ ") + knownNames.getOrDefault(key, key));
            }
        });
        contacts.getSelectionModel().selectedItemProperty().addListener((obs, old, key) -> {
            if (!refreshing && key != null && !key.equals(selected)) {
                drafts.put(selected, messageInput.getText());
                selected = key;
                messageInput.setText(drafts.getOrDefault(key, ""));
                renderHistory(); updateComposer();
            }
        });
        Label onlineLabel = new Label("CONVERSATIONS");
        onlineLabel.getStyleClass().add("status");
        VBox sidebar = new VBox(10, onlineLabel, contacts);
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPrefWidth(180);
        VBox.setVgrow(contacts, Priority.ALWAYS);

        messages.setPadding(new Insets(18));
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("conversation");
        conversationTitle.getStyleClass().add("conversation-title");
        messageInput.setPromptText("Write a message...");
        messageInput.setTextFormatter(new TextFormatter<String>(change -> change.getControlNewText().length() <= 4000 ? change : null));
        HBox.setHgrow(messageInput, Priority.ALWAYS);
        HBox composer = new HBox(10, messageInput, send);
        composer.getStyleClass().add("composer");
        VBox center = new VBox(conversationTitle, scroll, composer);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        BorderPane root = new BorderPane(center, header, null, null, sidebar);
        Scene scene = new Scene(root, 700, 620);
        scene.getStylesheets().add(getClass().getResource("/chat.css").toExternalForm());
        connect.setOnAction(e -> connectToServer());
        usernameInput.setOnAction(e -> connectToServer());
        send.setOnAction(e -> sendMessage());
        messageInput.setOnAction(e -> sendMessage());
        refreshContacts(); setConnected(false);
        stage.setTitle("Portfolio Chat | CSC 200 | V4");
        stage.setMinWidth(480); stage.setMinHeight(360); stage.setScene(scene); stage.show();
        usernameInput.requestFocus();
    }

    private void connectToServer() {
        if (connect.isDisabled()) return;
        String name = usernameInput.getText().trim();
        if (!ChatMessage.validUsername(name)) { status.setText("Choose a valid username (1-24 characters)"); return; }
        connect.setDisable(true); usernameInput.setDisable(true); status.setText("Connecting...");
        network.execute(() -> {
            try {
                ChatConfig config = ChatConfig.load();
                ChatClient active = new ChatClient(config.host, config.port, name);
                client = active;
                if (stopping) { active.close(); return; }
                Platform.runLater(() -> {
                    if (stopping) return;
                    // A new login is a new session; do not expose previous user's history.
                    username = name; selected = ChatMessage.EVERYONE;
                    histories.clear(); pending.clear(); drafts.clear(); knownNames.clear(); online.clear(); messageInput.clear();
                    refreshContacts(); renderHistory(); setConnected(true);
                    status.setText("Online | " + username); messageInput.requestFocus();
                });
                active.startListening(event -> Platform.runLater(() -> {
                    if (client == active && !stopping) handleEvent(event);
                }), error -> Platform.runLater(() -> {
                    if (client == active && !stopping) status.setText("Connection error: " + error.getMessage());
                }), () -> Platform.runLater(() -> {
                    if (client == active && !stopping) {
                        client = null; online.clear(); pending.clear(); refreshContacts(); setConnected(false);
                        if (!status.getText().startsWith("Connection error:")) status.setText("Disconnected - reconnect to continue");
                    }
                }));
            } catch (IOException e) {
                Platform.runLater(() -> { if (!stopping) { setConnected(false); status.setText(e.getMessage()); } });
            }
        });
    }

    private void handleEvent(ChatClient.Event event) {
        if (event instanceof ChatClient.Users users) {
            online.clear();
            for (String name : users.names()) {
                String key = ChatMessage.key(name);
                if (!key.equals(ChatMessage.key(username))) { online.add(key); knownNames.put(key, name); }
            }
            refreshContacts(); updateComposer();
        } else if (event instanceof ChatClient.Received received) {
            remember(received.message());
        } else if (event instanceof ChatClient.Sent ack) {
            ChatMessage message = pending.remove(ack.id());
            if (message != null) { remember(message); status.setText("Online | " + username + " | Sent"); }
        } else if (event instanceof ChatClient.Rejected rejected) {
            ChatMessage message = pending.remove(rejected.id());
            if (message != null && conversationKey(message).equals(selected) && messageInput.getText().isEmpty()) messageInput.setText(message.text());
            status.setText("Send failed: " + rejected.reason());
        }
    }

    private void sendMessage() {
        ChatClient active = client;
        String text = messageInput.getText();
        if (!connectedUI || active == null || !ChatMessage.validText(text) || !canSend()) return;
        String destination = selected.equals(ChatMessage.EVERYONE) ? selected : knownNames.get(selected);
        String id = Long.toString(++sequence);
        pending.put(id, new ChatMessage(username, destination, text));
        messageInput.clear(); drafts.remove(selected);
        network.execute(() -> {
            try { active.sendMessage(id, destination, text); }
            catch (IOException e) {
                Platform.runLater(() -> {
                    if (client == active && !stopping) handleEvent(new ChatClient.Rejected(id, e.getMessage()));
                });
            }
        });
    }

    private boolean outgoing(ChatMessage message) { return ChatMessage.key(message.sender()).equals(ChatMessage.key(username)); }
    private String conversationKey(ChatMessage message) {
        return message.group() ? ChatMessage.EVERYONE : ChatMessage.key(outgoing(message) ? message.recipient() : message.sender());
    }
    private void remember(ChatMessage message) {
        String key = conversationKey(message);
        if (!message.group()) knownNames.putIfAbsent(key, outgoing(message) ? message.recipient() : message.sender());
        histories.computeIfAbsent(key, ignored -> new ArrayList<>()).add(message);
        refreshContacts();
        if (key.equals(selected)) {
            boolean atBottom = scroll.getVvalue() >= .98 || messages.getHeight() <= scroll.getViewportBounds().getHeight();
            showMessage(message);
            if (atBottom || outgoing(message)) scrollBottom();
        }
    }
    private void refreshContacts() {
        Set<String> keys = new HashSet<>(online);
        keys.addAll(histories.keySet()); keys.add(selected); keys.remove(ChatMessage.EVERYONE);
        List<String> ordered = new ArrayList<>(keys); Collections.sort(ordered); ordered.add(0, ChatMessage.EVERYONE);
        refreshing = true;
        contacts.getItems().setAll(ordered);
        contacts.getSelectionModel().select(selected);
        contacts.refresh(); refreshing = false;
    }
    private void renderHistory() {
        messages.getChildren().clear();
        conversationTitle.setText(selected.equals(ChatMessage.EVERYONE) ? "Everyone (group)" : "Private chat with " + knownNames.getOrDefault(selected, selected));
        for (ChatMessage message : histories.getOrDefault(selected, List.of())) showMessage(message);
        scrollBottom();
    }
    private void scrollBottom() { Platform.runLater(() -> { scroll.applyCss(); scroll.layout(); scroll.setVvalue(scroll.getVmax()); }); }
    private void showMessage(ChatMessage message) {
        boolean own = outgoing(message);
        Label name = new Label(own ? "You" : message.sender()); name.getStyleClass().add("sender-name");
        Label bubble = new Label(message.text()); bubble.setWrapText(true); bubble.setMaxWidth(340);
        bubble.getStyleClass().add("message-bubble");
        if (own) { bubble.getStyleClass().add("outgoing-bubble"); name.getStyleClass().add("outgoing-name"); }
        VBox messageBox = new VBox(4, name, bubble);
        messageBox.setAlignment(own ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        HBox row = new HBox(messageBox); row.setAlignment(own ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        messages.getChildren().add(row);
    }
    private boolean canSend() { return connectedUI && (selected.equals(ChatMessage.EVERYONE) || online.contains(selected)); }
    private void updateComposer() {
        send.setDisable(!canSend()); messageInput.setDisable(!canSend());
        messageInput.setPromptText(connectedUI && !canSend() ? "Recipient is offline" : "Write a message...");
    }
    private void setConnected(boolean value) {
        connectedUI = value; connect.setDisable(value); usernameInput.setDisable(value); updateComposer();
    }
    @Override public void stop() {
        stopping = true;
        ChatClient active = client;
        if (active != null) try { active.close(); } catch (IOException ignored) {}
        network.shutdownNow();
    }
    public static void main(String[] args) { launch(args); }
}

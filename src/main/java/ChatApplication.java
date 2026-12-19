import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javafx.geometry.Pos;

/** JavaFX view; all socket work stays off the JavaFX application thread. */
public class ChatApplication extends Application {
    private final VBox messages = new VBox(10);
    private final TextField usernameInput = new TextField();
    private final TextField messageInput = new TextField();
    private final Button send = new Button("Send");
    private final Button connect = new Button("Connect");
    private final Label status = new Label("Offline");
    private final ScrollPane scroll = new ScrollPane(messages);
    private final ExecutorService network = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "chat-network");
        thread.setDaemon(true);
        return thread;
    });
    private volatile ChatClient client;
    private volatile boolean stopping;

    @Override
    public void start(Stage stage) {
        Label title = new Label("Portfolio chat");
        title.getStyleClass().add("heading");
        status.getStyleClass().add("status");
        VBox headerText = new VBox(4, title, status);
        usernameInput.setPromptText("Choose a username");
        usernameInput.setPrefColumnCount(12);
        HBox.setHgrow(usernameInput, Priority.ALWAYS);
        HBox identity = new HBox(10, usernameInput, connect);
        identity.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        VBox header = new VBox(12, headerText, identity);
        header.getStyleClass().add("header");

        messages.setPadding(new Insets(18));
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("conversation");
        messages.heightProperty().addListener((obs, old, value) -> scroll.setVvalue(1));
        messageInput.setPromptText("Write a message...");
        HBox.setHgrow(messageInput, Priority.ALWAYS);
        HBox composer = new HBox(10, messageInput, send);
        composer.getStyleClass().add("composer");
        BorderPane root = new BorderPane(scroll, header, null, composer, null);
        Scene scene = new Scene(root, 520, 620);
        scene.getStylesheets().add(getClass().getResource("/chat.css").toExternalForm());
        connect.setOnAction(event -> connectToServer());
        usernameInput.setOnAction(event -> connectToServer());
        send.setOnAction(event -> sendMessage());
        messageInput.setOnAction(event -> sendMessage());
        setConnected(false);
        stage.setTitle("Portfolio Chat | CSC 200");
        stage.setMinWidth(380);
        stage.setMinHeight(320);
        stage.setScene(scene);
        stage.show();
        usernameInput.requestFocus();
    }

    private void connectToServer() {
        if (connect.isDisabled()) return;
        String username = usernameInput.getText().trim();
        if (!ChatMessage.validUsername(username)) {
            status.setText("Choose a valid username (1-24 characters)");
            return;
        }
        connect.setDisable(true);
        usernameInput.setDisable(true);
        status.setText("Connecting...");
        network.execute(() -> {
            try {
                ChatConfig config = ChatConfig.load();
                ChatClient connected = new ChatClient(config.host, config.port, username);
                client = connected;
                if (stopping) { connected.close(); return; }
                Platform.runLater(() -> {
                    if (stopping) return;
                    setConnected(true);
                    status.setText("Online | " + username);
                    messageInput.requestFocus();
                });
                connected.startListening(
                    message -> Platform.runLater(() -> {
                        if (client == connected && !stopping) showMessage(message, false);
                    }),
                    error -> Platform.runLater(() -> {
                        if (client == connected && !stopping) status.setText("Connection error: " + error.getMessage());
                    }),
                    () -> Platform.runLater(() -> {
                        if (client == connected && !stopping) {
                            client = null;
                            setConnected(false);
                            status.setText("Disconnected - reconnect to continue");
                        }
                    }));
            } catch (IOException error) {
                Platform.runLater(() -> {
                    if (!stopping) { setConnected(false); status.setText(error.getMessage()); }
                });
            }
        });
    }

    private void sendMessage() {
        String message = messageInput.getText();
        String username = usernameInput.getText().trim();

        ChatClient current = client;

        if (current == null || message.trim().isEmpty()) return;
        if (message.contains("\n") || message.contains("\r")) return;

        messageInput.clear();

        network.execute(() -> {
            try {
                current.sendMessage(message);

                Platform.runLater(() -> {
                    if (client == current && !stopping) {
                        showMessage(
                                new ChatMessage(username, message),
                                true
                        );

                        status.setText("Online | " + username + " | Sent");
                    }
                });

            } catch (IOException error) {
                Platform.runLater(() -> {
                    if (!stopping && client == current) {
                        status.setText("Send failed: " + error.getMessage());
                    }
                });
            }
        });
    }

    private void showMessage(ChatMessage message, boolean outgoing) {
        Label name = new Label(outgoing ? "You" : message.sender());
        name.getStyleClass().add("sender-name");

        Label bubble = new Label(message.text());
        bubble.setWrapText(true);
        bubble.setMaxWidth(340);

        bubble.getStyleClass().add("message-bubble");

        if (outgoing) {
            bubble.getStyleClass().add("outgoing-bubble");
            name.getStyleClass().add("outgoing-name");
        }

        VBox messageBox = new VBox(4, name, bubble);
        messageBox.setAlignment(
                outgoing ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT
        );

        HBox row = new HBox(messageBox);
        row.setAlignment(
                outgoing ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT
        );

        messages.getChildren().add(row);
    }

    private void setConnected(boolean connected) {
        send.setDisable(!connected);
        messageInput.setDisable(!connected);
        connect.setDisable(connected);
        usernameInput.setDisable(connected);
    }

    @Override
    public void stop() {
        stopping = true;
        ChatClient current = client;
        if (current != null) {
            try { current.close(); } catch (IOException ignored) { }
        }
        network.shutdownNow();
    }

    public static void main(String[] args) { launch(args); }
}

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

/** JavaFX view; all socket work stays off the JavaFX application thread. */
public class ChatApplication extends Application {
    private final VBox messages = new VBox(10);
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
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(12, headerText, spacer, connect);
        header.getStyleClass().add("header");
        header.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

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
        send.setOnAction(event -> sendMessage());
        messageInput.setOnAction(event -> sendMessage());
        setConnected(false);
        stage.setTitle("Portfolio Chat | CSC 200");
        stage.setMinWidth(380);
        stage.setMinHeight(320);
        stage.setScene(scene);
        stage.show();
        connectToServer();
    }

    private void connectToServer() {
        connect.setDisable(true);
        status.setText("Connecting...");
        network.execute(() -> {
            try {
                ChatConfig config = ChatConfig.load();
                ChatClient connected = new ChatClient(config.host, config.port);
                client = connected;
                if (stopping) { connected.close(); return; }
                Platform.runLater(() -> {
                    if (stopping) return;
                    setConnected(true);
                    status.setText("Online");
                    messageInput.requestFocus();
                });
                connected.startListening(
                    message -> Platform.runLater(() -> {
                        if (client == connected && !stopping) showMessage(message);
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
        ChatClient current = client;
        if (current == null || message.trim().isEmpty()) return;
        if (message.contains("\n") || message.contains("\r")) return;
        messageInput.clear();
        network.execute(() -> {
            try {
                current.sendMessage(message);
                // No local echo in V2. The sender's text is not added to the view.
                Platform.runLater(() -> {
                    if (client == current && !stopping) status.setText("Online | Sent");
                });
            } catch (IOException error) {
                Platform.runLater(() -> {
                    if (!stopping && client == current) status.setText("Send failed: " + error.getMessage());
                });
            }
        });
    }

    private void showMessage(String message) {
        Label bubble = new Label(message);
        bubble.setWrapText(true);
        bubble.setMaxWidth(340);
        bubble.getStyleClass().add("message-bubble");
        messages.getChildren().add(bubble);
    }

    private void setConnected(boolean connected) {
        send.setDisable(!connected);
        messageInput.setDisable(!connected);
        connect.setDisable(connected);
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

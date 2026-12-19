import java.io.IOException;
import java.util.Scanner;

/** Temporary interface to test the networking layer before building JavaFX. */
public class ConsoleChat {
    public static void main(String[] args) throws IOException {
        ChatConfig config = ChatConfig.load();
        try (Scanner keyboard = new Scanner(System.in)) {
            System.out.print("Username: ");
            if (!keyboard.hasNextLine()) return;
            try (ChatClient client = new ChatClient(config.host, config.port, keyboard.nextLine())) {
                client.startListening(message -> System.out.println(message.sender() + ": " + message.text()),
                        error -> System.err.println(error.getMessage()),
                        () -> System.out.println("Disconnected from server."));
                System.out.println("Connected! Type a message or /quit to exit.");
                while (keyboard.hasNextLine()) {
                    String message = keyboard.nextLine();
                    if (message.equals("/quit")) break;
                    client.sendMessage(message);
                }
            }
        }
    }
}

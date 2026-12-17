import java.io.IOException;
import java.util.Scanner;

/** Temporary interface to test the networking layer before building JavaFX. */
public class ConsoleChat {
    public static void main(String[] args) throws IOException {
        ChatConfig config = ChatConfig.load();
        try (ChatClient client = new ChatClient(config.host, config.port);
             Scanner keyboard = new Scanner(System.in)) {
            client.startListening(System.out::println,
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

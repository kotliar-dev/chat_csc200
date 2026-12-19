import java.io.IOException;
import java.util.Scanner;

/** Console test client for the V4 protocol. */
public class ConsoleChat {
    public static void main(String[] args) throws IOException {
        ChatConfig config = ChatConfig.load();
        try (Scanner keyboard = new Scanner(System.in)) {
            System.out.print("Username: ");
            if (!keyboard.hasNextLine()) return;
            try (ChatClient client = new ChatClient(config.host, config.port, keyboard.nextLine())) {
                client.startListening(event -> System.out.println(event), error -> System.err.println(error.getMessage()), () -> System.out.println("Disconnected"));
                System.out.println("Type a group message, /to NAME|message for private chat, or /quit.");
                long id = 0;
                while (keyboard.hasNextLine()) {
                    String line = keyboard.nextLine();
                    if (line.equals("/quit")) break;
                    String recipient = ChatMessage.EVERYONE;
                    if (line.startsWith("/to ")) {
                        int separator = line.indexOf('|');
                        if (separator < 0) { System.out.println("Use /to NAME|message"); continue; }
                        recipient = line.substring(4, separator); line = line.substring(separator + 1);
                    }
                    try { client.sendMessage(Long.toString(++id), recipient, line); }
                    catch (IOException e) { System.err.println(e.getMessage()); }
                }
            }
        }
    }
}

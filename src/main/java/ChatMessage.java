import java.io.IOException;
import java.util.Locale;

/** Sender and destination are assigned by the server. '*' means group chat. */
public record ChatMessage(String sender, String recipient, String text) {
    public static final String EVERYONE = "*";
    public static boolean validUsername(String name) {
        return name != null && name.matches("[\\p{L}\\p{N} _-]{1,24}") && !name.isBlank();
    }
    public static String key(String name) { return name.toLowerCase(Locale.ROOT); }
    public static boolean validRecipient(String name) { return EVERYONE.equals(name) || validUsername(name); }
    public static boolean validText(String text) {
        return text != null && !text.isBlank() && text.length() <= 4000 && !text.contains("\n") && !text.contains("\r");
    }
    public boolean group() { return EVERYONE.equals(recipient); }
    public static ChatMessage parse(String line) throws IOException {
        String[] p = line.split("\t", 4);
        if (p.length != 4 || !p[0].equals("MSG") || !validUsername(p[1]) || !validRecipient(p[2]) || !validText(p[3]))
            throw new IOException("Invalid message from server");
        return new ChatMessage(p[1], p[2], p[3]);
    }
    public String wire() { return "MSG\t" + sender + "\t" + recipient + "\t" + text; }
}

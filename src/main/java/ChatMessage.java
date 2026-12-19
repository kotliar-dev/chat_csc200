/** A received message with a server-assigned sender label. */
public record ChatMessage(String sender, String text) {
    public static boolean validUsername(String name) {
        return name != null && name.matches("[\\p{L}\\p{N} _-]{1,24}") && !name.isBlank();
    }

    public static ChatMessage parse(String line) throws java.io.IOException {
        int separator = line.indexOf('\t');
        if (separator < 1 || !validUsername(line.substring(0, separator))) {
            throw new java.io.IOException("Invalid message from server");
        }
        return new ChatMessage(line.substring(0, separator), line.substring(separator + 1));
    }
}

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

/** Connection settings live outside the Java source. Environment overrides .env. */
public final class ChatConfig {
    public final String host;
    public final String bindHost;
    public final int port;

    private ChatConfig(String host, String bindHost, int port) {
        this.host = host;
        this.bindHost = bindHost;
        this.port = port;
    }

    public static ChatConfig load() throws IOException {
        return load(Paths.get(".env"), System.getenv());
    }

    static ChatConfig load(Path file, Map<String, String> environment) throws IOException {
        Map<String, String> settings = new HashMap<>();
        if (Files.exists(file)) {
            for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int equals = line.indexOf('=');
                if (equals < 1) throw new IOException("Invalid setting in .env: expected KEY=VALUE");
                String key = line.substring(0, equals).trim();
                String value = line.substring(equals + 1).trim();
                if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\""))
                        || (value.startsWith("'") && value.endsWith("'")))) {
                    value = value.substring(1, value.length() - 1);
                }
                settings.put(key, value);
            }
        }
        settings.putAll(environment);
        String host = require(settings, "CHAT_HOST");
        String bind = require(settings, "CHAT_BIND_HOST");
        int port;
        try { port = Integer.parseInt(require(settings, "CHAT_PORT")); }
        catch (NumberFormatException e) { throw new IOException("CHAT_PORT must be a number", e); }
        if (port < 1 || port > 65535) throw new IOException("CHAT_PORT must be between 1 and 65535");
        return new ChatConfig(host, bind, port);
    }

    private static String require(Map<String, String> settings, String key) throws IOException {
        String value = settings.get(key);
        if (value == null || value.trim().isEmpty()) {
            throw new IOException("Missing " + key + ". Copy .env.example to .env in the working directory.");
        }
        return value.trim();
    }
}

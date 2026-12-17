# Portfolio Chat V2 — CSC 200

Changes from V1: connection configuration is outside the Java sources, the server forwards a message only to other clients, and a JavaFX desktop interface is available. Usernames are reserved for the next worksheet iteration.

## Setup (Windows / IDE)

1. Open the extracted `portfolio-chat-v2` directory as a Maven project using JDK 17 or 21 (21 recommended). Maven downloads JavaFX 21.0.2. JavaFX is not part of the JDK.
2. In the project root, copy `.env.example` to `.env` (PowerShell: `Copy-Item .env.example .env`). Ensure Windows does not append `.txt`. Keep the IDE run configuration's working directory set to the project root.
3. Run `ChatServer.main()` in your IDE. Alternatively, run `mvn compile` and then `java -cp target/classes ChatServer` in a terminal from the project root.
4. Run `mvn javafx:run` from another terminal, and the same command in a third terminal to open a second window. You can also use your IDE's Maven tool window. Alternatively, if you already have a JavaFX SDK configured, run ChatApplication with JavaFX controls enabled and src/main/resources on the classpath.
5. Send a message from either window. The other window displays the text; the sender sees only a status change. A third window will also receive it. Close and reopen a client to test reconnection.

## Configuration

`CHAT_HOST` is the server the client connects to, `CHAT_BIND_HOST` is the interface the server listens on, and `CHAT_PORT` is shared. OS environment variables override `.env`. The simple loader accepts KEY=VALUE, whole-line comments, and optionally matching quotes, not shell expansions or multiline values. `.env` is ignored by Git. Localhost and port 8000 are sample values, not credentials. Configuration separation is not encryption or access control.

## Files

- `ChatConfig.java`: loads and validates settings.
- `ChatServer.java`: TCP server with one thread per client and a thread-safe set of connected handlers.
- `ChatClient.java`: reusable TCP client with callbacks.
- `ConsoleChat.java`: console alternative for debugging.
- `ChatApplication.java`: JavaFX interface, with background networking and UI updates on the FX thread.
- `chat.css`: navy UI styling.
- `tests/ChatCoreTest.java`: standalone core smoke test (no JavaFX dependency).

## Core test (without JavaFX)

PowerShell, from the project root:

```
New-Item -ItemType Directory -Force out | Out-Null
javac -encoding UTF-8 -d out src/main/java/ChatConfig.java src/main/java/ChatServer.java src/main/java/ChatClient.java src/main/java/ConsoleChat.java tests/ChatCoreTest.java
java -cp out ChatCoreTest
```

Core test passed with JDK 21 targeting Java 17. JavaFX/Maven were unavailable in the test environment, so the GUI and Maven dependency resolution are not yet verified.

## Limitations

This is a local classroom prototype. Every connected client other than the sender receives each message; there is no recipient selection, authentication, encryption, message persistence, delivery acknowledgment, or browser integration. 'Sent' means the local socket write succeeded, not that a recipient received it. Keep the bind host on loopback until proper private routing, authentication, transport security, rate limits, and deployment are designed. A slow client may hold up the synchronized broadcast. The absence of a local outgoing bubble is intentional for V2; we can revisit it for worksheet step 6.

# Portfolio Chat V3 — CSC 200

V3 adds usernames to the existing V2 JavaFX and TCP chat. The server registers each username during a handshake, rejects duplicate names (case-insensitive), and attaches the registered sender name to every received message. The GUI prompts for a name before connecting and displays the sender above each received bubble. Outgoing messages remain hidden for this iteration.

## Setup (Windows / IntelliJ)

Stop all V2 clients and the V2 server first; the wire protocol has changed. Extract V3 into a new folder, open as a Maven project with JDK 17 or 21 (21 recommended), and copy your existing `.env` into the new project root (or `Copy-Item .env.example .env`). Keep the IDE working directory set to the project root.

Run `ChatServer.main()` in the IDE or run `mvn compile` then `java -cp target/classes ChatServer` from the project root. Launch two clients using `mvn javafx:run` in separate terminals. If Maven is not on PATH, use IntelliJ's Maven tool window or the same bundled Maven PATH fix used for V2.

Choose Ron in one window and Plushka in the other, click Connect, and exchange messages. Try a third client with the name `ron`: it should show "Username already in use" and allow another name. Close Ron's window and reconnect with that name to test cleanup. Names may contain letters, numbers, spaces, underscores and hyphens, 1–24 characters after trimming.

## Architecture

- ChatConfig: unchanged `.env` and environment-variable settings.
- ChatServer: one handler thread per socket; a synchronized HashMap maps normalized usernames to connected handlers. A set tracks all sockets, including those still signing in.
- ChatClient: sends the username as the first line, waits for `OK` or `ERROR ...`, then listens for messages on a background thread.
- ChatMessage: Java record with sender and text. Wire messages from the server use `sender<TAB>text`; the first tab separates the fields. User-supplied text is never treated as the sender label.
- ChatApplication: username input, connection status, named incoming bubbles; no outgoing bubbles yet.
- ConsoleChat: console client, now asks for a username.

## Core test (no JavaFX dependency)

PowerShell from the project root:

```
New-Item -ItemType Directory -Force out | Out-Null
javac --release 17 -encoding UTF-8 -d out src/main/java/ChatConfig.java src/main/java/ChatServer.java src/main/java/ChatClient.java src/main/java/ChatMessage.java src/main/java/ConsoleChat.java tests/ChatCoreTest.java
java -cp out ChatCoreTest
```

Core test passed on JDK 21 targeting Java 17: configuration, invalid port, three clients, named messages, Unicode, no sender echo, invalid and duplicate names, server-assigned labels, and username reuse after disconnection. JavaFX/Maven unavailable in the assistant's environment; V3 GUI compilation and testing remain pending on the student's PC. V2 GUI was successfully tested by the student.

## Limitations

Local classroom prototype: keep `.env` bind address on loopback. Usernames are display names, not authenticated identities. Every other connected client still receives each message. No TLS, private routing, browser integration, rate limits, message persistence, or delivery acknowledgment. Slow clients can delay synchronized broadcasts; line input is not size-limited. 'Sent' means a socket write succeeded, not confirmed receipt. V3 clients and V2 servers are incompatible.

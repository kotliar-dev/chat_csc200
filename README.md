# Portfolio Chat V4 — CSC 200, question 7

Private messages, online users, separate in-memory conversations/drafts, purple outgoing bubbles, and dark scrollbars. The server acknowledges accepted sends without echoing their text. The UI keeps its own copy until the acknowledgment arrives.

## Upgrade (Windows / IntelliJ)

1. Stop all older chat clients and the server. V4 is intentionally incompatible with V3.
2. Extract this archive into a new directory, or copy its contents over your V3 project after backing up your edits. Keep your existing `.env` (not included); if missing, copy `.env.example` to `.env`.
3. Open a terminal **in the directory containing V4's pom.xml**. Verify with `Get-Location` and `Select-String -Path pom.xml -Pattern '<version>4.0</version>'`.
4. `mvn clean compile` (JDK 21 recommended).
5. `java -cp target/classes ChatServer` in that terminal, or launch ChatServer in IntelliJ with the V4 project root as working directory.
6. Run `mvn javafx:run` in three separate terminals in the same directory. Each window title should include V4.

## Test with Ron, Plushka and Nastia

- Connect all three; verify their names appear in each other's sidebar.
- Ron selects Plushka and sends a secret. Plushka selects Ron and sees it; Nastia cannot see it in any conversation.
- Reply privately; switch to Everyone (group) and send a group message. All three should see the group message, but not the private exchange in their group histories.
- Switch back to private chats to verify separate histories. Close Plushka's window. Her prior chat remains in Ron's sidebar as offline, and the send controls disable while it is selected.
- Reconnect using Plushka; online status should update. Send enough messages to inspect the dark scrollbar. If reading older messages, incoming messages should not force the view to the bottom.

## Architecture

- `ChatConfig`: unchanged external settings.
- `ChatServer`: synchronized HashMap of username keys to client handlers; group broadcasts iterate over users, direct messages perform a single lookup. Publishes presence lists after membership changes.
- `ChatMessage`: sender, recipient, text; `*` is the group destination.
- `ChatClient`: background reader parses distinct events for messages, presence, acceptance and rejection. The V4 handshake uses `CHAT4` and `OK4`.
- `ChatApplication`: JavaFX thread owns a HashMap of ArrayList histories, pending sends, drafts and selected recipient; a background executor sends network requests. The server's `SENT` event carries only the request ID, not the message itself. Histories and drafts reset at new login.
- `ConsoleChat`: updated for the V4 protocol; type `/to Plushka|Hello` for a private message.

## Core tests (no JavaFX required)

```
New-Item -ItemType Directory -Force out | Out-Null
javac --release 17 -encoding UTF-8 -d out src/main/java/ChatConfig.java src/main/java/ChatServer.java src/main/java/ChatClient.java src/main/java/ChatMessage.java src/main/java/ConsoleChat.java tests/ChatCoreTest.java
java -cp out ChatCoreTest
```

Passed on JDK 21 targeting Java 17: configuration, invalid port, three simultaneous clients, private routing, no third-party delivery or sender echo, UTF-8, bidirectional private/group delivery, duplicate names, online list updates, offline/self rejection, username reuse, and idle connections beyond the handshake timeout. JavaFX libraries and Maven are unavailable in the test environment; compilation and testing of the GUI remain pending on the student's PC.

## Limitations

Local classroom prototype only; keep bind address on loopback. Display names are not authenticated accounts, direct messages are not encrypted, and online users can choose a released name. Acknowledgment indicates server-side processing, not recipient reading or guaranteed delivery. Group acknowledgments do not imply every recipient received the message. Histories are in memory and not persisted. Slow clients can delay synchronized server operations. No rate limits or bounded line reader. Browser/portfolio integration is not implemented.

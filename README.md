# kotlin-http-server

This is a simple http server written from scratch for practise.
It parses HTTP manually and uses a bunch of fun tech I wanted to try out.

It uses:
- Java Virtual Threads
- Java net
- Java IO
- Kotlin Coroutines with Virtual Threads as a Dispatcher
- Kotlinx Serialization

On my local machine it easily processes 30k request/sec.

### Design Decisions

Use the Server as a Function Paradigm inspired by Javalin with and use a Routing DSL inspired by Jetbrains' KTOR.
Utilize the new Java Virtual Threads Executor as a Coroutine Dispatcher.

I wanted to check how fast this can get and how difficult it would be to implement.

### Inspirations

- Javalin -> Server as a Function Paradigm
- KTOR -> Routing DSL + Coroutines 
- Helidon -> Virtual Thread based server using Java 1.1 Apis

### Future Experimentation

- Implement the same Server using Java NIO using Channels as this might be even faster
- Implement the same Server using kotlinx io + maybe okio
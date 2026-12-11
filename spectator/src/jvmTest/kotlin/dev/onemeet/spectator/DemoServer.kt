package dev.onemeet.spectator

import java.io.File

/**
 * A results server on 127.0.0.1 with the test meet (two sessions, results, scores) for trying the apps
 * by hand and for CI's iOS screenshots: `./gradlew :spectator:demoServer` (`-Pport=8090`,
 * `-PlinkFile=<file>` also writes the meet's link there). Runs until stopped.
 */
fun main(args: Array<String>) {
    val port = args.getOrNull(0)?.toInt() ?: 8090
    val server = TestServer(port)
    val meet = server.create()
    server.publish(meet, TestMeet.docs(swum = true))
    args.getOrNull(1)?.let { File(it).writeText(meet.url) }
    println("The test meet is live at ${meet.url}")
    Thread.currentThread().join()
}

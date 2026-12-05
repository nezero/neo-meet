package dev.onemeet.data.tools

import dev.onemeet.data.ChangeBatch
import dev.onemeet.data.MeetFile
import dev.onemeet.data.history.Change
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.io.path.copyTo
import kotlin.io.path.exists
import kotlin.system.exitProcess

private const val USAGE = """One Meet change-history tool. Never modifies the meet file (it works on a copy).

  log     <meet>                      every action: number, time, description, number of changes
  record  <meet> <record-id>          every change to one team, athlete, event or entry
  show    <meet> <action>             the changes of one action, as stored (JSON)
  verify  <meet>                      replay the whole history and compare it with the file
  restore <meet> <action|time> <out>  write a new meet file as it was right after an action,
                                      or at a local time like 2026-12-12T09:30
Run with Gradle:  ./gradlew :data:meetHistory --args="log /path/to/meet.onemeet" """

private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

private fun time(millis: Long) = TIME.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

fun main(args: Array<String>) {
    val code = try {
        run(args.toList(), ::println)
    } catch (e: Exception) {
        System.err.println("Error: ${e.message}")
        1
    }
    exitProcess(code)
}

/** Runs one command, writing output lines to [out]. Returns the process exit code. */
fun run(args: List<String>, out: (String) -> Unit): Int {
    val command = args.getOrNull(0)
    val meet = args.getOrNull(1)?.let(Path::of)
    if (command == null || meet == null) {
        out(USAGE)
        return 2
    }
    if (!meet.exists()) throw IllegalArgumentException("No such file: $meet")
    return withCopy(meet) { file ->
        val repo = file.repository
        when (command) {
            "log" -> {
                repo.batches().forEach { out(it.line()) }
                0
            }
            "record" -> {
                val id = args.getOrNull(2) ?: return@withCopy usage(out)
                val batches = repo.batches().associateBy { it.id }
                val changes = repo.changesFor(id)
                if (changes.isEmpty()) out("No changes recorded for '$id'")
                changes.forEach { c ->
                    val b = batches.getValue(c.batchId)
                    out("#${b.id}  ${time(b.at)}  ${b.description}")
                    out("    ${Change.encode(c.change)}")
                }
                0
            }
            "show" -> {
                val id = args.getOrNull(2)?.toLongOrNull() ?: return@withCopy usage(out)
                val batch = repo.batches().firstOrNull { it.id == id } ?: throw IllegalArgumentException("No action #$id")
                out(batch.line())
                repo.changesOfBatch(id).forEach { out("    ${it.seq}  ${Change.encode(it.change)}") }
                0
            }
            "verify" -> {
                val problem = file.verifyHistory()
                if (problem == null) {
                    val actions = repo.batches().size
                    out("OK: replaying $actions ${if (actions == 1) "action" else "actions"} (${repo.changes().size} changes) reproduces the meet exactly")
                    0
                } else {
                    out("MISMATCH: $problem")
                    1
                }
            }
            "restore" -> {
                val point = args.getOrNull(2) ?: return@withCopy usage(out)
                val target = args.getOrNull(3)?.let(Path::of) ?: return@withCopy usage(out)
                val batchId = point.toLongOrNull() ?: run {
                    val millis = LocalDateTime.parse(point).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    repo.lastBatchAtOrBefore(millis) ?: throw IllegalArgumentException("The meet didn't exist yet at $point")
                }
                val batch = repo.batches().firstOrNull { it.id == batchId } ?: throw IllegalArgumentException("No action #$batchId")
                file.restoreTo(batchId, target)
                out("Wrote $target: the meet right after ${batch.line()}")
                0
            }
            else -> usage(out)
        }
    }
}

private fun usage(out: (String) -> Unit): Int {
    out(USAGE)
    return 2
}

private fun ChangeBatch.line() = "#$id  ${time(at)}  $description  ($changeCount ${if (changeCount == 1L) "change" else "changes"})"

/** Opens a temporary copy of [meet], so neither inspection nor a format upgrade touches the original. */
private fun <R> withCopy(meet: Path, block: (MeetFile) -> R): R {
    val dir = Files.createTempDirectory("onemeet-history")
    val copy = dir.resolve("copy.${MeetFile.EXTENSION}")
    try {
        meet.copyTo(copy)
        return MeetFile.open(copy).use(block)
    } finally {
        dir.toFile().deleteRecursively()
    }
}

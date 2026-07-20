package io.mcol.behave.benchmarks

import io.mcol.behave.gherkin.GherkinTable
import org.openjdk.jmh.annotations.*
import java.util.concurrent.TimeUnit

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Thread)
@Fork(1)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
open class TableOperationsBenchmarks {

    private lateinit var smallTable: GherkinTable
    private lateinit var mediumTable: GherkinTable
    private lateinit var largeTable: GherkinTable

    @Setup
    fun setup() {
        smallTable = GherkinTable(
            headers = listOf("name", "age", "city"),
            rows = listOf(
                listOf("Alice", "30", "NYC"),
                listOf("Bob", "25", "LA"),
                listOf("Charlie", "35", "Chicago"),
            ),
        )

        val mediumRows = (1..50).map { i ->
            listOf("User$i", (20 + i % 50).toString(), "City$i")
        }
        mediumTable = GherkinTable(
            headers = listOf("name", "age", "city"),
            rows = mediumRows,
        )

        val largeRows = (1..1000).map { i ->
            listOf(
                "User$i",
                (20 + i % 80).toString(),
                "City${i % 100}",
                "email$i@example.com",
                "Status${i % 5}",
            )
        }
        largeTable = GherkinTable(
            headers = listOf("name", "age", "city", "email", "status"),
            rows = largeRows,
        )
    }

    @Benchmark
    fun createSmallTable() {
        GherkinTable(
            headers = listOf("name", "age", "city"),
            rows = listOf(
                listOf("Alice", "30", "NYC"),
                listOf("Bob", "25", "LA"),
            ),
        )
    }

    @Benchmark
    fun createMediumTable() {
        val rows = (1..50).map { i ->
            listOf("User$i", (20 + i % 50).toString(), "City$i")
        }
        GherkinTable(headers = listOf("name", "age", "city"), rows = rows)
    }

    @Benchmark
    fun accessHeaderFromSmallTable() {
        smallTable.headers.size
    }

    @Benchmark
    fun accessRowFromSmallTable() {
        smallTable.rows[0]
    }

    @Benchmark
    fun accessCellFromSmallTable() {
        smallTable.rows[0][0]
    }

    @Benchmark
    fun iterateSmallTable() {
        for (row in smallTable.rows) {
            for (cell in row) {
                cell.length
            }
        }
    }

    @Benchmark
    fun iterateMediumTable() {
        for (row in mediumTable.rows) {
            for (cell in row) {
                cell.length
            }
        }
    }

    @Benchmark
    fun iterateLargeTable() {
        var count = 0
        for (row in largeTable.rows) {
            for (cell in row) {
                count += cell.length
            }
        }
    }

    @Benchmark
    fun findRowInMediumTable() {
        mediumTable.rows.find { it[0] == "User25" }
    }

    @Benchmark
    fun filterRowsInLargeTable() {
        largeTable.rows.filter { it[1].toIntOrNull()?.let { age -> age > 50 } ?: false }
    }

    @Benchmark
    fun mapRowsInMediumTable() {
        mediumTable.rows.map { listOf(it[0], it[1].toIntOrNull() ?: 0) }
    }
}

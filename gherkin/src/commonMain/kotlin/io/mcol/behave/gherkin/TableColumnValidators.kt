package io.mcol.behave.gherkin

import kotlin.reflect.KClass
import kotlin.time.Duration

/**
 * String column with optional length validation.
 */
public class StringColumn(
    name: String,
    minLength: Int = 0,
    maxLength: Int = Int.MAX_VALUE,
    nullable: Boolean = false,
) : TypedColumnDefinition<String>(name, nullable) {
    private val minLength = if (nullable) 0 else minLength
    private val maxLength = maxLength

    override fun parse(value: String): String? =
        if (value.isEmpty() && nullable) null else value

    override fun validate(value: String?): String? {
        if (value == null) return if (nullable) null else "Required field"
        if (value.length < minLength) return "Length must be >= $minLength"
        if (value.length > maxLength) return "Length must be <= $maxLength"
        return null
    }
}

/**
 * Integer column with optional range validation.
 */
public class IntColumn(
    name: String,
    min: Int = Int.MIN_VALUE,
    max: Int = Int.MAX_VALUE,
    nullable: Boolean = false,
) : TypedColumnDefinition<Int>(name, nullable) {
    private val min = min
    private val max = max

    override fun parse(value: String): Int? {
        if (value.isEmpty()) return if (nullable) null else throw IllegalArgumentException("Required")
        return try {
            value.toInt()
        } catch (e: NumberFormatException) {
            throw IllegalArgumentException("'$value' is not a valid integer")
        }
    }

    override fun validate(value: Int?): String? {
        if (value == null) return if (nullable) null else "Required field"
        if (value < min) return "Value must be >= $min"
        if (value > max) return "Value must be <= $max"
        return null
    }
}

/**
 * Long column with optional range validation.
 */
public class LongColumn(
    name: String,
    min: Long = Long.MIN_VALUE,
    max: Long = Long.MAX_VALUE,
    nullable: Boolean = false,
) : TypedColumnDefinition<Long>(name, nullable) {
    private val min = min
    private val max = max

    override fun parse(value: String): Long? {
        if (value.isEmpty()) return if (nullable) null else throw IllegalArgumentException("Required")
        return try {
            value.toLong()
        } catch (e: NumberFormatException) {
            throw IllegalArgumentException("'$value' is not a valid long integer")
        }
    }

    override fun validate(value: Long?): String? {
        if (value == null) return if (nullable) null else "Required field"
        if (value < min) return "Value must be >= $min"
        if (value > max) return "Value must be <= $max"
        return null
    }
}

/**
 * Double column with optional range validation.
 */
public class DoubleColumn(
    name: String,
    min: Double = Double.MIN_VALUE,
    max: Double = Double.MAX_VALUE,
    nullable: Boolean = false,
) : TypedColumnDefinition<Double>(name, nullable) {
    private val min = min
    private val max = max

    override fun parse(value: String): Double? {
        if (value.isEmpty()) return if (nullable) null else throw IllegalArgumentException("Required")
        return try {
            value.toDouble()
        } catch (e: NumberFormatException) {
            throw IllegalArgumentException("'$value' is not a valid decimal number")
        }
    }

    override fun validate(value: Double?): String? {
        if (value == null) return if (nullable) null else "Required field"
        if (value < min) return "Value must be >= $min"
        if (value > max) return "Value must be <= $max"
        return null
    }
}

/**
 * Boolean column.
 */
public class BooleanColumn(
    name: String,
    nullable: Boolean = false,
) : TypedColumnDefinition<Boolean>(name, nullable) {
    override fun parse(value: String): Boolean? {
        if (value.isEmpty()) return if (nullable) null else throw IllegalArgumentException("Required")
        return when (value.lowercase()) {
            "true", "yes", "1", "on" -> true
            "false", "no", "0", "off" -> false
            else -> throw IllegalArgumentException("'$value' is not a valid boolean")
        }
    }

    override fun validate(value: Boolean?): String? {
        if (value == null) return if (nullable) null else "Required field"
        return null
    }
}

/**
 * Enum column with case-insensitive matching.
 */
public class EnumColumn<T : Enum<T>>(
    name: String,
    private val enumClass: KClass<T>,
    nullable: Boolean = false,
) : TypedColumnDefinition<T>(name, nullable) {
    private val constants = enumClass.java.enumConstants ?: emptyArray()

    override fun parse(value: String): T? {
        if (value.isEmpty()) return if (nullable) null else throw IllegalArgumentException("Required")

        // Try exact match first
        val constant = constants.find { it.name == value }
        if (constant != null) return constant

        // Try case-insensitive match
        val caseless = constants.find { it.name.equals(value, ignoreCase = true) }
        if (caseless != null) return caseless

        throw IllegalArgumentException(
            "'$value' is not a valid ${enumClass.simpleName}. " +
                "Expected one of: ${constants.joinToString(", ") { it.name }}"
        )
    }

    override fun validate(value: T?): String? {
        if (value == null) return if (nullable) null else "Required field"
        return null
    }
}

/**
 * Duration column parsing "30m", "1h30m45s", "PT30M", etc.
 */
public class DurationColumn(
    name: String,
    nullable: Boolean = false,
) : TypedColumnDefinition<Duration>(name, nullable) {
    override fun parse(value: String): Duration? {
        if (value.isEmpty()) return if (nullable) null else throw IllegalArgumentException("Required")
        return try {
            ValueValidation.toDuration(value)
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "'$value' is not a valid Duration (expected e.g. \"1500ms\", \"2s\", \"1.5h\")"
            )
        }
    }

    override fun validate(value: Duration?): String? {
        if (value == null) return if (nullable) null else "Required field"
        return null
    }
}

/**
 * Email column with format validation.
 */
public class EmailColumn(
    name: String,
    nullable: Boolean = false,
) : TypedColumnDefinition<String>(name, nullable) {
    // Simple email validation pattern
    private val emailPattern = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}$")

    override fun parse(value: String): String? {
        if (value.isEmpty()) return if (nullable) null else throw IllegalArgumentException("Required")
        if (!emailPattern.matches(value)) {
            throw IllegalArgumentException("'$value' is not a valid email address")
        }
        return value
    }

    override fun validate(value: String?): String? {
        if (value == null) return if (nullable) null else "Required field"
        if (!emailPattern.matches(value)) return "'$value' is not a valid email address"
        return null
    }
}

/**
 * Comma-separated list column.
 */
public class StringListColumn(
    name: String,
    private val delimiter: String = ",",
    nullable: Boolean = false,
) : TypedColumnDefinition<List<String>>(name, nullable) {
    override fun parse(value: String): List<String>? {
        if (value.isEmpty()) return if (nullable) emptyList() else throw IllegalArgumentException("Required")
        return value.split(delimiter).map { it.trim() }
    }

    override fun validate(value: List<String>?): String? {
        if (value == null) return if (nullable) null else "Required field"
        return null
    }
}

/**
 * Column builder DSL.
 */
public fun TypedTable.string(
    minLength: Int = 0,
    maxLength: Int = Int.MAX_VALUE,
): StringColumn = StringColumn("", minLength, maxLength)

public fun TypedTable.int(
    min: Int = Int.MIN_VALUE,
    max: Int = Int.MAX_VALUE,
): IntColumn = IntColumn("", min, max)

public fun TypedTable.long(
    min: Long = Long.MIN_VALUE,
    max: Long = Long.MAX_VALUE,
): LongColumn = LongColumn("", min, max)

public fun TypedTable.double(
    min: Double = Double.MIN_VALUE,
    max: Double = Double.MAX_VALUE,
): DoubleColumn = DoubleColumn("", min, max)

public fun TypedTable.boolean(): BooleanColumn = BooleanColumn("")

public inline fun <reified T : Enum<T>> TypedTable.enum(): EnumColumn<T> =
    EnumColumn("", T::class)

public fun TypedTable.duration(): DurationColumn = DurationColumn("")

public fun TypedTable.email(): EmailColumn = EmailColumn("")

public fun TypedTable.stringList(delimiter: String = ","): StringListColumn =
    StringListColumn("", delimiter)

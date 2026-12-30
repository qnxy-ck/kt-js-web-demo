package org.example.demo.backend.database

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toJavaLocalDateTime
import kotlinx.datetime.toKotlinLocalDateTime
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.datetime.LocalDateTimeColumnType
import kotlin.time.Instant

/**
 * UTC DATETIME(6) 列类型，应用层直接使用 [Instant]：
 * - MySQL DATETIME 本身不带时区，不能直接表达 Instant
 * - 在本列类型的边界统一按 UTC 转换：
 *   写入时 Instant -> UTC LocalDateTime -> DATETIME(6)
 *   读取时 DATETIME(6) -> UTC LocalDateTime -> Instant
 * - 业务层、Repository 查询结果和 API DTO 全部直接使用 Instant
 */
internal object UtcInstantColumnType : LocalDateTimeColumnType<Instant>() {
    override fun toLocalDateTime(value: Instant): LocalDateTime =
        value.toLocalDateTime(TimeZone.UTC)

    override fun fromLocalDateTime(value: LocalDateTime): Instant =
        value.toInstant(TimeZone.UTC)

    override fun sqlType(): String = "DATETIME(6)"

    override fun nonNullValueToString(value: Instant): String =
        "'${toLocalDateTime(value).toString().replace('T', ' ')}'"

    override fun nonNullValueAsDefaultString(value: Instant): String = nonNullValueToString(value)

    /** 返回 java.time.LocalDateTime 字面值，驱动直接按 UTC 字段写入，不经过 JVM 本地时区 */
    override fun notNullValueToDB(value: Instant): Any =
        toLocalDateTime(value).toJavaLocalDateTime()

    override fun valueFromDB(value: Any): Instant? = when (value) {
        is Instant -> value
        is LocalDateTime -> value.toInstant(TimeZone.UTC)
        is java.time.LocalDateTime -> value.toKotlinLocalDateTime().toInstant(TimeZone.UTC)
        is java.sql.Timestamp -> value.toLocalDateTime().toKotlinLocalDateTime().toInstant(TimeZone.UTC)
        is String -> parseDateTime(value).toInstant(TimeZone.UTC)
        else -> parseDateTime(value.toString()).toInstant(TimeZone.UTC)
    }

    private fun parseDateTime(raw: String): LocalDateTime =
        LocalDateTime.parse(raw.trim().replace(' ', 'T'))
}

/** 注册一个 UTC DATETIME(6) 列，应用层类型为 [Instant] */
internal fun Table.utcInstant(name: String): Column<Instant> =
    registerColumn(name, UtcInstantColumnType)

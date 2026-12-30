/*
 * 数据库工厂类
 * 负责初始化数据库连接、创建表结构、执行事务
 */
package org.example.demo.backend.database

import kotlinx.coroutines.flow.firstOrNull
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.R2dbcTransaction
import org.jetbrains.exposed.v1.r2dbc.SchemaUtils
import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction

/**
 * 数据库工厂
 */
object DatabaseFactory {

    /**
     * 初始化数据库连接（R2DBC）
     */
    fun init() {
        // 从环境变量读取数据库配置
        val host = System.getenv("MYSQL_HOST") ?: "localhost"
        val port = System.getenv("MYSQL_PORT") ?: "3306"
        val database = System.getenv("MYSQL_DATABASE") ?: "kt_js_web_demo"
        val user = System.getenv("MYSQL_USER") ?: "root"
        val password = System.getenv("MYSQL_PASSWORD") ?: "123456"

        // r2dbc 连接 URL（驱动会自动识别为 mariadb / mysql 方言）
        // MySQL 8 默认使用 caching_sha2_password，需允许获取公钥
        val url = "r2dbc:mariadb://$host:$port/$database?allowPublicKeyRetrieval=true&useSsl=false"

        R2dbcDatabase.connect(
            url = url,
            user = user,
            password = password
        )
    }

    /**
     * 创建表结构（协程挂起）
     */
    suspend fun createTables() {
        suspendTransaction {
            // 兼容旧版本数据库：把原来的 BIGINT epoch 毫秒时间列迁移为 UTC DATETIME(6)
            migrateLegacyEpochTimeColumns()
            SchemaUtils.create(Users, UserProfiles, Chats, ChatMembers, ChatOwners, ChatGroupAvatars, ChatReadStates, Messages)
        }
    }

    /** 旧版本使用 BIGINT 保存 epoch 毫秒时间戳的表列，需要转换为 UTC DATETIME(6) */
    private val legacyEpochTimeColumns = listOf(
        "users" to "created_at",
        "chats" to "created_at",
        "messages" to "timestamp",
        "chat_read_states" to "last_read_at"
    )

    /**
     * 将历史 BIGINT epoch 毫秒列迁移为 UTC DATETIME(6)：
     * 1. 通过 information_schema 判断列是否仍是 bigint/int；
     * 2. 新增临时 DATETIME(6) 列，并用 TIMESTAMPADD 按 UTC 毫秒换算写入；
     * 3. 替换原列，避免破坏已有数据。
     * 已存在的新库/已迁移库会直接跳过。
     */
    private suspend fun R2dbcTransaction.migrateLegacyEpochTimeColumns() {
        for (index in legacyEpochTimeColumns.indices) {
            val table = legacyEpochTimeColumns[index].first
            val column = legacyEpochTimeColumns[index].second
            val dataType = exec(
                "SELECT DATA_TYPE FROM information_schema.COLUMNS " +
                    "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = '$table' AND COLUMN_NAME = '$column'"
            ) { row -> row.get(0, String::class.java) }?.firstOrNull()?.lowercase() ?: continue
            if (dataType !in setOf("bigint", "int", "integer", "decimal")) continue

            val tempColumn = "${column}_utc_dt"
            exec("ALTER TABLE `$table` ADD COLUMN `$tempColumn` DATETIME(6) NULL")
            exec(
                "UPDATE `$table` SET `$tempColumn` = " +
                    "TIMESTAMPADD(MICROSECOND, `$column` * 1000, '1970-01-01 00:00:00') " +
                    "WHERE `$column` IS NOT NULL"
            )
            exec("ALTER TABLE `$table` DROP COLUMN `$column`")
            exec("ALTER TABLE `$table` CHANGE COLUMN `$tempColumn` `$column` DATETIME(6) NOT NULL")
        }
    }
}

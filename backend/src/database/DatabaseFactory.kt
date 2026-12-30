/*
 * 数据库工厂类
 * 负责初始化数据库连接、创建表结构、执行事务
 */
package org.example.demo.backend.database

import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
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
            SchemaUtils.create(Users, UserProfiles, Chats, ChatMembers, ChatOwners, ChatGroupAvatars, ChatReadStates, Messages)
        }
    }

    /**
     * 挂起事务块
     * 在协程中执行数据库操作
     */
    suspend fun <T> dbQuery(block: suspend () -> T): T =
        suspendTransaction { block() }
}

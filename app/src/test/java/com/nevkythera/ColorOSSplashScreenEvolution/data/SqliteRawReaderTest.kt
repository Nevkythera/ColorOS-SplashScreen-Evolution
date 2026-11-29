package com.Nevkythera.ColorOSSplashScreenEvolution.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SqliteRawReader] 的 JVM 单测。
 *
 * 样本由 python 的 sqlite3（真实 SQLite 引擎）生成，表结构与 LSPosed daemon
 * 的 ConfigManager 逐字一致（`modules` / `scope` / `configs`），并塞了 400 条
 * filler 行把库撑到 20 页、**强制出现 interior b-tree 页**，以此覆盖多页遍历。
 *
 * 若要重新生成样本：python3 + sqlite3，DDL 抄自
 * daemon/src/main/java/org/lsposed/lspd/service/ConfigManager.java:138。
 */
class SqliteRawReaderTest {

    private fun fixture(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/$name")).use { it.readBytes() }

    private fun open(name: String): SqliteRawReader.Database =
        SqliteRawReader.open(fixture(name)) ?: error("样本库解析失败：$name")

    /** `modules` 表的行形状：4 列，第 2 列是包名（第 1 列 rowid 别名恒为 null）。 */
    private fun findModuleRow(db: SqliteRawReader.Database, pkg: String): List<Any?>? =
        SqliteRawReader.readRecords(db).firstOrNull { row -> row.size == 4 && row[1] == pkg }

    private fun enabledOf(row: List<Any?>): Long = row[3] as Long

    @Test
    fun `找到云漾且 enabled=1`() {
        val db = open("zuyqa_enabled.db")

        assertEquals(4096, db.pageSize)
        assertTrue("应解析出多页以覆盖 b-tree 遍历", db.pageCount >= 20)

        val row = findModuleRow(db, "com.zuyqa.launchermodule") ?: error("未找到云漾行")
        assertEquals(1L, enabledOf(row))
    }

    @Test
    fun `云漾存在但 enabled=0 应识别为未启用`() {
        val db = open("zuyqa_disabled.db")
        val row = findModuleRow(db, "com.zuyqa.launchermodule") ?: error("未找到云漾行")
        assertEquals(0L, enabledOf(row))
    }

    @Test
    fun `多页遍历不丢行且文本列解码正确`() {
        val db = open("zuyqa_enabled.db")
        val rows = SqliteRawReader.readRecords(db)

        // modules 表 403 行（3 条真实 + 400 条 filler），行形状 = 4 列；
        // 另有 3 行 scope(3 列)、1 行 configs(5 列)、3 行 sqlite_master(5 列)、
        // 1 行 sqlite_sequence(2 列)，都不该被算进来。
        val modules = rows.count { row -> row.size == 4 }
        assertEquals(403, modules)

        val cse = findModuleRow(db, "com.nevkythera.ColorOSSplashScreenEvolution")
            ?: error("未找到本模块行")
        val apk = cse[2] as String
        assertTrue(apk, apk.endsWith("/base.apk") && apk.contains("ColorOSSplashScreenEvolution"))
    }

    @Test
    fun `非 db 数据应安全返回 null`() {
        assertEquals(null, SqliteRawReader.open("not a database at all".toByteArray()))
    }

    // ------------------------------------------------- 按表名读（抗 schema 漂移）

    @Test
    fun `按列名读出云漾的 enabled`() {
        val db = open("zuyqa_enabled.db")
        val rows = SqliteRawReader.readTableRecords(db, "modules")
        val row = rows.first { it["module_pkg_name"] == "com.zuyqa.launchermodule" }
        assertEquals(1L, row["enabled"])
        assertEquals("/data/app/~~zQ==/com.zuyqa.launchermodule-Jk==/base.apk", row["apk_path"])
    }

    @Test
    fun `列数漂移也能取到 enabled`() {
        // 该样本 modules 有 6 列（多了 app_id / user_id），enabled 位置后移；
        // 旧的「4 列」启发式在这里必然查不到，按列名读则不受影响。
        val db = open("zuyqa_drift.db")
        val rows = SqliteRawReader.readTableRecords(db, "modules")

        assertEquals(303, rows.size)
        val row = rows.first { it["module_pkg_name"] == "com.zuyqa.launchermodule" }
        assertEquals(1L, row["enabled"])
        assertEquals(10340L, row["app_id"])
        // 漂移后的列顺序应与建表语句一致
        assertEquals(listOf("mid", "module_pkg_name", "apk_path", "app_id", "user_id", "enabled"),
            SqliteRawReader.tables(db)["modules"]?.columns)

        // 同为启用状态的其他模块不受影响
        assertEquals(0L, rows.first { it["module_pkg_name"] == "io.github.some.hookmodule" }["enabled"])
    }

    @Test
    fun `sqlite_master 里能枚举出所有表`() {
        val db = open("zuyqa_enabled.db")
        assertEquals(
            setOf("modules", "scope", "configs", "sqlite_sequence"),
            SqliteRawReader.tables(db).keys
        )
    }

    // ------------------------------------------------- WAL 重放（v317 r4 的修 Fix）

    /**
     * 回归用例：**主库是空的、数据全在 WAL 里**。
     *
     * 这是真实的 LSPosed 场景 —— daemon 用 `ENABLE_WRITE_AHEAD_LOGGING` 开库
     * （ConfigManager.java:180），用户在 manager 里刚点的「启用」根本还没
     * checkpoint 进主库。样本 `zuyqa_wal_main.db` 是连接**尚未关闭**时拷出来的
     * 主库快照：只有 1 页、连 sqlite_master 都是空的。r3 就是栽在这里。
     */
    @Test
    fun `主库陈旧时靠 WAL 重放才能找到启用的云漾`() {
        val main = open("zuyqa_wal_main.db")

        // 先确认「只看主库」确实什么都没有 —— 复现 r3 的漏判现场
        assertEquals(0, SqliteRawReader.tables(main).size)
        assertEquals(0, SqliteRawReader.readRecords(main).size)

        val merged = SqliteRawReader.applyWal(main, fixture("zuyqa_wal_enabled.wal"))
            ?: error("WAL 重放失败")

        val rows = SqliteRawReader.readTableRecords(merged, "modules")
        assertEquals("重放后应有 301 行", 301, rows.size)
        val row = rows.first { it["module_pkg_name"] == "com.zuyqa.launchermodule" }
        assertEquals(1L, row["enabled"])
        // WAL 里既有新写的行，也有对既有页的改写，旧行不能丢、值不能被写坏
        assertEquals(1L, rows.first { it["module_pkg_name"] == "com.demo.hookmod001" }["enabled"])
        assertEquals(0L, rows.first { it["module_pkg_name"] == "com.demo.hookmod000" }["enabled"])
    }

    @Test
    fun `WAL 里 enabled=0 不得误判为启用`() {
        val main = open("zuyqa_wal_main.db")
        val merged = SqliteRawReader.applyWal(main, fixture("zuyqa_wal_disabled.wal"))
            ?: error("WAL 重放失败")

        val row = SqliteRawReader.readTableRecords(merged, "modules")
            .first { it["module_pkg_name"] == "com.zuyqa.launchermodule" }
        assertEquals(0L, row["enabled"])
    }

    @Test
    fun `WAL 数据非法时安全返回 null`() {
        val db = open("zuyqa_enabled.db")
        assertEquals(null, SqliteRawReader.applyWal(db, "garbage".toByteArray()))
        // page size 与 db 不一致也不该强行合并
        val fake = byteArrayOf(0x37, 0x7F, 0x06, 0x82.toByte()) + ByteArray(40)
        assertEquals(null, SqliteRawReader.applyWal(db, fake))
    }
}

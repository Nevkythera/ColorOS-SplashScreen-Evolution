package com.Nevkythera.ColorOSSplashScreenEvolution.data

/**
 * 极简 SQLite 只读解析（**不含任何 Android 依赖**，可在 JVM 上直接单测）。
 *
 * ## 为什么需要它
 * v317 的「云漾」冲突检测要用 root 去读 LSPosed 的模块数据库
 * `/data/adb/lspd/config/modules_config.db`（0700，普通 App 无权访问）判断
 * 某个模块是否 `enabled=1`。设备上的 shell **没有** `sqlite3` 命令行
 * （Android 从 Oreo 起就不再随 ROM 提供），而把完整的 SQLite 引擎塞进 App
 * 显然太重。
 *
 * 好在 LSPosed 的 db 只有几百 KB，且我们只关心「有没有某行、某列是不是 1」，
 * 于是这里实现了**只读 btrfs 扫描版**的最小子集：直接遍历所有页，凡是
 * leaf table b-tree（页类型 `0x0D`）就把 cell 解成记录。
 *
 * ## 刻意的设计取舍
 * 1. **不做 sqlite_master 解析**。需要哪张表，由调用方按「列数 + 列的取值
 *    特征」筛（`modules` 表恰好是 4 列且第 2 列是包名，与 `scope` 3 列、
 *    `configs` 5~6 列、sqlite_master 5 列互不冲突）。
 * 2. **不从 rootpage 递归**，而是**全页扫描**。省掉 pointer-map / 根节点
 *    的处理；SQLite 的 freelist 页、溢出页、内部页都不会被识别成
 *    `0x0D`（内部页是 `0x05`、索引页是 `0x02`/`0x0A`）。即便万一撞上，
 *    cell 级别的 try/catch + 严格的「列数/取值」筛选也能挡掉。
 * 3. 支持 **overflow page**（> usable-35 字节的大记录）：SQLite 对小列会跨页
 *    存放，`apk_path` 之类的长文本有可能触发，所以老老实实实现。
 *
 * 覆盖范围：SQLite 3.x 默认 page_size（4096）、rollback journal（非 WAL，
 * LSPosed 未开 WAL）、UTF-8 文本编码；同时兼容 UTF-16LE/BE。
 */
internal object SqliteRawReader {

    /** 文件头 magic：`SQLite format 3\0`。 */
    private val MAGIC = byteArrayOf(
        0x53, 0x51, 0x4C, 0x69, 0x74, 0x65, 0x20,
        0x66, 0x6F, 0x72, 0x6D, 0x61, 0x74, 0x20, 0x33, 0x00
    )

    /** leaf table b-tree 页类型；interior 是 0x05、索引是 0x02/0x0A。 */
    private const val PAGE_LEAF_TABLE = 0x0D
    private const val PAGE_INTERIOR_TABLE = 0x05

    /**
     * 打开一个 db 镜像。
     *
     * 入口没有 Working-Selection：直接按 magic 定位其实偏移，所以
     * `su` 的输出里哪怕混进了前导垃圾也能正常解析。
     */
    fun open(data: ByteArray): Database? {
        val base = indexOfMagic(data) ?: return null
        if (data.size - base < 100) return null
        val rawPageSize = u16(data, base + 16)
        val pageSize = if (rawPageSize == 1) 65536 else rawPageSize
        if (pageSize <= 0 || pageSize and (pageSize - 1) != 0) return null      // 必须是 2 的幂
        val reserved = u8(data, base + 20)
        val usable = pageSize - reserved
        if (usable < 480) return null
        // 头里的页数可能与实际不符（被截取/追加时），以实际长度兜底取较小者
        val declared = u32(data, base + 28).toInt()
        val byLength = (data.size - base) / pageSize
        val pageCount = when {
            declared <= 0 -> byLength
            declared > byLength -> byLength
            else -> declared
        }
        if (pageCount <= 0) return null
        val enc = u32(data, base + 56).toInt().let { if (it in 1..3) it else 1 }
        return Database(data, base, pageSize, usable, pageCount, enc)
    }

    /** 解析出所有 leaf 页里的所有记录。每条记录是「列值列表」（null / Long / Double / String / ByteArray）。 */
    fun readRecords(db: Database): List<List<Any?>> {
        val out = ArrayList<List<Any?>>()
        for (page in 1..db.pageCount) {
            val records = readLeafPage(db, page)
            out.addAll(records)
        }
        return out
    }

    // ---------------------------------------------------------------- WAL 重放

    /**
     * 把 `-wal` 里还没 checkpoint 的页合并进 db 镜像，返回新的 [Database]。
     *
     * ## 为什么非有这一步不可
     * LSPosed daemon 打开模块库时带了 `ENABLE_WRITE_AHEAD_LOGGING`
     * （`daemon/.../service/ConfigManager.java:180` 的 OpenParams），所以
     * **主库文件里的页可能是旧的** —— 用户在 manager 里刚勾选「启用」的那一行，
     * 此刻多半还躺在 `modules_config.db-wal` 里等着未来某次 checkpoint。
     * 直接解析主库，读到的就是启用之前的快照（v317 r3 漏判的根因）。
     *
     * ## 格式与合并规则
     * WAL 文件 = 32B 文件头 + N 个 frame(24B 帧头 + pageSize 数据)。
     * 帧头里 `dbSizeAfterCommit != 0` 的是一次提交边界；只采纳 salt 与
     * **最后一个提交帧**一致的那一串帧（跨过一次 checkpoint 后 WAL 会被从头
     * 复用，残留帧靠 salt 区分），同页号后覆盖前。校验和不验 —— 只读场景下
     * 算不出更好的替代品，且 page-level 的结构校验在 walkTree 时还会再做一次。
     *
     * @return 合并成功返回新镜像；没有 wal / 格式不符 / 无有效帧返回 null
     */
    fun applyWal(db: Database, wal: ByteArray): Database? {
        val wBase = indexOfWalMagic(wal) ?: return null
        if (wBase + 32 > wal.size) return null
        val rawPage = u32(wal, wBase + 8).toInt()
        val pageSize = if (rawPage == 1) 65536 else rawPage
        if (pageSize <= 0 || pageSize != db.pageSize) return null
        val frameSize = 24 + pageSize
        val frames = (wal.size - wBase - 32) / frameSize
        if (frames <= 0) return null

        // ① 最后一个提交帧：它界定「当前这一波写入」的有效范围与 salt
        var salt1 = 0
        var salt2 = 0
        var lastCommit = -1
        var dbPages = 0
        for (i in 0 until frames) {
            val fh = wBase + 32 + i * frameSize
            if (fh + 24 > wal.size) break
            val after = u32(wal, fh + 4).toInt()
            val s1 = u32(wal, fh + 8).toInt()
            val s2 = u32(wal, fh + 12).toInt()
            if (after != 0 && (s1 != 0 || s2 != 0)) {
                salt1 = s1
                salt2 = s2
                lastCommit = i
                dbPages = after
            }
        }
        if (lastCommit < 0) return null

        // ② 同 salt 的帧按页号后覆盖前
        val pages = LinkedHashMap<Int, Int>()
        for (i in 0..lastCommit) {
            val fh = wBase + 32 + i * frameSize
            if (u32(wal, fh + 8).toInt() != salt1 || u32(wal, fh + 12).toInt() != salt2) continue
            val pageNo = u32(wal, fh).toInt()
            if (pageNo > 0) pages[pageNo] = i
        }
        if (pages.isEmpty()) return null

        val totalPages = maxOf(db.pageCount, dbPages, pages.keys.maxOrNull() ?: 0)
        val out = db.data.copyOf(maxOf(db.data.size, db.base + totalPages * pageSize))
        for ((pageNo, index) in pages) {
            val src = wBase + 32 + index * frameSize + 24
            val dst = db.base + (pageNo - 1) * pageSize
            if (src + pageSize <= wal.size && dst + pageSize <= out.size) {
                System.arraycopy(wal, src, out, dst, pageSize)
            }
        }
        return Database(out, db.base, db.pageSize, db.usable, totalPages, db.encoding)
    }

    // ---------------------------------------------------------------- 按表名读（推荐）

    /** 一张表的信息：rootpage 与**解析出来的列名顺序**。 */
    class Table(val name: String, val rootpage: Int, val columns: List<String>)

    /**
     * 读 `sqlite_master` 里登记的表结构。
     *
     * 之所以要这一步：不同版本/分支的 LSPosed，其 `modules` 表列数并不恒定
     * （按「恰好 4 列」猜形状的做法，遇到多一列就静默查不到）。
     * 从 sqlite_master 拿到列名后再按名取值，schema 漂移也不受影响。
     */
    fun tables(db: Database): Map<String, Table> {
        val out = LinkedHashMap<String, Table>()
        for (row in readRecords(db)) {
            // sqlite_master: [type, name, tbl_name, rootpage, sql]
            if (row.size < 5 || row[0] != "table") continue
            val name = row[1] as? String ?: continue
            val rootpage = (row[3] as? Long)?.toInt() ?: continue
            val sql = row[4] as? String ?: ""
            if (rootpage <= 0) continue
            out[name] = Table(name, rootpage, parseColumns(sql))
        }
        return out
    }

    /**
     * 按表名读取所有行，返回「列ming → 值」的映射列表（与表定义顺序一致）。
     *
     * 走 b-tree 从 rootpage 递归，避免把 freelist 里的过期页面也算成数据。
     * 解析异常时返回空列表，调用方自行降级。
     */
    fun readTableRecords(db: Database, table: String): List<Map<String, Any?>> {
        val info = tables(db)[table] ?: return emptyList()
        val rows = ArrayList<List<Any?>>()
        walkTree(db, info.rootpage, rows, 0)
        return rows.map { values ->
            val map = LinkedHashMap<String, Any?>()
            info.columns.forEachIndexed { index, column ->
                map[column] = values.getOrNull(index)
            }
            map
        }
    }

    /** 从某个 interior page 递归收集 leaf 记录。 */
    private fun walkTree(db: Database, page: Int, sink: MutableList<List<Any?>>, depth: Int) {
        if (depth > 12 || page !in 1..db.pageCount) return
        val d = db.data
        val pageStart = db.base + (page - 1) * db.pageSize
        if (pageStart + db.pageSize > d.size) return
        val head = pageStart + if (page == 1) 100 else 0
        when (u8(d, head)) {
            PAGE_LEAF_TABLE -> sink.addAll(readLeafPage(db, page))
            PAGE_INTERIOR_TABLE -> {
                // interior cell 格式 = [4B 子页号][rowid varint]，varint 长度可变，
                // 所以**必须**先经 cell 指针数组定位到每个 cell 再读前 4 字节，
                // 按固定步长×6 去扫会在 rowid 变长时读到垃圾页码。
                val cellCount = u16(d, head + 3)
                val arrayBase = head + 12      // interior 页头 12 字节
                if (arrayBase + cellCount * 2 <= d.size) {
                    for (i in 0 until cellCount) {
                        val cell = pageStart + u16(d, arrayBase + i * 2)
                        if (cell + 4 > d.size) break
                        walkTree(db, u32(d, cell).toInt(), sink, depth + 1)
                    }
                }
                // 最右子节点指针位于页头第 8 字节
                walkTree(db, u32(d, head + 8).toInt(), sink, depth + 1)
            }
        }
    }

    /**
     * 从 `CREATE TABLE xxx (a TYPE, b TYPE, PRIMARY KEY (...))` 里抽列名顺序。
     * 跳过表级约束（PRIMARY / UNIQUE / CHECK / FOREIGN / CONSTRAINT），
     * 并兼容反引号 / 方括号 / 双引号包裹的标识符。
     */
    private fun parseColumns(sql: String): List<String> {
        val open = sql.indexOf('(')
        val close = sql.lastIndexOf(')')
        if (open < 0 || close <= open) return emptyList()

        // 按顶层逗号切分（括号内的逗号属于 CHECK(...) / DEFAULT(...) 等表达式）
        val parts = ArrayList<String>()
        var depth = 0
        val current = StringBuilder()
        for (ch in sql.substring(open + 1, close)) {
            when {
                ch == '(' -> { depth++; current.append(ch) }
                ch == ')' -> { depth--; current.append(ch) }
                ch == ',' && depth == 0 -> { parts.add(current.toString()); current.setLength(0) }
                else -> current.append(ch)
            }
        }
        parts.add(current.toString())

        val keywords = setOf("primary", "unique", "check", "foreign", "constraint", "collate")
        return parts.map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { piece ->
                val first = piece.trim().trimStart('`', '"', '[', '\'')
                val name = first.takeWhile { it.isLetterOrDigit() || it == '_' }
                if (name.isEmpty() || keywords.contains(name.lowercase())) null else name
            }
    }

    // ---------------------------------------------------------------- 数据结构

    class Database(
        val data: ByteArray,
        val base: Int,
        val pageSize: Int,
        val usable: Int,
        val pageCount: Int,
        /** 文本编码：1=UTF-8，2=UTF-16LE，3=UTF-16BE。 */
        val encoding: Int
    )

    // ---------------------------------------------------------------- 页解析

    private fun readLeafPage(db: Database, page: Int): List<List<Any?>> {
        val d = db.data
        val pageStart = db.base + (page - 1) * db.pageSize
        if (pageStart + db.pageSize > d.size) return emptyList()
        // 第 1 页的内容区要跳过 100 字节的文件头
        val head = pageStart + if (page == 1) 100 else 0
        if (u8(d, head) != PAGE_LEAF_TABLE) return emptyList()

        val cellCount = u16(d, head + 3)
        if (cellCount == 0) return emptyList()
        val cellArray = head + 8

        val out = ArrayList<List<Any?>>(cellCount)
        for (i in 0 until cellCount) {
            val ptr = cellArray + i * 2
            if (ptr + 1 >= d.size) break
            val cell = pageStart + u16(d, ptr)
            if (cell < 0 || cell >= d.size) continue
            // 单个 cell 出错（撞上 freelist 残留等）不该影响整体，跳过即可
            runCatching {
                val payload = readCellPayload(db, cell) ?: return@runCatching
                val record = decodeRecord(payload, db.encoding) ?: return@runCatching
                out.add(record)
            }
        }
        return out
    }

    /**
     * 取一条 cell 的完整 payload（含 overflow page 拼接）。
     *
     * cell 布局：`[payload_len varint][rowid varint][local payload][4B 溢出页号?]`
     */
    private fun readCellPayload(db: Database, cell: Int): ByteArray? {
        val d = db.data
        var p = cell
        val payloadLen: Int
        run {
            val (len, step) = varint(d, p)
            p += step
            payloadLen = len.toInt()
        }
        run {
            val (_, step) = varint(d, p)   // rowid，不需要
            p += step
        }
        if (payloadLen <= 0 || payloadLen > 32 * 1024 * 1024) return null

        val u = db.usable
        val maxLocal = u - 35
        val minLocal = (u - 12) * 32 / 255 - 23
        val local: Int = if (payloadLen <= maxLocal) {
            payloadLen
        } else {
            val candidate = minLocal + (payloadLen - minLocal) % (u - 4)
            if (candidate > maxLocal) minLocal else candidate
        }
        if (p + local > d.size) return null

        val first = minOf(local, payloadLen)
        val out = ByteArray(payloadLen)
        System.arraycopy(d, p, out, 0, first)

        var written = first
        if (written < payloadLen) {
            // 溢出链表的首页码位于 local payload 之后
            if (p + local + 4 > d.size) return null
            var page = u32(d, p + local).toInt()
            var guard = 0
            while (written < payloadLen && page in 1..db.pageCount && guard++ < 4096) {
                val start = db.base + (page - 1) * db.pageSize
                if (start + db.pageSize > d.size) break
                val next = u32(d, start).toInt()
                val avail = minOf(u - 4, payloadLen - written)
                System.arraycopy(d, start + 4, out, written, avail)
                written += avail
                page = next
            }
        }
        return out
    }

    /** 把一条 record 解成列值列表。 */
    private fun decodeRecord(payload: ByteArray, encoding: Int): List<Any?>? {
        if (payload.isEmpty()) return null
        var p = 0
        val headerSize: Int
        run {
            val (v, step) = varint(payload, 0)
            p += step
            headerSize = v.toInt()
        }
        if (headerSize <= 0 || headerSize > payload.size) return null

        // ① 先读 header 里的 serial type 序列
        val types = ArrayList<Int>(8)
        while (p < headerSize && p < payload.size) {
            val (t, step) = varint(payload, p)
            p += step
            types.add(t.toInt())
        }
        if (types.isEmpty()) return null

        // ② 再按 serial type 依次读 body
        var body = headerSize
        val values = ArrayList<Any?>(types.size)
        for (t in types) {
            if (t == 0) {
                values.add(null)
                continue
            }
            if (t == 8 || t == 9) {
                values.add(if (t == 8) 0L else 1L)          // 常量 0 / 1，不占 body
                continue
            }
            if (t == 10 || t == 11) return null              // 保留用途，正常库里不会出现
            if (t == 7) {
                if (body + 8 > payload.size) return null
                values.add(java.lang.Double.longBitsToDouble(intAt(payload, body, 8)))
                body += 8
                continue
            }
            if (t in 1..6) {
                val size = intSizeOf(t)
                if (body + size > payload.size) return null
                values.add(intAt(payload, body, size))
                body += size
                continue
            }
            // >=12：even=blob，odd=text，长度 = (n-12)/2
            val len = (t - 12) / 2
            if (body + len > payload.size) return null
            values.add(
                if (t % 2 == 0) {
                    payload.copyOfRange(body, body + len)
                } else {
                    if (len == 0) "" else String(decodeText(payload, body, len, encoding))
                }
            )
            body += len
        }
        return values
    }

    private fun intSizeOf(serialType: Int): Int = when (serialType) {
        1 -> 1
        2 -> 2
        3 -> 3
        4 -> 4
        5 -> 6
        6 -> 8
        else -> 0
    }

    private fun decodeText(d: ByteArray, off: Int, len: Int, encoding: Int): ByteArray {
        val raw = d.copyOfRange(off, off + len)
        return when (encoding) {
            2 -> String(raw, Charsets.UTF_16LE).toByteArray(Charsets.UTF_8)
            3 -> String(raw, Charsets.UTF_16BE).toByteArray(Charsets.UTF_8)
            else -> raw
        }
    }

    // ---------------------------------------------------------------- 位/字节工具

    private fun u8(d: ByteArray, o: Int): Int = d[o].toInt() and 0xff

    private fun u16(d: ByteArray, o: Int): Int = (u8(d, o) shl 8) or u8(d, o + 1)

    private fun u32(d: ByteArray, o: Int): Long {
        var v = 0L
        for (i in 0 until 4) v = (v shl 8) or (u8(d, o + i).toLong())
        return v
    }

    /** SQLite varint：最多 9 字节，每字节 7 位有效，大端在前。返回 (值, 占用字节数)。 */
    private fun varint(d: ByteArray, o: Int): Pair<Long, Int> {
        if (o >= d.size) return 0L to 0
        val first = u8(d, o)
        if (first < 0x80) return first.toLong() to 1
        var value = 0L
        var i = 0
        while (i < 8) {
            val b = if (o + i < d.size) u8(d, o + i) else 0
            if (i == 7) {
                // 第 9 字节贡献全部 8 位
                value = (value shl 8) or b.toLong()
                return value to 9
            }
            value = (value shl 7) or (b and 0x7f).toLong()
            if (b and 0x80 == 0) return value to (i + 1)
            i++
        }
        return value to 9
    }

    /** 按字节数读大端有符号整数（含 1/2/3/4/6/8 字节并做符号扩展）。 */
    private fun intAt(d: ByteArray, o: Int, size: Int): Long {
        var v = 0L
        for (i in 0 until size) v = (v shl 8) or (u8(d, o + i).toLong())
        if (size < 8) {
            val bits = size * 8
            val sign = 1L shl (bits - 1)
            if (v and sign != 0L) v -= (sign shl 1)
        }
        return v
    }

    private fun indexOfWalMagic(d: ByteArray): Int? {
        if (d.size < 4) return null
        for (i in 0..d.size - 4) {
            if (d[i] == 0x37.toByte() &&
                d[i + 1] == 0x7F.toByte() &&
                d[i + 2] == 0x06.toByte() &&
                (d[i + 3] == 0x82.toByte() || d[i + 3] == 0x83.toByte())
            ) return i
        }
        return null
    }

    private fun indexOfMagic(d: ByteArray): Int? {
        if (d.size < MAGIC.size) return null
        outer@ for (i in 0..(d.size - MAGIC.size)) {
            for (j in MAGIC.indices) {
                if (d[i + j] != MAGIC[j]) continue@outer
            }
            return i
        }
        return null
    }
}

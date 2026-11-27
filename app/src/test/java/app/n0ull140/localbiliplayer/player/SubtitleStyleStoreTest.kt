package app.n0ull140.localbiliplayer.player

import app.n0ull140.localbiliplayer.model.SubtitleAppearance
import app.n0ull140.localbiliplayer.model.SubtitlePosition
import app.n0ull140.localbiliplayer.model.SubtitleStyleDefaults
import app.n0ull140.localbiliplayer.model.SubtitleStyleProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executor

class SubtitleStyleStoreTest {

    @Test
    fun createUpdateAndDeleteCustomProfileEnforcesBuiltInGuardsAndFallback() {
        var persisted: String? = null
        var seq = 0
        val store = SubtitleStyleStore(
            readRaw = { persisted },
            writeRaw = { persisted = it },
            idGenerator = { "custom_${++seq}" },
        )

        assertNull(store.createProfile("   "))
        val oversizedBase = SubtitleStyleDefaults.Default.copy(fontSizeSp = 99)
        val created = store.createProfile("  我的\"大字\"\n样式\\😀1234567890  ", oversizedBase)
        assertNotNull(created)
        created!!
        assertEquals(32, created.fontSizeSp)
        assertFalse(created.builtIn)
        assertEquals(created.id, store.state.value.activeProfile.id)
        assertEquals(20, SubtitleStyleDefaults.nameLength(created.name))
        assertEquals("我的\"大字\"\n样式\\😀123456789", created.name)

        // 更新自定义方案生效，内置或不存在 ID 被拒绝
        assertTrue(
            store.updateProfile(
                created.id,
                name = "夜间黄字",
                fontSizeSp = 25,
                appearance = SubtitleAppearance.OutlineYellow,
                position = SubtitlePosition.High,
            ),
        )
        assertFalse(store.updateProfile(created.id, name = "   "))
        assertFalse(store.updateProfile(SubtitleStyleDefaults.DEFAULT_ID, fontSizeSp = 28))
        assertFalse(store.updateProfile("missing_id", fontSizeSp = 28))

        val reloaded = SubtitleStyleStore(readRaw = { persisted }, writeRaw = {})
        assertEquals(created.id, reloaded.state.value.activeProfile.id)
        val reloadedCustom = reloaded.state.value.activeProfile
        assertEquals("夜间黄字", reloadedCustom.name)
        assertEquals(26, reloadedCustom.fontSizeSp)
        assertEquals(SubtitleAppearance.OutlineYellow, reloadedCustom.appearance)
        assertEquals(SubtitlePosition.High, reloadedCustom.position)

        // 创建第二条并切换后再删第一条：仍保留当前选中；删除当前选中则回退默认
        val second = store.createProfile("第二套", SubtitleStyleDefaults.LargeOutline)!!
        store.selectProfile(SubtitleStyleDefaults.LARGE_ID)
        assertEquals(SubtitleStyleDefaults.LARGE_ID, store.state.value.activeProfile.id)

        assertFalse(store.deleteProfile(SubtitleStyleDefaults.DEFAULT_ID))
        assertFalse(store.deleteProfile("missing"))
        assertTrue(store.deleteProfile(created.id))
        assertEquals(SubtitleStyleDefaults.LARGE_ID, store.state.value.activeProfile.id)

        store.selectProfile(second.id)
        assertTrue(store.deleteProfile(second.id))
        assertEquals(SubtitleStyleDefaults.DEFAULT_ID, store.state.value.activeProfile.id)
    }

    @Test
    fun roundTripPreservesSpecialCharactersInCustomProfileName() {
        var persisted: String? = null
        val store = SubtitleStyleStore(
            readRaw = { persisted },
            writeRaw = { persisted = it },
            idGenerator = { "c_special" },
        )
        val specialName = "电影\\\"大字\n\t中文字幕😀"
        val created = store.createProfile(specialName, SubtitleStyleDefaults.Large)!!
        assertEquals(specialName, created.name)

        val reloaded = SubtitleStyleStore(readRaw = { persisted }, writeRaw = {})
        val reloadedProfile = reloaded.state.value.activeProfile
        assertEquals("c_special", reloadedProfile.id)
        assertEquals(specialName, reloadedProfile.name)
        assertEquals(SubtitleStyleDefaults.Large.fontSizeSp, reloadedProfile.fontSizeSp)
    }

    @Test
    fun malformedCorruptAndCollidingDiskDataRecoversSafely() {
        val malformed = SubtitleStyleStore(readRaw = { "{not-valid-json" }, writeRaw = {})
        assertEquals(SubtitleStyleDefaults.BuiltInProfiles.size, malformed.state.value.profiles.size)
        assertEquals(SubtitleStyleDefaults.Default, malformed.state.value.activeProfile)

        val messyJson =
            """
            {
              "schemaVersion": 1,
              "activeProfileId": "deleted_or_unknown",
              "customProfiles": [
                {"id": "${SubtitleStyleDefaults.DEFAULT_ID}", "name": "企图覆盖内置", "fontSizeSp": 30},
                {"id": "c1", "name": "   ", "fontSizeSp": 20},
                {"id": "c2", "name": "  保留项  ", "fontSizeSp": 100, "appearance": "NO_SUCH", "position": "BAD"},
                {"id": "c2", "name": "重复ID应忽略", "fontSizeSp": 14}
              ]
            }
            """.trimIndent()

        val recovered = SubtitleStyleStore(readRaw = { messyJson }, writeRaw = {})
        assertEquals(SubtitleStyleDefaults.DEFAULT_ID, recovered.state.value.activeProfile.id)
        assertEquals(SubtitleStyleDefaults.BuiltInProfiles.size + 1, recovered.state.value.profiles.size)
        assertEquals(
            SubtitleStyleProfile(
                id = "c2",
                name = "保留项",
                fontSizeSp = 32,
                appearance = SubtitleAppearance.TranslucentBlack,
                position = SubtitlePosition.Standard,
                builtIn = false,
            ),
            recovered.state.value.profiles.last(),
        )
    }

    @Test
    fun enforcesDuplicateNamesAndSuggestsUniqueCopyNames() {
        var seq = 0
        val store = SubtitleStyleStore(
            readRaw = { null },
            writeRaw = {},
            idGenerator = { "c_${++seq}" },
        )

        val defaultName = SubtitleStyleDefaults.Default.name
        val largeName = SubtitleStyleDefaults.Large.name
        assertTrue(store.isNameDuplicate(defaultName))
        assertTrue(store.isNameDuplicate("  $largeName  "))
        assertNull(store.createProfile(defaultName))

        val copy1Name = store.suggestUniqueCopyName(defaultName)
        assertNotEquals(defaultName, copy1Name)
        assertFalse(store.isNameDuplicate(copy1Name))
        val copy1 = store.createProfile(copy1Name, SubtitleStyleDefaults.Default)!!

        val copy2Name = store.suggestUniqueCopyName(defaultName)
        assertNotEquals(copy1Name, copy2Name)
        assertFalse(store.isNameDuplicate(copy2Name))
        val copy2 = store.createProfile(copy2Name, SubtitleStyleDefaults.Default)!!

        val copy3Name = store.suggestUniqueCopyName(defaultName)
        assertTrue(copy3Name != copy1Name && copy3Name != copy2Name)
        assertFalse(store.isNameDuplicate(copy3Name))

        assertTrue(store.isNameDuplicate(copy1Name))
        assertFalse(store.isNameDuplicate(copy1Name, excludeProfileId = copy1.id))

        assertFalse(store.updateProfile(copy2.id, name = copy1Name))
        assertFalse(store.updateProfile(copy2.id, name = defaultName))
        assertTrue(store.updateProfile(copy2.id, name = "夜间专享"))
        assertTrue(store.isNameDuplicate("夜间专享"))

        // 极限长度名称也能生成合法不重复的副本名
        val maxBase = "a".repeat(SubtitleStyleDefaults.MAX_PROFILE_NAME_LENGTH)
        store.createProfile(maxBase, SubtitleStyleDefaults.Default)!!
        val longCopy = store.suggestUniqueCopyName(maxBase)
        assertEquals(SubtitleStyleDefaults.MAX_PROFILE_NAME_LENGTH, SubtitleStyleDefaults.nameLength(longCopy))
        assertNotEquals(maxBase, longCopy)
        assertFalse(store.isNameDuplicate(longCopy))
    }

    @Test
    fun asyncLoadWithRealDiskFileRestoresMergesWithoutLeavingTempFiles() {
        val tempDir = Files.createTempDirectory("subtitle_style_store_test").toFile()
        try {
            val storageFile = File(tempDir, "subtitle_styles.json")
            val diskCustom = SubtitleStyleProfile(
                id = "disk_1",
                name = "磁盘方案",
                fontSizeSp = 24,
                appearance = SubtitleAppearance.SolidBlack,
                position = SubtitlePosition.Low,
                builtIn = false,
            )
            storageFile.writeText(
                encodeSubtitleStyleData(
                    SubtitleStyleDiskData(
                        activeProfileId = "disk_1",
                        customProfiles = listOf(diskCustom),
                    ),
                ),
            )

            // 1. 无本地抢跑改动时，执行异步任务后恢复磁盘激活方案
            val loadExecutor = ManualExecutor()
            val freshStore = SubtitleStyleStore(storageFile = storageFile, ioExecutor = loadExecutor)
            assertEquals(SubtitleStyleDefaults.DEFAULT_ID, freshStore.state.value.activeProfile.id)
            assertEquals(SubtitleStyleDefaults.BuiltInProfiles.size, freshStore.state.value.profiles.size)

            loadExecutor.runAll()
            assertEquals("disk_1", freshStore.state.value.activeProfile.id)
            assertTrue(freshStore.state.value.profiles.any { it == diskCustom })

            // 2. 异步加载完成前先本地创建：合并磁盘非冲突项并保留当前选中，且真实回写磁盘无 .tmp 残留
            val mergeExecutor = ManualExecutor()
            val raceStore = SubtitleStyleStore(
                storageFile = storageFile,
                idGenerator = { "local_1" },
                ioExecutor = mergeExecutor,
            )
            val created = raceStore.createProfile("离线先建", SubtitleStyleDefaults.Large)!!
            assertEquals("local_1", created.id)

            mergeExecutor.runAll()
            assertEquals("local_1", raceStore.state.value.activeProfile.id)
            assertTrue(raceStore.state.value.profiles.any { it.id == "local_1" })
            assertTrue(raceStore.state.value.profiles.any { it.id == "disk_1" })
            assertTrue(tempDir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })

            // 3. 重新从磁盘异步加载，验证合并结果确已原子落盘
            val verifyExecutor = ManualExecutor()
            val reloaded = SubtitleStyleStore(storageFile = storageFile, ioExecutor = verifyExecutor)
            verifyExecutor.runAll()
            assertEquals("local_1", reloaded.state.value.activeProfile.id)
            assertTrue(reloaded.state.value.profiles.any { it.id == "disk_1" })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun decodeSubtitleStyleDataDecodesSurrogatePairsAndRejectsSignedEscapesOrDeepNesting() {
        val surrogateJson =
            """
            {
              "activeProfileId": "c_emoji",
              "customProfiles": [
                {"id": "c_emoji", "name": "表情\uD83D\uDE00", "fontSizeSp": 20}
              ]
            }
            """.trimIndent()
        val decoded = decodeSubtitleStyleData(surrogateJson)
        assertEquals("c_emoji", decoded.activeProfileId)
        assertEquals(listOf("表情😀"), decoded.customProfiles.map { it.name })

        val plusEscape = """{"activeProfileId":"c1","customProfiles":[{"id":"c1","name":"\u+041"}]}"""
        val minusEscape = """{"activeProfileId":"c1","customProfiles":[{"id":"c1","name":"\u-001"}]}"""
        assertTrue(decodeSubtitleStyleData(plusEscape).customProfiles.isEmpty())
        assertTrue(decodeSubtitleStyleData(minusEscape).customProfiles.isEmpty())

        val deepNested = """{"a":""".repeat(20) + "1" + "}".repeat(20)
        val deepDecoded = decodeSubtitleStyleData(deepNested)
        assertEquals(SubtitleStyleDefaults.DEFAULT_ID, deepDecoded.activeProfileId)
        assertTrue(deepDecoded.customProfiles.isEmpty())
    }

    private class ManualExecutor : Executor {
        private val queue = ArrayDeque<Runnable>()

        override fun execute(command: Runnable) {
            queue += command
        }

        fun runAll() {
            while (queue.isNotEmpty()) {
                queue.removeFirst().run()
            }
        }
    }
}

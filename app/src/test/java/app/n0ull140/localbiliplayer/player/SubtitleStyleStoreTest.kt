package app.n0ull140.localbiliplayer.player

import app.n0ull140.localbiliplayer.model.SubtitleAppearance
import app.n0ull140.localbiliplayer.model.SubtitlePosition
import app.n0ull140.localbiliplayer.model.SubtitleStyleDefaults
import app.n0ull140.localbiliplayer.model.SubtitleStyleProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleStyleStoreTest {

    @Test
    fun defaultsContainThreeBuiltInsWithDefaultActive() {
        var persisted: String? = null
        val store = SubtitleStyleStore(readRaw = { persisted }, writeRaw = { persisted = it })

        val state = store.state.value
        assertEquals(
            listOf(
                SubtitleStyleDefaults.DEFAULT_ID,
                SubtitleStyleDefaults.LARGE_ID,
                SubtitleStyleDefaults.LARGE_OUTLINE_ID,
            ),
            state.profiles.map { it.id },
        )
        assertEquals(SubtitleStyleDefaults.Default, state.activeProfile)
        assertNull(persisted)
    }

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
        assertEquals(3, malformed.state.value.profiles.size)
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
        assertEquals(4, recovered.state.value.profiles.size)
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
    fun enforcesDuplicateNamesSuggestsUniqueCopyNamesAndMergesAsyncLoad() {
        var seq = 0
        val store = SubtitleStyleStore(
            readRaw = { null },
            writeRaw = {},
            idGenerator = { "c_${++seq}" },
        )

        assertTrue(store.isNameDuplicate("默认"))
        assertTrue(store.isNameDuplicate("  默认大字号  "))
        assertNull(store.createProfile("默认"))

        assertEquals("默认 副本", store.suggestUniqueCopyName("默认"))
        val copy1 = store.createProfile("默认 副本", SubtitleStyleDefaults.Default)!!
        assertEquals("默认 副本 2", store.suggestUniqueCopyName("默认"))
        val copy2 = store.createProfile("默认 副本 2", SubtitleStyleDefaults.Default)!!
        assertEquals("默认 副本 3", store.suggestUniqueCopyName("默认"))

        assertTrue(store.isNameDuplicate("默认 副本"))
        assertFalse(store.isNameDuplicate("默认 副本", excludeProfileId = copy1.id))

        assertFalse(store.updateProfile(copy2.id, name = "默认 副本"))
        assertFalse(store.updateProfile(copy2.id, name = "默认"))
        assertTrue(store.updateProfile(copy2.id, name = "夜间专享"))
        assertTrue(store.isNameDuplicate("夜间专享"))

        // 20 字符极限名称也能生成完整保留数字后缀的唯一副本名
        val maxBase = "a".repeat(20)
        store.createProfile(maxBase, SubtitleStyleDefaults.Default)!!
        val longCopy = store.suggestUniqueCopyName(maxBase)
        assertEquals(20, SubtitleStyleDefaults.nameLength(longCopy))
        assertTrue(longCopy.endsWith(" 副本"))

        // applyLoadedData：无本地改动时直接应用加载结果；已有本地改动时合并非冲突项并保留当前选中
        val freshStore = SubtitleStyleStore(readRaw = { null }, writeRaw = {})
        val diskCustom = SubtitleStyleProfile(
            id = "disk_1",
            name = "磁盘方案",
            fontSizeSp = 24,
            appearance = SubtitleAppearance.SolidBlack,
            position = SubtitlePosition.Low,
            builtIn = false,
        )
        freshStore.applyLoadedData(
            SubtitleStyleDiskData(
                activeProfileId = "disk_1",
                customProfiles = listOf(diskCustom),
            ),
        )
        assertEquals("disk_1", freshStore.state.value.activeProfile.id)

        val mutatedStore = SubtitleStyleStore(
            readRaw = { null },
            writeRaw = {},
            idGenerator = { "local_1" },
        )
        mutatedStore.createProfile("离线先建", SubtitleStyleDefaults.Large)!!
        mutatedStore.applyLoadedData(
            SubtitleStyleDiskData(
                activeProfileId = "disk_old_active",
                customProfiles = listOf(diskCustom),
            ),
        )
        assertEquals("local_1", mutatedStore.state.value.activeProfile.id)
        assertTrue(mutatedStore.state.value.profiles.any { it.id == "disk_1" })
    }
}

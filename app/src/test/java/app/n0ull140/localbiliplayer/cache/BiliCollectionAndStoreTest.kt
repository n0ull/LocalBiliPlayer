package app.n0ull140.localbiliplayer.cache

import app.n0ull140.localbiliplayer.model.VideoCollection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BiliCollectionAndStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parseBiliCollectionResponseExtractsMultiSectionOrderedLargeAidsAndDeduplicates() {
        val json =
            """
            {
              "code": 0,
              "message": "0",
              "data": {
                "owner": { "name": "示例UP主" },
                "ugc_season": {
                  "id": 9876543,
                  "title": "合集 \"测试\" 篇",
                  "sections": [
                    {
                      "episodes": [
                        { "aid": 117788958002745 },
                        { "aid": 117788958002746 }
                      ]
                    },
                    {
                      "episodes": [
                        { "aid": 117788958002746 },
                        { "aid": 117788958002799 }
                      ]
                    }
                  ]
                }
              }
            }
            """.trimIndent()

        val result = parseBiliCollectionResponse(json)
        assertTrue(result is CollectionFetchResult.Found)
        val collection = (result as CollectionFetchResult.Found).collection
        assertEquals("9876543", collection.id)
        assertEquals("合集 \"测试\" 篇", collection.title)
        assertEquals("示例UP主", collection.ownerName)
        assertEquals(
            listOf("117788958002745", "117788958002746", "117788958002799"),
            collection.orderedAids,
        )
        assertEquals(1, collection.episodeNumberOf("117788958002745"))
        assertEquals(3, collection.episodeNumberOf("117788958002799"))
        assertEquals(null, collection.episodeNumberOf("999"))
    }

    @Test
    fun parseBiliCollectionResponseHandlesNonCollectionErrorsAndMalformedJson() {
        val noSeason = """{"code": 0, "data": {"owner": {"name": "UP"}, "ugc_season": null}}"""
        assertEquals(CollectionFetchResult.NotInCollection, parseBiliCollectionResponse(noSeason))

        val emptyEpisodes = """{"code": 0, "data": {"ugc_season": {"id": 1, "title": "空", "sections": [{"episodes": []}]}}}"""
        assertEquals(CollectionFetchResult.NotInCollection, parseBiliCollectionResponse(emptyEpisodes))

        val notFound = parseBiliCollectionResponse("""{"code": -404, "message": "啥都木有"}""")
        assertTrue(notFound is CollectionFetchResult.Failed)
        assertTrue((notFound as CollectionFetchResult.Failed).message.contains("失效"))

        val rateLimited = parseBiliCollectionResponse("""{"code": -412, "message": "风控"}""")
        assertTrue(rateLimited is CollectionFetchResult.Failed)
        assertTrue((rateLimited as CollectionFetchResult.Failed).message.contains("412"))

        val malformed = parseBiliCollectionResponse("{not valid json")
        assertTrue(malformed is CollectionFetchResult.Failed)
    }

    @Test
    fun upsertVideoCollectionEnforcesUniqueAidOwnershipAndDropsEmptiedCollection() {
        val oldSingle = VideoCollection(
            id = "col_old_single",
            title = "旧合集单条",
            ownerName = "UP",
            orderedAids = listOf("a1"),
        )
        val oldShared = VideoCollection(
            id = "col_old_shared",
            title = "旧合集多条",
            ownerName = "UP",
            orderedAids = listOf("a2", "a3"),
        )
        val incoming = VideoCollection(
            id = "col_new",
            title = "新合集",
            ownerName = "UP",
            orderedAids = listOf("a1", "a2", "a4"),
        )

        val merged = upsertVideoCollection(listOf(oldSingle, oldShared), incoming)
        assertEquals(listOf("col_old_shared", "col_new"), merged.map(VideoCollection::id))
        assertEquals(listOf("a3"), merged[0].orderedAids)
        assertEquals(listOf("a1", "a2", "a4"), merged[1].orderedAids)

        // 同 id 再次整合时原地替换，不产生重复条目
        val updatedIncoming = incoming.copy(title = "新合集（修订）", orderedAids = listOf("a1", "a2", "a4", "a5"))
        val replaced = upsertVideoCollection(merged, updatedIncoming)
        assertEquals(listOf("col_old_shared", "col_new"), replaced.map(VideoCollection::id))
        assertEquals("新合集（修订）", replaced[1].title)
        assertEquals(listOf("a1", "a2", "a4", "a5"), replaced[1].orderedAids)
    }

    @Test
    fun collectionStorePersistsEscapedJsonRemovesAndClears() {
        val file = File(tempFolder.root, "collections.json")
        val store = CollectionStore(file)
        assertEquals(emptyList<VideoCollection>(), store.load())

        val first = VideoCollection(
            id = "100",
            title = "标题含\"引号\"与\\斜杠\n换行",
            ownerName = "作者A",
            orderedAids = listOf("1001", "1002"),
        )
        val second = VideoCollection(
            id = "200",
            title = "合集二",
            ownerName = "作者B",
            orderedAids = listOf("2001", "2002"),
        )

        store.upsert(first)
        store.upsert(second)
        assertEquals(listOf(first, second), store.load())

        val afterRemove = store.remove("100")
        assertEquals(listOf(second), afterRemove)
        assertEquals(listOf(second), store.load())

        assertEquals(emptyList<VideoCollection>(), store.clearAll())
        assertFalse(file.exists())
        assertEquals(emptyList<VideoCollection>(), store.load())
    }
}

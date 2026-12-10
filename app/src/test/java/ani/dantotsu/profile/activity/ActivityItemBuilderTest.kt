package ani.dantotsu.profile.activity

import ani.dantotsu.connections.anilist.api.Notification
import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityItemBuilderTest {
    private fun note(type: String, context: String? = null, episode: Int? = null, deleted: String? = null, reason: String? = null) =
        Notification(
            typename = "T", id = 1, notificationType = type, createdAt = 0,
            context = context, episode = episode, deletedMediaTitle = deleted, reason = reason,
        )

    @Test
    fun unknownTypeFallsBackToContextThenGenericLabel() {
        assertEquals("ctx", ActivityItemBuilder.getContent(note("SOMETHING_NEW", "ctx")))
        assertEquals("Notification", ActivityItemBuilder.getContent(note("SOMETHING_NEW")))
    }

    @Test
    fun customTypesShowTheirContext() {
        listOf("COMMENT_REPLY", "COMMENT_WARNING", "DANTOTSU_UPDATE", "SUBSCRIPTION").forEach {
            assertEquals("hello", ActivityItemBuilder.getContent(note(it, "hello")))
        }
    }

    @Test
    fun deletionAndDataChangeMessages() {
        assertEquals("Gone has been deleted from the site", ActivityItemBuilder.getContent(note("MEDIA_DELETION", deleted = "Gone")))
        assertEquals(true, ActivityItemBuilder.getContent(note("MEDIA_DATA_CHANGE", reason = "new cover")).endsWith("data change: new cover"))
    }

    @Test
    fun airingMentionsTheEpisode() {
        assertEquals(true, ActivityItemBuilder.getContent(note("AIRING", episode = 7)).startsWith("Episode 7 of"))
    }

    private fun ago(ms: Long) = ((System.currentTimeMillis() - ms) / 1000).toInt()

    @Test
    fun dateTimeBuckets() {
        assertEquals("", ActivityItemBuilder.getDateTime(100))
        assertEquals("Just now", ActivityItemBuilder.getDateTime(ago(5_000)))
        assertEquals("1 minute ago", ActivityItemBuilder.getDateTime(ago(61_000)))
        assertEquals("5 minutes ago", ActivityItemBuilder.getDateTime(ago(5 * 60_000L + 5_000)))
        assertEquals("1 hour ago", ActivityItemBuilder.getDateTime(ago(3_600_000L + 5_000)))
        assertEquals("3 hours ago", ActivityItemBuilder.getDateTime(ago(3 * 3_600_000L + 5_000)))
        assertEquals("1 day ago", ActivityItemBuilder.getDateTime(ago(86_400_000L + 5_000)))
        assertEquals("4 days ago", ActivityItemBuilder.getDateTime(ago(4 * 86_400_000L + 5_000)))
    }
}

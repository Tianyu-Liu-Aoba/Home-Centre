package dev.homecentre

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BilibiliLinksTest {
    @Test fun acceptsVideoIdsAndSanitizesShareUrls() {
        val link = bilibiliLink("【Video】https://m.bilibili.com/video/BV1B7411m7LV/?p=2&t=30&spm_id_from=share。")!!
        assertEquals("https://www.bilibili.com/video/BV1B7411m7LV/?p=2&t=30", link.pageUrl)
        assertEquals("$BILIBILI_PLAYER?bvid=BV1B7411m7LV&autoplay=0&p=2&t=30", (link as BilibiliLink.Video).playerUrl)
        assertEquals("$BILIBILI_PLAYER?aid=42&autoplay=0", (bilibiliLink("AV0042") as BilibiliLink.Video).playerUrl)
        assertEquals(BilibiliLink.Video("BV1B7411m7LV"), bilibiliLink("BV1B7411m7LV"))
    }

    @Test fun acceptsBilibiliShortLinksFromShareText() {
        assertEquals(BilibiliLink.Short("Ab123"), bilibiliLink("【Video】 https://b23.tv/Ab123?share=1"))
    }

    @Test fun rejectsUnrelatedAndMalformedLinks() {
        listOf(
            "https://www.bilibili.com.example.org/video/BV1B7411m7LV",
            "https://b23.tv@example.org/Ab123",
            "https://example.org@b23.tv/Ab123",
            "https://b23.tv:8443/Ab123",
            "https://www.bilibili.com/video/BV1B7411m7LV/other",
            "https://www.bilibili.com/bangumi/play/ep42",
            "av0",
            "av9999999999999999999"
        ).forEach { assertNull(it, bilibiliLink(it)) }
    }

    @Test fun searchTreatsTheEntireQueryAsText() {
        assertEquals(BILIBILI_HOME, bilibiliSearch(" "))
        assertEquals("https://search.bilibili.com/all?keyword=%E8%A7%86%E9%A2%91+%26+cats", bilibiliSearch(" 视频 & cats "))
    }
}

package cn.xux.cloudworkbench

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChronicleFeedTest {
    @Test fun formattedEntriesRetainTextAndPreferPublicationDatesInEitherOrder() {
        val feed = """
            <feed xmlns="http://www.w3.org/2005/Atom" xml:base="../news/">
              <entry xml:base="world/">
                <title>First</title><published>2026-11-20T12:00:00Z</published>
                <summary type="xhtml"><div xmlns="http://www.w3.org/1999/xhtml"><p>Read <b>this</b>.</p><p>More.</p></div></summary>
                <updated>2026-11-22T12:00:00Z</updated><link href="first"/>
              </entry>
              <entry><updated>2026-11-22T12:00:00Z</updated><published>2026-11-19T12:00:00Z</published>
                <title>Second</title><link xml:base="other/" href="second"/></entry>
              <entry><updated>2026-11-21T12:00:00Z</updated><title>Third</title><link href="third"/></entry>
            </feed>
        """.trimIndent()
        assertEquals(listOf(
            DailyItem("First", "2026-11-20", "https://test.example/news/world/first", "Read this. More."),
            DailyItem("Second", "2026-11-19", "https://test.example/news/other/second"),
            DailyItem("Third", "2026-11-21", "https://test.example/news/third")
        ), ChronicleDaily.syndication(feed, "https://test.example/feeds/main.atom"))
    }

    @Test fun rssKeepsEscapedHtmlAndRfcDates() {
        val feed = """<rss><channel><item><title>News</title>
            <description><![CDATA[<p>First <b>report</b></p>]]></description>
            <pubDate>Fri, 20 Nov 2026 12:00:00 GMT</pubDate>
            <link>https://test.example/news</link></item></channel></rss>"""
        assertEquals(listOf(DailyItem("News", "2026-11-20", "https://test.example/news", "First report")),
            ChronicleDaily.syndication(feed, "https://test.example/feed"))
    }
}

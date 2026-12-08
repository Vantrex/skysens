package de.vantrex.skysens.backend.patchradar.adapter.out.forum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.patchradar.domain.FeedItem;
import de.vantrex.skysens.backend.patchradar.domain.ForumException;
import de.vantrex.skysens.backend.patchradar.domain.NoteLine;
import de.vantrex.skysens.backend.patchradar.domain.PatchSource;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The feed and post parsers against fixtures cut from the real forum (see {@code patchradar/README.md}): Hypixel Team
 * posts only, plus constructed player entries.
 */
class ForumParsingTest {

    static String fixture(String name) throws IOException {
        try (InputStream in = ForumParsingTest.class.getResourceAsStream("/patchradar/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static InputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void readsTheAlphaFeedWithItsPlayerThread() throws IOException {
        List<FeedItem> items = ForumRss.parse(stream(fixture("alpha.rss")), PatchSource.ALPHA);

        assertThat(items).hasSize(3);
        FeedItem first = items.getFirst();
        assertThat(first.threadId()).isEqualTo(6179426L);
        assertThat(first.source()).isEqualTo(PatchSource.ALPHA);
        assertThat(first.title()).isEqualTo("[December 7] Mining Remastered Alpha Testing #3");
        assertThat(first.url())
                .isEqualTo("https://hypixel.net/threads/december-7-mining-remastered-alpha-testing-3.6179426/");
        assertThat(first.publishedAt()).isEqualTo(Instant.parse("2026-12-08T13:31:11Z"));
        assertThat(first.official()).isTrue();
        assertThat(first.contentHtml()).contains("Pocket Lightning Rod").contains("Read more");

        FeedItem player = items.getLast();
        assertThat(player.threadId()).isEqualTo(1000001L);
        assertThat(player.author()).isEqualTo("ExamplePlayer");
        assertThat(player.official()).isFalse();
    }

    @Test
    void readsTheLiveFeed() throws IOException {
        List<FeedItem> items = ForumRss.parse(stream(fixture("live.rss")), PatchSource.LIVE);

        assertThat(items).hasSize(2).allSatisfy(item -> {
            assertThat(item.official()).isTrue();
            assertThat(item.source()).isEqualTo(PatchSource.LIVE);
            assertThat(item.url()).startsWith("https://hypixel.net/threads/");
        });
    }

    @Test
    void aPageThatIsNotRssIsAFailureNotAnEmptyFeed() {
        assertThatThrownBy(() -> ForumRss.parse(stream("<!DOCTYPE html><html><head><title>Just a moment...</title>"
                + "</head><body>Checking your browser</body></html>"), PatchSource.ALPHA))
                .isInstanceOf(ForumException.class);
        assertThatThrownBy(() -> ForumRss.parse(stream(""), PatchSource.ALPHA)).isInstanceOf(ForumException.class);
        assertThatThrownBy(() -> ForumRss.parse(stream("<rss version=\"2.0\"></rss>"), PatchSource.ALPHA))
                .isInstanceOf(ForumException.class);
    }

    @Test
    void refusesExternalEntities() {
        String xml = "<?xml version=\"1.0\"?><!DOCTYPE rss [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
                + "<rss><channel><item><title>&x;</title></item></channel></rss>";
        assertThatThrownBy(() -> ForumRss.parse(stream(xml), PatchSource.ALPHA)).isInstanceOf(ForumException.class);
    }

    @Test
    void threadIdFromGuidElseFromLink() {
        assertThat(ForumRss.threadId("urn:xenforo:thread:42", null)).isEqualTo(42L);
        assertThat(ForumRss.threadId(null, "https://hypixel.net/threads/some-title.6179426/")).isEqualTo(6179426L);
        assertThat(ForumRss.threadId("something", "https://hypixel.net/")).isNull();
    }

    @Test
    void readsTheFirstPostOfAThreadPage() throws IOException {
        List<NoteLine> lines = PostHtml.threadLines(fixture("thread.html"));

        assertThat(lines).hasSize(43);
        assertThat(lines.getFirst()).isEqualTo(NoteLine.of("Changes", 0,
                "Added the remaining missing assets (skins, sprites, skulls)"));
        assertThat(lines.get(2).text()).isEqualTo("Reworked the recipe of the Pocket Lightning Rod so that it no "
                + "longer asks for an Enchanted Copper Block");
        assertThat(lines.get(3).text()).startsWith("Blade Oil and Gordian Knot's curse");
        assertThat(lines.getLast().section()).isEqualTo("Bug Fixes");
        assertThat(lines.getLast().text()).isEqualTo("Fixed the Anvils in Slimehold being unusable");
        // The constructed player reply after the first post is never read.
        assertThat(lines).noneMatch(line -> line.text().contains("Constructed reply"));
    }

    @Test
    void aThreadPageWithoutAnOfficialFirstPostIsAFailure() {
        assertThatThrownBy(() -> PostHtml.threadLines("<html><body>Just a moment...</body></html>"))
                .isInstanceOf(ForumException.class).hasMessageContaining("no post");
        assertThatThrownBy(() -> PostHtml.threadLines("<article class=\"message message--post\" "
                + "data-author=\"ExamplePlayer\"><div class=\"message-body\"><div class=\"bbWrapper\"><ul><li>x</li>"
                + "</ul></div></div></article>"))
                .isInstanceOf(ForumException.class).hasMessageContaining("not by");
        assertThatThrownBy(() -> PostHtml.threadLines("<article class=\"message message--post\" "
                + "data-author=\"Hypixel Team\"><div class=\"message-body\"><div class=\"bbWrapper\"> </div></div>"
                + "</article>"))
                .isInstanceOf(ForumException.class).hasMessageContaining("no text");
    }

    @Test
    void nestedBulletsHaveTheirOwnTextAndDepth() {
        List<NoteLine> lines = PostHtml.contentLines("<div class=\"bbWrapper\"><h2>New Items</h2><ul>"
                + "<li>Added the Golemheart Lantern<ul><li>Costs 3x Golemhearts</li><li>Sells for 10k</li></ul></li>"
                + "<li>Second</li></ul><h4>Fixes</h4><ol><li>Fixed&nbsp;a​ bug</li></ol></div>");

        assertThat(lines).containsExactly(
                NoteLine.of("New Items", 0, "Added the Golemheart Lantern"),
                NoteLine.of("New Items", 1, "Costs 3x Golemhearts"),
                NoteLine.of("New Items", 1, "Sells for 10k"),
                NoteLine.of("New Items", 0, "Second"),
                NoteLine.of("Fixes", 0, "Fixed a bug"));
    }

    @Test
    void aPostWithoutListsIsReadAsParagraphsAndReadMoreIsDropped() {
        List<NoteLine> lines = PostHtml.contentLines("<div class=\"bbWrapper\">The Alpha Network is now open!<br />"
                + "<br />Come test the <b>Golemheart Lantern</b>.<br /><a href=\"https://hypixel.net/threads/x.1/\" "
                + "class=\"link link--internal\">Read more</a></div>");

        assertThat(lines).containsExactly(NoteLine.of(null, 0, "The Alpha Network is now open!"),
                NoteLine.of(null, 0, "Come test the Golemheart Lantern."));
    }

    @Test
    void theFeedsCutOffCopyGivesItsBullets() throws IOException {
        FeedItem item = ForumRss.parse(stream(fixture("alpha.rss")), PatchSource.ALPHA).getFirst();

        List<NoteLine> lines = PostHtml.contentLines(item.contentHtml());

        assertThat(lines).hasSize(4);
        assertThat(lines.getFirst().section()).isEqualTo("Changes");
    }
}

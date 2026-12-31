package de.madtreasures.cliphafen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public final class VideoLinkTest {
    private static final String ID = "abc_DEf-123";
    private static final String URL = "https://www.youtube.com/watch?v=" + ID;

    @Test public void stripsTrackingAndPlaylists() {
        assertEquals(List.of(URL), VideoLink.parse(URL + "&list=ABC&index=3"));
        assertEquals(List.of(URL), VideoLink.parse("http://m.youtube.com/watch?t=0&v=" + ID + "#t=2"));
        assertEquals(List.of(URL), VideoLink.parse("youtube.com/watch?v=" + ID));
    }

    @Test public void parsesSharesAndShorts() {
        assertEquals(List.of(URL), VideoLink.parse("Titel\nhttps://youtu.be/" + ID + "?si=sample"));
        assertEquals(List.of(URL), VideoLink.parse("https://youtube.com/shorts/" + ID));
        assertEquals(List.of(URL), VideoLink.parse("https://www.youtube-nocookie.com/embed/" + ID));
        assertEquals(List.of(URL), VideoLink.parse("https://www.youtube.com/live/" + ID + "?t=15"));
    }

    @Test public void rejectsNonVideoOrMalformedLinks() {
        for (String invalid : new String[] {null, "", "https://youtu.be/", "youtu.be/123",
                URL + "x", "https://youtube.com/playlist?list=" + ID, "youtube.com/@channel",
                "https://example.org/" + URL, "https://notyoutube.com/watch?v=" + ID,
                "https://www.youtube.com.example/watch?v=" + ID, "https://foo.youtube.com/watch?v=" + ID,
                "https://youtu.be/" + ID + "/extra", "file:///data/test", "--exec some_command"}) {
            assertTrue(invalid, VideoLink.parse(invalid).isEmpty());
        }
    }

    @Test public void mixedLinksAreCanonicalAndOrdered() {
        String second = "https://www.youtube.com/watch?v=X_Y-0123456";
        String third = "https://www.youtube.com/watch?v=0123456789A";
        String input = "Text\n" + URL + "?bad\n" + URL + "&list=AB\r\n"
                + "https://youtu.be/X_Y-0123456?t=5,https://m.youtube.com/shorts/" + ID
                + ";youtu.be/0123456789A https://notyoutube.com/watch?v=99999999999 "
                + "https://youtu.be/%%% " + second;
        assertEquals(List.of(URL, second, third), VideoLink.parse(input));
    }

    @Test public void constrainsEveryFormatToChosenResolutionAndMp4() {
        for (int height : new int[]{360, 720, 1080}) {
            for (String choice : VideoEngine.format(height).split("/")) {
                assertTrue(choice.contains("[height<=" + height + "]"));
                assertTrue(choice.contains("[ext=mp4]"));
                assertTrue(choice.startsWith("b[") || choice.contains("+ba[ext=m4a]"));
            }
        }
        assertTrue(VideoEngine.format(0).startsWith("wv[ext=mp4]+wa[ext=m4a]"));
        assertThrows(IllegalArgumentException.class, () -> VideoEngine.format(-1));
    }
}

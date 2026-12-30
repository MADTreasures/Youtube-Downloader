package de.madtreasures.cliphafen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class VideoLinkTest {
    private static final String ID = "abc_DEf-123";
    private static final String URL = "https://www.youtube.com/watch?v=" + ID;

    @Test public void stripsTrackingAndPlaylists() {
        assertEquals(URL, VideoLink.fromText(URL + "&list=ABC&index=3"));
        assertEquals(URL, VideoLink.fromText("http://m.youtube.com/watch?t=0&v=" + ID + "#t=2"));
        assertEquals(URL, VideoLink.fromText("youtube.com/watch?v=" + ID));
    }

    @Test public void parsesSharesAndShorts() {
        assertEquals(URL, VideoLink.fromText("Titel\nhttps://youtu.be/" + ID + "?si=sample"));
        assertEquals(URL, VideoLink.fromText("https://youtube.com/shorts/" + ID));
        assertEquals(URL, VideoLink.fromText("https://www.youtube-nocookie.com/embed/" + ID));
        assertEquals(URL, VideoLink.fromText("https://www.youtube.com/live/" + ID + "?t=15"));
    }

    @Test public void rejectsNonVideoOrMalformedLinks() {
        for (String invalid : new String[] {null, "", "https://youtu.be/", "youtu.be/123",
                URL + "x", "https://youtube.com/playlist?list=" + ID, "youtube.com/@channel",
                "https://example.org/" + URL, "https://notyoutube.com/watch?v=" + ID,
                "https://www.youtube.com.example/watch?v=" + ID, "https://foo.youtube.com/watch?v=" + ID,
                "https://youtu.be/" + ID + "/extra", "file:///data/test", "--exec some_command"}) {
            assertNull(invalid, VideoLink.fromText(invalid));
        }
    }

    @Test public void constrainsEveryFormatToChosenResolutionAndMp4() {
        for (int height : new int[]{360, 720, 1080}) {
            for (String choice : VideoEngine.format(height).split("/")) {
                assertTrue(choice.contains("[height<=" + height + "]"));
                assertTrue(choice.contains("[ext=mp4]"));
                assertTrue(choice.startsWith("b[") || choice.contains("+ba[ext=m4a]"));
            }
        }
        assertThrows(IllegalArgumentException.class, () -> VideoEngine.format(0));
    }
}

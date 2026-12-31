package de.madtreasures.cliphafen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.ArrayList;

import de.madtreasures.cliphafen.DownloadQueue.Item;
import de.madtreasures.cliphafen.DownloadQueue.Phase;
import de.madtreasures.cliphafen.DownloadQueue.Snapshot;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "de-rDE-w390dp-h820dp-xhdpi")
public class MainActivityTest {
    private static final String SHARE = "https://youtu.be/abc_DEf-123?si=hello";
    private static final String VIDEO = "https://www.youtube.com/watch?v=abc_DEf-123";

    @Test public void sharePopulatesLinkWithoutStartingDownload() {
        Intent intent = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "Ein Test\n" + SHARE);
        try (var controller = Robolectric.buildActivity(MainActivity.class, intent).setup()) {
            MainActivity screen = controller.get();
            EditText link = screen.findViewById(R.id.link);
            assertEquals(List.of(VIDEO), VideoLink.parse(link.getText()));
            assertNull(shadowOf(screen.getApplication()).getNextStartedService());
        }
    }

    @Test public void pasteClearAndInvalidLink() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity screen = controller.get();
            screen.getSystemService(ClipboardManager.class)
                    .setPrimaryClip(ClipData.newPlainText("link", SHARE));
            EditText link = screen.findViewById(R.id.link);
            assertEquals("", link.getText().toString());
            screen.findViewById(R.id.paste).performClick();
            assertEquals(List.of(VIDEO), VideoLink.parse(link.getText()));
            screen.findViewById(R.id.clear).performClick();
            assertEquals("", link.getText().toString());
            link.setText("https://example.com/test");
            screen.findViewById(R.id.download).performClick();
            TextView feedback = screen.findViewById(R.id.feedback);
            assertEquals(View.VISIBLE, feedback.getVisibility());
            assertEquals(screen.getString(R.string.invalid), feedback.getText().toString());
            assertNull(shadowOf(screen.getApplication()).getNextStartedService());
        }
    }

    @Test public void repeatedSharesAndPastesStartOneBatchWithChosenResolution() {
        Intent intent = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, SHARE);
        try (var controller = Robolectric.buildActivity(MainActivity.class, intent).setup()) {
            MainActivity screen = controller.get();
            ArrayList<CharSequence> urls = new ArrayList<>(List.of(VIDEO, "youtu.be/00000000002"));
            screen.onNewIntent(new Intent(Intent.ACTION_SEND_MULTIPLE).setType("text/plain")
                    .putCharSequenceArrayListExtra(Intent.EXTRA_TEXT, urls));
            screen.getSystemService(ClipboardManager.class).setPrimaryClip(
                    ClipData.newPlainText("links", "youtu.be/00000000003\nyoutu.be/00000000002"));
            screen.findViewById(R.id.paste).performClick();
            TextView count = screen.findViewById(R.id.count);
            assertEquals("3 Videos erkannt", count.getText().toString());
            assertNull(shadowOf(screen.getApplication()).getNextStartedService());
            screen.findViewById(R.id.high).performClick();
            screen.findViewById(R.id.download).performClick();
            Intent request = shadowOf(screen.getApplication()).getNextStartedService();
            assertEquals(1080, request.getIntExtra("quality", 0));
            assertEquals(List.of(VIDEO, "https://www.youtube.com/watch?v=00000000002",
                    "https://www.youtube.com/watch?v=00000000003"), request.getStringArrayListExtra("urls"));
            assertEquals(0, ((EditText)screen.findViewById(R.id.link)).length());
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void defaultResolutionAndLayout() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity screen = controller.get();
            RadioGroup quality = screen.findViewById(R.id.qualities);
            assertEquals(R.id.smallest, quality.getCheckedRadioButtonId());
            render(screen, "home", 780, 1640);
            assertTrue(screen.findViewById(R.id.link).getWidth() > 240);
            EditText field = screen.findViewById(R.id.link);
            field.setText("https://youtu.be/abc_DEf-123\nhttps://youtu.be/00000000002\nhttps://youtu.be/00000000003");
            render(screen, "selection", 780, 1640);
            field.setText("");
            screen.render(new Snapshot(List.of(
                    new Item(VIDEO, 720, Phase.RUNNING, R.string.downloading, 68, "Wanderung in den Alpen"),
                    new Item("two", 720, Phase.WAITING, 0, -1, "youtu.be/00000000002"),
                    new Item("three", 720, Phase.WAITING, 0, -1, "youtu.be/00000000003")), 0, 0));
            render(screen, "queue", 780, 1840);
            LinearLayout rows = screen.findViewById(R.id.queue);
            assertEquals(3, rows.getChildCount());
            ProgressBar bar = rows.getChildAt(0).findViewById(R.id.progress);
            assertEquals(68, bar.getProgress());
            rows.getChildAt(1).findViewById(R.id.cancel).performClick();
            assertEquals("two", shadowOf(screen.getApplication()).getNextStartedService().getStringExtra("url"));
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void verificationOpensOnlyOnceAndPausedVideoNeedsManualRetry() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity screen = controller.get();
            screen.render(new Snapshot(List.of(
                    new Item(VIDEO, 360, Phase.RUNNING, R.string.checking, -1, "youtu.be/abc_DEf-123")), 0, 0));
            Snapshot error = new Snapshot(List.of(
                    new Item(VIDEO, 360, Phase.FAILED, R.string.verification_required, -1, "youtu.be/abc_DEf-123"),
                    new Item("two", 360, Phase.PAUSED, 0, -1, "youtu.be/00000000002")), 0, 0);
            screen.render(error);
            Intent browser = shadowOf(screen).getNextStartedActivity();
            assertEquals(GuestActivity.class.getName(), browser.getComponent().getClassName());
            assertEquals(360, browser.getIntExtra("quality", -1));
            assertEquals(VIDEO, browser.getDataString());
            screen.render(error);
            assertNull(shadowOf(screen).getNextStartedActivity());
            assertNull(shadowOf(screen.getApplication()).getNextStartedService());
            render(screen, "verification", 780, 1840);
            LinearLayout rows = screen.findViewById(R.id.queue);
            rows.getChildAt(0).findViewById(R.id.check_browser).performClick();
            assertEquals(VIDEO, shadowOf(screen).getNextStartedActivity().getDataString());
            rows.getChildAt(1).findViewById(R.id.retry).performClick();
            Intent retry = shadowOf(screen.getApplication()).getNextStartedService();
            assertEquals(List.of("two"), retry.getStringArrayListExtra("urls"));
        }
    }

    @Test public void countdownAndForbiddenErrorDoNotTriggerBrowser() {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity screen = controller.get();
            screen.render(new Snapshot(List.of(new Item(VIDEO, 360, Phase.WAITING, 0, -1, "Test", 15)), 1, 0));
            TextView label = screen.findViewById(R.id.status);
            assertEquals("360p · Start in 15 s", label.getText().toString());
            screen.render(new Snapshot(List.of(new Item(VIDEO, 360, Phase.RUNNING, R.string.checking, -1, "Test")), 1, 0));
            screen.render(new Snapshot(List.of(new Item(VIDEO, 360, Phase.FAILED, R.string.forbidden, -1, "Test")), 1, 0));
            assertNull(shadowOf(screen).getNextStartedActivity());
            assertEquals(View.VISIBLE, screen.findViewById(R.id.check_browser).getVisibility());
        }
    }

    private static void render(MainActivity screen, String name, int width, int height) throws Exception {
        View view = screen.findViewById(R.id.screen);
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
        Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(frame);
        canvas.drawColor(screen.getColor(R.color.page));
        view.draw(canvas);
        File output = new File("build/reports/" + name + ".png");
        output.getParentFile().mkdirs();
        try (FileOutputStream stream = new FileOutputStream(output)) {
            assertTrue(frame.compress(Bitmap.CompressFormat.PNG, 100, stream));
        }
    }
}

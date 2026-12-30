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
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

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
            assertEquals(VIDEO, link.getText().toString());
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
            assertEquals(VIDEO, link.getText().toString());
            screen.findViewById(R.id.paste).performClick();
            assertEquals("", link.getText().toString());
            link.setText("https://example.com/test");
            screen.findViewById(R.id.download).performClick();
            TextView feedback = screen.findViewById(R.id.feedback);
            assertEquals(View.VISIBLE, feedback.getVisibility());
            assertEquals(screen.getString(R.string.invalid), feedback.getText().toString());
            assertNull(shadowOf(screen.getApplication()).getNextStartedService());
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void defaultResolutionAndLayout() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity screen = controller.get();
            RadioGroup quality = screen.findViewById(R.id.qualities);
            assertEquals(R.id.medium, quality.getCheckedRadioButtonId());
            View view = screen.findViewById(R.id.screen);
            view.measure(View.MeasureSpec.makeMeasureSpec(780, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1640, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, 780, 1640);
            assertTrue(screen.findViewById(R.id.link).getWidth() > 240);
            Bitmap frame = Bitmap.createBitmap(780, 1640, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(frame);
            canvas.drawColor(screen.getColor(R.color.page));
            view.draw(canvas);
            File output = new File("build/reports/home.png");
            output.getParentFile().mkdirs();
            try (FileOutputStream stream = new FileOutputStream(output)) {
                assertTrue(frame.compress(Bitmap.CompressFormat.PNG, 100, stream));
            }
        }
    }
}

package posa.benchmark;

import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import com.android.uiautomator.core.Configurator;
import com.android.uiautomator.core.UiObject;
import com.android.uiautomator.core.UiScrollable;
import com.android.uiautomator.core.UiSelector;
import com.android.uiautomator.testrunner.UiAutomatorTestCase;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import org.json.JSONArray;
import org.json.JSONObject;

/** Read the actual result titles from the installed activity's accessibility tree. */
@SuppressWarnings("deprecation")
public class SemanticUiProbe extends UiAutomatorTestCase {
    private static final String APP = "ai.unplugged.posa.debug";
    private static final String PREFIX = APP + ":id/";
    private static final long TIMEOUT_MS = 20_000;

    private static class Control extends UiObject {
        Control(String id) {
            super(new UiSelector().packageName(APP).resourceId(PREFIX + id));
        }

        AccessibilityNodeInfo window() {
            AccessibilityNodeInfo current = findAccessibilityNodeInfo(0);
            if (current == null) throw new AssertionError("Ask window unavailable");
            for (AccessibilityNodeInfo parent; (parent = current.getParent()) != null;) current = parent;
            return current;
        }
    }

    private final UiScrollable page = new UiScrollable(new UiSelector().packageName(APP).scrollable(true));

    private static ArrayList<AccessibilityNodeInfo> visible(AccessibilityNodeInfo root, String id) {
        root.refresh();
        ArrayList<AccessibilityNodeInfo> nodes = new ArrayList<>();
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId(PREFIX + id)) {
            if (n.refresh() && n.isVisibleToUser()) nodes.add(n);
        }
        nodes.sort(Comparator.comparingInt(n -> bounds(n).top));
        return nodes;
    }

    private static Rect bounds(AccessibilityNodeInfo n) {
        Rect rect = new Rect();
        n.getBoundsInScreen(rect);
        return rect;
    }

    private static AccessibilityNodeInfo await(AccessibilityNodeInfo root, String id) {
        long until = SystemClock.uptimeMillis() + TIMEOUT_MS;
        do {
            ArrayList<AccessibilityNodeInfo> nodes = visible(root, id);
            if (!nodes.isEmpty()) return nodes.get(0);
            SystemClock.sleep(5);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("Missing visible Ask control " + id);
    }

    private void scrollToForm() throws Exception {
        Control field = new Control("question");
        if (!field.exists() || !new Control("answer").exists()) page.scrollToBeginning(5);
        assertTrue("Question entry unavailable", field.waitForExists(2000));
    }

    private JSONObject search(JSONObject query) throws Exception {
        scrollToForm();
        AccessibilityNodeInfo root = new Control("question").window();
        Bundle text = new Bundle();
        text.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query.getString("query"));
        assertTrue("Could not enter question", await(root, "question").performAction(
                AccessibilityNodeInfo.ACTION_SET_TEXT, text));
        long until = SystemClock.uptimeMillis() + 3000;
        while (!visible(root, "result_title").isEmpty() || !visible(root, "status").isEmpty()) {
            if (SystemClock.uptimeMillis() > until) throw new AssertionError("Previous result still visible");
            SystemClock.sleep(5);
        }
        assertEquals(query.getString("query"), await(root, "question").getText().toString());
        Rect button = bounds(await(root, "answer"));
        long start = SystemClock.elapsedRealtimeNanos();
        assertTrue("Could not tap Search", getUiDevice().swipe(
                button.centerX(), button.centerY(), button.centerX(), button.centerY(), 1));
        await(root, "result_title");
        double durationMs = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0;
        assertEquals("Top 3 related cards", await(root, "status").getText().toString());
        // Scrolling to the remaining cards can move the notice off screen.
        ArrayList<AccessibilityNodeInfo> notices = visible(root, "evidence_notice");
        Object notice = notices.isEmpty() ? JSONObject.NULL : notices.get(0).getText().toString();
        LinkedHashSet<String> titles = new LinkedHashSet<>();
        for (int screen = 0; screen < 5; screen++) {
            for (AccessibilityNodeInfo n : visible(root, "result_title")) titles.add(n.getText().toString());
            if (titles.size() >= 3) break;
            if (!page.scrollForward()) break;
        }
        assertEquals("Expected three distinct results for " + query.getString("id"), 3, titles.size());
        return new JSONObject().put("id", query.getString("id")).put("titles", new JSONArray(titles))
                .put("evidence_notice", notice)
                .put("tap_to_first_visible_title_ms", durationMs);
    }

    private String openCard(String title) throws Exception {
        UiObject result = new UiObject(new UiSelector().packageName(APP).resourceId(PREFIX + "result_title").text(title));
        if (!result.exists()) page.scrollIntoView(result);
        result.click();
        Control detail = new Control("field_title");
        assertTrue("Card detail did not open", detail.waitForExists(3000));
        assertEquals(title, detail.getText());
        assertTrue("Card body empty", !new Control("field_body").getText().isEmpty());
        getUiDevice().pressBack();
        assertTrue("Results did not return", result.waitForExists(3000));
        return title;
    }

    private String openReviewedSource() throws Exception {
        scrollToForm();
        new Control("example").click();
        Control answer = new Control("answer");
        assertEquals("Answer", answer.getText());
        answer.click();
        Control toggle = new Control("toggle_sources");
        if (!toggle.exists()) page.scrollIntoView(toggle);
        toggle.click();
        Control title = new Control("source_title");
        if (!title.exists()) page.scrollIntoView(title);
        assertEquals("Build A Kit", title.getText());
        return title.getText();
    }

    public void testSearch() throws Exception {
        Configurator.getInstance().setWaitForIdleTimeout(0).setWaitForSelectorTimeout(0)
                .setActionAcknowledgmentTimeout(0);
        JSONArray cases = new JSONArray(new String(Files.readAllBytes(
                Paths.get(getParams().getString("input"))), StandardCharsets.UTF_8));
        Control welcome = new Control("open_ask");
        boolean fresh = welcome.waitForExists(1500);
        if (fresh) welcome.click();
        assertTrue("Ask did not open", new Control("question").waitForExists(TIMEOUT_MS));
        JSONArray samples = new JSONArray();
        String opened = null;
        for (int i = 0; i < cases.length(); i++) {
            JSONObject query = cases.getJSONObject(i);
            try {
                JSONObject sample = search(query);
                samples.put(sample);
                if (i == 0) opened = openCard(sample.getJSONArray("titles").getString(0));
                if ((i + 1) % 25 == 0) android.util.Log.i("PosaSemanticProbe", "Read " + (i + 1) + " rankings");
            } catch (AssertionError | Exception failure) {
                throw new AssertionError(query.getString("id") + ": " + failure.getMessage(), failure);
            }
        }
        String demo = "Where should I pitch camp tonight?";
        JSONObject walkthrough = search(new JSONObject().put("id", "campsite").put("query", demo));
        walkthrough.put("query", demo).put("opened_title", openCard(walkthrough.getJSONArray("titles").getString(0)));
        JSONObject evidence = new JSONObject().put("opened_welcome", fresh).put("opened_card", opened)
                .put("walkthrough", walkthrough)
                .put("reviewed_source", openReviewedSource()).put("samples", samples);
        Files.write(Paths.get(getParams().getString("evidence")), evidence.toString().getBytes(StandardCharsets.UTF_8));
    }
}

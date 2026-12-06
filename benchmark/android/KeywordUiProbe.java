package posa.benchmark;

import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import com.android.uiautomator.core.Configurator;
import com.android.uiautomator.core.UiDevice;
import com.android.uiautomator.core.UiObject;
import com.android.uiautomator.core.UiSelector;
import com.android.uiautomator.core.UiScrollable;
import com.android.uiautomator.testrunner.UiAutomatorTestCase;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.json.JSONArray;
import org.json.JSONObject;

/** Observe the installed POSA activity through Android's shell UI Automator. */
@SuppressWarnings("deprecation")
public class KeywordUiProbe extends UiAutomatorTestCase {
    private static final String APP = "ai.unplugged.posa.debug";
    private static final String ACTIVITY = APP + "/ai.unplugged.posa.MainActivity";
    private static final String EMPTY = "No matching cards. Try another keyword.";

    private static class Target extends UiObject {
        Target(String resource, String text) {
            super(text == null ? selector(resource) : selector(resource).text(text));
        }

        private static UiSelector selector(String resource) {
            return new UiSelector().packageName(APP).resourceId(APP + ":id/" + resource);
        }

        boolean visible() {
            AccessibilityNodeInfo node = findAccessibilityNodeInfo(0);
            return node != null && node.isVisibleToUser();
        }

        AccessibilityNodeInfo root() {
            AccessibilityNodeInfo node = findAccessibilityNodeInfo(0);
            if (node == null) throw new AssertionError("POSA window unavailable");
            AccessibilityNodeInfo parent;
            while ((parent = node.getParent()) != null) node = parent;
            return node;
        }

        void waitVisible() {
            long deadline = SystemClock.uptimeMillis() + 8000;
            while (!visible()) {
                if (SystemClock.uptimeMillis() >= deadline) {
                    throw new AssertionError("Expected POSA control did not appear: " + getSelector());
                }
                SystemClock.sleep(5);
            }
        }

        void replaceText(String text) {
            AccessibilityNodeInfo node = findAccessibilityNodeInfo(0);
            Bundle b = new Bundle();
            b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            if (node == null || !node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) {
                throw new AssertionError("POSA query text could not be set");
            }
        }
    }

    private static void shell(String... command) throws Exception {
        Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
        try (java.io.InputStream input = p.getInputStream()) {
            byte[] b = new byte[1024];
            while (input.read(b) != -1) { /* Do not record device shell output. */ }
        }
        if (p.waitFor() != 0) throw new AssertionError("Could not perform POSA activity action.");
    }

    private static double elapsed(long start, long end) {
        return (end - start) / 1_000_000.0;
    }

    private static void tap(UiDevice device, Rect r) {
        // One stationary gesture step injects touch down/up without a scripted hold.
        if (!device.swipe(r.centerX(), r.centerY(), r.centerX(), r.centerY(), 1))
            throw new AssertionError("Could not inject Search button tap");
    }

    // Retain POSA's window root before input. Querying the Android accessibility nodes directly
    // avoids the legacy UiObject selector's implicit wait for global accessibility idle.
    private static AccessibilityNodeInfo node(AccessibilityNodeInfo root, String id, String text) {
        root.refresh();
        for (AccessibilityNodeInfo item : root.findAccessibilityNodeInfosByViewId(APP + ":id/" + id)) {
            if (item.refresh() && item.isVisibleToUser() && (text == null || text.contentEquals(
                    item.getText() == null ? "" : item.getText()))) return item;
        }
        return null;
    }

    private static AccessibilityNodeInfo await(AccessibilityNodeInfo root, String id, String text) {
        long deadline = SystemClock.uptimeMillis() + 8000;
        do {
            AccessibilityNodeInfo found = node(root, id, text);
            if (found != null) return found;
            SystemClock.sleep(5);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Expected POSA " + id + " did not become visible");
    }

    private JSONObject submit(JSONObject query, String phase, long launchStart) throws Exception {
        Target field = new Target("question", null);
        if (!field.visible()) {
            new UiScrollable(new UiSelector().packageName(APP).scrollable(true)).scrollToBeginning(4);
        }
        field.waitVisible();
        AccessibilityNodeInfo root = field.root();
        AccessibilityNodeInfo editor = await(root, "question", null);
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query.getString("query"));
        if (!editor.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) throw new AssertionError("Text update failed");
        await(root, "question", query.getString("query"));
        long deadline = SystemClock.uptimeMillis() + 3000;
        while (node(root, "status", null) != null) {
            if (SystemClock.uptimeMillis() >= deadline) throw new AssertionError("Stale result");
            SystemClock.sleep(5);
        }
        boolean walkthrough = query.has("title");
        Rect bounds = new Rect();
        await(root, "answer", "Search").getBoundsInScreen(bounds);
        if (bounds.isEmpty()) throw new AssertionError("Search button has no visible bounds");
        long start = SystemClock.elapsedRealtimeNanos();
        tap(getUiDevice(), bounds);
        long dispatched = SystemClock.elapsedRealtimeNanos();
        await(root, walkthrough ? "result_title" : "status", walkthrough ? query.getString("title") : EMPTY);
        long end = SystemClock.elapsedRealtimeNanos();
        if (walkthrough) await(root, "status", "129 matching cards");
        return new JSONObject().put("query_id", query.getString("id")).put("phase", phase)
                .put("elapsed_ms", elapsed(launchStart == 0 ? start : launchStart, end))
                .put("submit_to_detection_ms", elapsed(start, end))
                .put("gesture_dispatch_ms", elapsed(start, dispatched));
    }

    public void testSearch() throws Exception {
        Configurator.getInstance().setWaitForIdleTimeout(0).setWaitForSelectorTimeout(0)
                .setActionAcknowledgmentTimeout(0);
        JSONObject plan = new JSONObject(new String(Files.readAllBytes(Paths.get(getParams().getString("input"))),
                StandardCharsets.UTF_8));
        JSONArray cases = plan.getJSONArray("cases");
        JSONArray samples = new JSONArray();
        boolean openedWelcome = false;
        for (int i = 0; i < plan.getInt("colds"); i++) {
            shell("am", "force-stop", "--user", "current", APP);
            long start = SystemClock.elapsedRealtimeNanos();
            shell("am", "start", "--user", "current", "-n", ACTIVITY);
            Target field = new Target("question", null);
            Target welcome = new Target("open_ask", null);
            long deadline = SystemClock.uptimeMillis() + 8000;
            while (!field.visible()) {
                if (SystemClock.uptimeMillis() > deadline) throw new AssertionError("Ask screen unavailable");
                if (welcome.visible()) {
                    welcome.click();
                    openedWelcome = true;
                }
                SystemClock.sleep(5);
            }
            samples.put(submit(cases.getJSONObject(i % cases.length()), "cold", start));
        }
        for (int i = 0; i < plan.getInt("warms"); i++) {
            // Start with the other case so replacing the text always clears prior results.
            samples.put(submit(cases.getJSONObject((i + plan.getInt("colds")) % cases.length()), "warm", 0));
        }
        JSONArray demo = new JSONArray();
        for (int i = 0; i < plan.getInt("warmWalkthroughs"); i++) {
            if (i > 0) {
                new UiScrollable(new UiSelector().packageName(APP).scrollable(true)).scrollToBeginning(4);
                Target field = new Target("question", null);
                field.waitVisible();
                field.replaceText("");
            }
            demo.put(submit(plan.getJSONObject("walkthrough"), "warm", 0));
        }
        JSONObject result = new JSONObject().put("samples", samples).put("walkthrough", demo)
                .put("opened_welcome", openedWelcome);
        Files.write(Paths.get(getParams().getString("evidencePath")), result.toString().getBytes(StandardCharsets.UTF_8));
    }
}

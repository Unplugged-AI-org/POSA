import android.os.Build;
import android.os.SystemClock;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.zip.ZipFile;
import org.json.JSONArray;
import org.json.JSONObject;

/** Invoke the released app's retrieval classes in Android Runtime's shell process. */
public final class KeywordProbe {
    private static final String ASSET = "assets/cards/field-guide.json";

    private static String readCatalog(String apk) throws Exception {
        try (ZipFile zip = new ZipFile(apk);
             InputStream input = zip.getInputStream(zip.getEntry(ASSET));
             ByteArrayOutputStream result = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) result.write(buffer, 0, count);
            return result.toString("UTF-8");
        }
    }

    public static void main(String[] args) throws Exception {
        Class<?> type = Class.forName("ai.unplugged.posa.FieldGuide");
        Object companion = type.getField("Companion").get(null);
        Method fromJson = companion.getClass().getMethod("fromJson", String.class);
        Object guide = fromJson.invoke(companion, readCatalog(args[0]));
        Method search = type.getMethod("search", String.class);
        Method getId = Class.forName("ai.unplugged.posa.FieldCard").getMethod("getId");
        String json = new String(Files.readAllBytes(Paths.get(args[1])), StandardCharsets.UTF_8);
        JSONArray inputs = new JSONArray(json);
        JSONArray rows = new JSONArray();
        for (int i = 0; i < inputs.length(); i++) {
            JSONObject query = inputs.getJSONObject(i);
            String text = query.getString("query");
            long start = SystemClock.elapsedRealtimeNanos();
            List<?> matches = (List<?>) search.invoke(guide, text);
            long elapsed = SystemClock.elapsedRealtimeNanos() - start;
            JSONArray ids = new JSONArray();
            for (int rank = 0; rank < Math.min(3, matches.size()); rank++) {
                ids.put(getId.invoke(matches.get(rank)));
            }
            rows.put(new JSONObject().put("id", query.getString("id"))
                    .put("ranked_card_ids", ids).put("total_matches", matches.size())
                    .put("elapsed_ms", elapsed / 1_000_000.0));
        }
        JSONObject output = new JSONObject().put("rows", rows).put("model", Build.MODEL)
                .put("manufacturer", Build.MANUFACTURER).put("android_release", Build.VERSION.RELEASE)
                .put("api_level", Build.VERSION.SDK_INT).put("arch", Build.SUPPORTED_ABIS[0])
                .put("processor", "unknown".equalsIgnoreCase(Build.SOC_MODEL) ? Build.HARDWARE : Build.SOC_MODEL);
        // The OS reports a high-water mark for the entire process including catalog setup.
        try {
            for (String line : Files.readAllLines(Paths.get("/proc/self/status"))) {
                if (line.startsWith("VmHWM:")) {
                    output.put("process_high_water_bytes", Long.parseLong(line.trim().split("\\s+")[1]) * 1024L);
                }
            }
        } catch (IOException | SecurityException unavailable) {
            // An OEM may withhold /proc data. The ranking and timing results remain valid.
        }
        System.out.println(output.toString());
    }
}

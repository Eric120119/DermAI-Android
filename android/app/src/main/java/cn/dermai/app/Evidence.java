package cn.dermai.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

/** A consent-gated, live lookup. Call on a background thread. No patient text or image is accepted. */
public final class Evidence {
    private Evidence() {}

    private static final String CORNELL = "https://www.vet.cornell.edu/";
    private static final String CAT = "departments-centers-and-institutes/cornell-feline-health-center/health-information/feline-health-topics/";
    private static final String DOG = "departments-centers-and-institutes/riney-canine-health-center/";
    private static final String NCBI = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/";
    private static final String PUBMED = "https://pubmed.ncbi.nlm.nih.gov/";
    private static final int MAX_BYTES = 512 * 1024;
    private static final long BUDGET = TimeUnit.MILLISECONDS.toNanos(8900);
    private static long nextNcbiNanos;
    private static final String[][] TERMS = {
        {"ring", "dermatophytosis", "ringworm"},
        {"ear", "otitis", "ear mites"},
        {"lump", "cutaneous tumors", "cutaneous masses", "skin tumors"},
        {"wound", "skin wounds", "bite wounds", "wound management"},
        {"paw", "pododermatitis", "acral lick dermatitis"},
        {"wet", "pyoderma", "pyotraumatic dermatitis"},
        {"parasite", "fleas", "scabies", "mange", "demodicosis"},
        {"loss", "alopecia", "dermatophytosis"},
        {"flakes", "seborrhea", "scaling disorders", "dermatophytosis"},
        {"itch", "pruritus", "dermatitis"},
        {"red", "dermatitis", "pyoderma"}
    };

    public static JSONArray search(String species, String[] tags) throws Exception {
        JSONArray out = new JSONArray();
        if (tags == null || tags.length == 0 || tags.length > 32) return out;
        // Whitelist match only. No inserted user fields, user-supplied URLs or custom keywords.
        List<String> topics = new ArrayList<>();
        List<String> words = new ArrayList<>();
        for (String[] row : TERMS) {
            for (String value : tags) {
                if (!row[0].equals(value)) continue;
                topics.add(row[0]);
                if (topics.size() <= 3) {
                    for (int i = 1; i < row.length; i++) if (!words.contains(row[i])) words.add(row[i]);
                }
                break;
            }
        }
        if (words.isEmpty()) return out;
        final String animal = "cat".equals(species) ? "cat" : "dog".equals(species) ? "dog" : "unknown";
        final long deadline = System.nanoTime() + BUDGET;
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // In addition to socket timeouts, cap elapsed time including DNS, TLS, parsing and queues.
            Future<List<JSONObject>> cornell = pool.submit(() -> article(animal, topics, deadline));
            Future<List<JSONObject>> pubmed = pool.submit(() -> papers(animal, words, deadline));
            boolean issue = false;
            for (Future<List<JSONObject>> result : java.util.Arrays.asList(cornell, pubmed)) {
                try {
                    List<JSONObject> items = result.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                    for (JSONObject item : items) if (out.length() < 4) out.put(item);
                } catch (ExecutionException | TimeoutException e) {
                    issue = true;
                }
            }
            if (out.length() == 0 && issue) throw unavailable();
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    private static IOException unavailable() {
        return new IOException("暂时无法核实在线资料，请稍后重试。");
    }

    private static int remaining(long deadline) throws IOException {
        long ms = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
        if (ms < 1 || Thread.currentThread().isInterrupted()) throw unavailable();
        return (int) Math.min(ms, 5000L);
    }

    private static String request(String address, boolean html, long deadline) throws Exception {
        if (!(html ? address.startsWith(CORNELL) : address.startsWith(NCBI))) throw unavailable();
        HttpsURLConnection c = (HttpsURLConnection) new URL(address).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(remaining(deadline));
            c.setReadTimeout(remaining(deadline));
            c.setRequestProperty("User-Agent", "DermAI-PetSkin/1.0");
            c.setRequestProperty("Accept", html ? "text/html" : "application/json");
            c.setRequestProperty("Accept-Encoding", "identity");
            if (c.getResponseCode() != 200 || c.getContentLengthLong() > MAX_BYTES) throw unavailable();
            String contentType = c.getContentType();
            if (contentType == null || !contentType.toLowerCase(Locale.ROOT)
                    .startsWith(html ? "text/html" : "application/json")) throw unavailable();
            try (InputStream stream = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] block = new byte[8192];
                while (true) {
                    remaining(deadline);
                    int n = stream.read(block);
                    if (n == -1) break;
                    if (out.size() + n > MAX_BYTES) throw unavailable();
                    out.write(block, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    private static JSONObject entry(String title, String url, String source, String snippet) throws Exception {
        return new JSONObject().put("title", title).put("url", url).put("source", source).put("snippet", snippet);
    }

    private static List<JSONObject> article(String animal, List<String> tags, long deadline) throws Exception {
        String path = "hospitals/services/dermatology";
        String title = "Dermatology", marker = "skin test", topic = "犬猫皮肤科检查和就诊前准备";
        if ("cat".equals(animal)) {
            if (tags.contains("ring")) {
                path = CAT + "ringworm-serious-readily-treatable-affliction";
                title = "Ringworm: A Serious but Readily Treatable Affliction";
                marker = "circular areas of hair loss";
                topic = "猫皮肤癣菌病的表现与传播途径";
            } else if (tags.contains("ear") && tags.contains("parasite")) {
                path = CAT + "ear-mites-tiny-critters-can-pose-major-threat";
                title = "Ear Mites: Tiny Critters that can Pose a Major Threat";
                marker = "ear canal";
                topic = "猫耳螨相关表现与耳道检查";
            } else {
                path = CAT + "feline-skin-diseases";
                title = "Feline Skin Diseases";
                marker = "scratching";
                topic = "猫皮肤病、瘙痒和脱毛的检查";
            }
        } else if ("dog".equals(animal)) {
            if (tags.contains("ear")) {
                path = DOG + "canine-health-information/itchy-ear-problems";
                title = "Itchy ear problems";
                marker = "ear redness";
                topic = "犬耳部瘙痒、红肿及常见原因";
            } else if (tags.contains("wet")) {
                path = DOG + "canine-health-topics/hot-spots";
                title = "Hot spots";
                marker = "moist dermatitis";
                topic = "犬湿性皮炎和皮肤渗出";
            } else if (!tags.contains("lump") && !tags.contains("wound") && !tags.contains("ring")
                    && (tags.contains("itch") || tags.contains("paw") || tags.contains("red"))) {
                path = DOG + "canine-health-topics/atopic-dermatitis-atopy";
                title = "Atopic dermatitis (atopy)";
                marker = "itchiness";
                topic = "犬特应性皮炎与瘙痒表现";
            }
        }
        String url = CORNELL + path;
        String html = request(url, true, deadline);
        // Do not expose raw markup, redirect targets or unverified page titles to the app.
        int body = html.indexOf("<body");
        if (!html.contains("<title>" + title + " | Cornell University College of Veterinary Medicine</title>")
                || body < 0 || !html.substring(body).toLowerCase(Locale.ROOT).contains(marker)) throw unavailable();
        return Collections.singletonList(entry(title, url, "康奈尔大学兽医学院", topic + " · 英文科普"));
    }

    // Per-process pacing for public NCBI calls without a key.
    private static synchronized long reserve(long deadline) throws IOException {
        long now = System.nanoTime();
        long wait = nextNcbiNanos == 0 ? 0 : Math.max(0, nextNcbiNanos - now);
        if (wait > TimeUnit.MILLISECONDS.toNanos(1500) || wait >= deadline - now) throw unavailable();
        nextNcbiNanos = now + wait + TimeUnit.MILLISECONDS.toNanos(420);
        return wait;
    }

    private static JSONObject ncbi(String action, String params, long deadline) throws Exception {
        TimeUnit.NANOSECONDS.sleep(reserve(deadline));
        String url = NCBI + action + ".fcgi?db=pubmed&tool=DermAI_PetSkin&retmode=json&" + params;
        return new JSONObject(request(url, false, deadline));
    }

    private static String anyTitle(List<String> terms) {
        StringBuilder out = new StringBuilder("(");
        for (String t : terms) {
            if (out.length() > 1) out.append(" OR ");
            out.append(t).append("[ti]");
        }
        return out.append(')').toString();
    }

    private static String clean(String value) {
        return value.replaceAll("<[^>]{0,160}>", " ").replaceAll("[\\p{Cc}\\p{Cf}<>]+", " ")
                .replaceAll("\\s+", " ").trim();
    }

    private static List<JSONObject> papers(String animal, List<String> words, long deadline) throws Exception {
        List<String> animals = new ArrayList<>();
        if (!"dog".equals(animal)) Collections.addAll(animals, "cat", "cats", "feline");
        if (!"cat".equals(animal)) Collections.addAll(animals, "dog", "dogs", "canine");
        String term = anyTitle(animals) + " AND " + anyTitle(words)
            + " AND (review[pt] OR guideline[pt]) AND 2015:3000[dp]"
            + " NOT (retracted publication[pt] OR retraction of publication[pt])";
        JSONObject search = ncbi("esearch", "retmax=7&sort=relevance&term=" + URLEncoder.encode(term, "UTF-8"), deadline);
        JSONArray ids = search.getJSONObject("esearchresult").getJSONArray("idlist");
        if (ids.length() > 7) throw unavailable();
        List<String> allowed = new ArrayList<>();
        for (int i = 0; i < ids.length(); i++) {
            String n = ids.optString(i);
            if (n.matches("[1-9][0-9]{0,9}") && !allowed.contains(n)) allowed.add(n);
        }
        if (allowed.isEmpty()) return Collections.emptyList();
        JSONObject data = ncbi("esummary", "id=" + String.join(",", allowed), deadline).getJSONObject("result");
        Pattern species = Pattern.compile("\\b(" + String.join("|", animals) + ")\\b", Pattern.CASE_INSENSITIVE);
        Pattern topic = Pattern.compile("\\b(" + String.join("|", words) + ")\\b", Pattern.CASE_INSENSITIVE);
        List<JSONObject> results = new ArrayList<>();
        for (String pmid : allowed) {
            JSONObject item = data.optJSONObject(pmid);
            if (item == null || !pmid.equals(item.optString("uid"))) continue;
            String raw = item.optString("title", "");
            if (raw.length() > 500) continue;
            String title = clean(raw);
            if (title.length() < 6 || !species.matcher(title).find() || !topic.matcher(title).find()
                    || title.matches("(?i).*(?:retract|withdrawn|\\bin humans?\\b).*")) continue;
            JSONArray types = item.optJSONArray("pubtype");
            if (types == null || types.length() > 32) continue;
            boolean guideline = false, review = false, excluded = false;
            for (int i = 0; i < types.length(); i++) {
                String type = types.optString(i).toLowerCase(Locale.ROOT);
                guideline |= type.contains("guideline");
                review |= type.contains("review");
                excluded |= type.contains("retract") || type.contains("withdrawn");
            }
            if (excluded || !guideline && !review) continue;
            String date = item.optString("pubdate", "");
            if (!date.matches("(?:201[5-9]|20[2-9][0-9]).*")) continue;
            String label = "cat".equals(animal) ? "猫" : "dog".equals(animal) ? "犬" : "犬猫";
            String context = label + "皮肤相关" + (guideline ? "指南" : "综述") + " · " + date.substring(0, 4) + " 年";
            results.add(entry(title, PUBMED + pmid + "/", "PubMed", context));
            if (results.size() == 3) break;
        }
        return results;
    }
}

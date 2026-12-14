import com.sun.net.httpserver.*;
import java.io.IOException;
import java.net.*;
import java.net.http.*;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;
import javax.tools.*;

public class Main {
    record Issue(int line, String category, String message, String explain) {}

    static final Path DB = Path.of("data", "events.tsv");
    static final Map<String, String[]> TIPS = new LinkedHashMap<>();
    static {
        TIPS.put("Missing symbol", new String[]{"The language expected a symbol such as ; ) } or : here. Check the end of the line reported and the line above it.", "Write a function that prints 1 to 5 with a loop. Close every bracket and end every statement the way your language needs."});
        TIPS.put("Undefined name", new String[]{"You used a variable, method or class Java cannot find. Check spelling, capital letters, scope and imports.", "Declare int count = 3 and print it. Then move the declaration inside an if block and see why the print fails."});
        TIPS.put("Type mismatch", new String[]{"You put a value of one type where another type is needed, for example a String into an int.", "Convert the text 42 to a number, add 8 and print the result."});
        TIPS.put("Missing return", new String[]{"A method with a return type must return a value on every possible path.", "Write a function sign(n) that returns -1, 0 or 1 using if, else if and else."});
        TIPS.put("String comparison", new String[]{"== compares object references, not text. Use a.equals(b) to compare Strings.", "Create two Strings with new String(\"hi\") and compare them with == and then equals. Note the difference."});
        TIPS.put("Empty catch", new String[]{"An empty catch block hides the error. At least print the exception message.", "Parse abc with Integer.parseInt inside try/catch and print a helpful message."});
        TIPS.put("Indentation", new String[]{"Python uses spaces at the start of a line to group code. Lines in the same block need the same indentation.", "Write a function with an if/else inside it, indent every block by 4 spaces, then break one line on purpose and read the error."});
        TIPS.put("Assignment in condition", new String[]{"A single = assigns a value. To compare use ==. You wrote an assignment inside a condition.", "Write if (x == 5) with a printed message, then change it to x = 5 and see the compiler warning."});
        TIPS.put("Other", new String[]{"Read the compiler message slowly: it names the line and the problem.", "Take a working program, break one thing on purpose, and explain the error in your own words."});
    }

    static String category(String c) {
        if (c.contains("cant.resolve") || c.contains("cant.find")) return "Undefined name";
        if (c.contains("prob.found.req") || c.contains("incompatible")) return "Type mismatch";
        if (c.contains("missing.ret")) return "Missing return";
        if (c.contains("expected") || c.contains("illegal.start") || c.contains("premature.eof") || c.contains("not.stmt") || c.contains("unclosed")) return "Missing symbol";
        return "Other";
    }

    static List<Issue> analyzeJava(String code) throws Exception {
        List<Issue> out = new ArrayList<>();
        Matcher m = Pattern.compile("class\\s+(\\w+)").matcher(code);
        String name = m.find() ? m.group(1) : "Snippet";
        Path dir = Files.createTempDirectory("bugdna");
        Path file = dir.resolve(name + ".java");
        Files.writeString(file, code);
        JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> dc = new DiagnosticCollector<>();
        try (var fm = jc.getStandardFileManager(dc, null, null)) {
            jc.getTask(null, fm, dc, List.of("-proc:none", "-d", dir.toString()), null, fm.getJavaFileObjects(file)).call();
        }
        for (var d : dc.getDiagnostics()) {
            if (d.getKind() != Diagnostic.Kind.ERROR) continue;
            String cat = category(d.getCode());
            out.add(new Issue((int) d.getLineNumber(), cat, d.getMessage(Locale.ENGLISH).split("\n")[0], TIPS.get(cat)[0]));
        }
        String[] lines = code.split("\n");
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].matches(".*(==\\s*\"|\"\\s*==).*")) out.add(new Issue(i + 1, "String comparison", "Strings compared with ==", TIPS.get("String comparison")[0]));
            if (lines[i].matches(".*catch\\s*\\(.*\\)\\s*\\{\\s*\\}.*")) out.add(new Issue(i + 1, "Empty catch", "Empty catch block", TIPS.get("Empty catch")[0]));
        }
        return out;
    }


    static String exec(Path dir, String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes());
        if (!p.waitFor(10, TimeUnit.SECONDS)) p.destroyForcibly();
        return out;
    }

    static List<Issue> analyzeC(String code) throws Exception {
        List<Issue> out = new ArrayList<>();
        Path dir = Files.createTempDirectory("bugdna");
        Files.writeString(dir.resolve("main.c"), code);
        Matcher m = Pattern.compile("(?m)^main\\.c:(\\d+):\\d+: (error|warning): (.*)$").matcher(exec(dir, "gcc", "-fsyntax-only", "-Wall", "-Wno-unused", "main.c"));
        while (m.find()) {
            String msg = m.group(3), cat;
            if (msg.contains("undeclared") || msg.contains("implicit declaration")) cat = "Undefined name";
            else if (msg.contains("incompatible") || msg.contains("makes pointer") || msg.contains("makes integer")) cat = "Type mismatch";
            else if (msg.contains("control reaches end")) cat = "Missing return";
            else if (msg.contains("parentheses around assignment")) cat = "Assignment in condition";
            else if (msg.contains("expected") || msg.contains("unterminated") || msg.contains("before")) cat = "Missing symbol";
            else if (m.group(2).equals("warning")) continue;
            else cat = "Other";
            out.add(new Issue(Integer.parseInt(m.group(1)), cat, msg, TIPS.get(cat)[0]));
        }
        return out;
    }

    static List<Issue> analyzePython(String code) throws Exception {
        List<Issue> out = new ArrayList<>();
        Path dir = Files.createTempDirectory("bugdna");
        Files.writeString(dir.resolve("main.py"), code);
        String r = exec(dir, "python3", "-m", "py_compile", "main.py");
        Matcher m = Pattern.compile("line (\\d+)").matcher(r);
        if (r.contains("Error")) {
            String[] ls = r.trim().split("\n");
            String last = ls[ls.length - 1];
            String cat = last.contains("Indentation") || last.contains("TabError") || last.contains("indent") ? "Indentation" : "Missing symbol";
            int ln = 1; while (m.find()) ln = Integer.parseInt(m.group(1));
            out.add(new Issue(ln, cat, last, TIPS.get(cat)[0]));
            return out;
        }
        for (String l : exec(dir, "python3", Path.of("tools/pycheck.py").toAbsolutePath().toString(), "main.py").split("\n")) {
            String[] p = l.split("\\|");
            if (p.length == 2) out.add(new Issue(Integer.parseInt(p[0].trim()), "Undefined name", "name '" + p[1].trim() + "' is not defined", TIPS.get("Undefined name")[0]));
        }
        return out;
    }

    static List<Issue> analyze(String code, String lang) throws Exception {
        return switch (lang) { case "python" -> analyzePython(code); case "c" -> analyzeC(code); default -> analyzeJava(code); };
    }

    // Optional: richer explanation from an AI model when ANTHROPIC_API_KEY is set
    static String ai(String code, String err) {
        String key = System.getenv("ANTHROPIC_API_KEY");
        if (key == null || key.isBlank()) return null;
        try {
            String prompt = "Explain this programming error to a beginner in 2 short sentences and show the fix.\nError: " + err + "\nCode:\n" + code;
            String body = "{\"model\":\"" + System.getenv().getOrDefault("AI_MODEL", "claude-haiku-5-5") + "\",\"max_tokens\":300,\"messages\":[{\"role\":\"user\",\"content\":" + q(prompt) + "}]}";
            var req = HttpRequest.newBuilder(URI.create("https://api.anthropic.com/v1/messages"))
                .header("x-api-key", key).header("anthropic-version", "2023-06-01").header("content-type", "application/json")
                .POST(BodyPublishers.ofString(body)).build();
            String r = HttpClient.newHttpClient().send(req, BodyHandlers.ofString()).body();
            Matcher m = Pattern.compile("\"text\":\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(r);
            return m.find() ? m.group(1).replace("\\n", "\n").replace("\\\"", "\"") : null;
        } catch (Exception e) { return null; }
    }

    static String q(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "").replace("\t", "  ") + "\"";
    }

    static synchronized void log(String user, List<String> cats) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (String c : cats) sb.append(user).append('\t').append(LocalDate.now()).append('\t').append(c).append('\n');
        Files.writeString(DB, sb.toString(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    static synchronized String profile(String user) throws IOException {
        Map<String, Integer> counts = new TreeMap<>();
        Map<String, int[]> days = new TreeMap<>();
        if (Files.exists(DB)) for (String l : Files.readAllLines(DB)) {
            String[] p = l.split("\t");
            if (p.length != 3 || !p[0].equals(user)) continue;
            boolean clean = p[2].equals("Clean");
            if (!clean) counts.merge(p[2], 1, Integer::sum);
            days.computeIfAbsent(p[1], k -> new int[2])[clean ? 1 : 0]++;
        }
        String top = counts.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        return "{\"counts\":{" + String.join(",", counts.entrySet().stream().map(e -> q(e.getKey()) + ":" + e.getValue()).toList())
            + "},\"days\":[" + String.join(",", days.entrySet().stream().map(e -> "{\"day\":" + q(e.getKey()) + ",\"mistakes\":" + e.getValue()[0] + ",\"clean\":" + e.getValue()[1] + "}").toList())
            + "],\"top\":" + (top == null ? "null" : q(top)) + ",\"exercise\":" + (top == null ? "null" : q(TIPS.get(top)[1])) + "}";
    }

    static void send(HttpExchange ex, int code, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        ex.sendResponseHeaders(code, b.length);
        try (var o = ex.getResponseBody()) { o.write(b); }
    }

    static String user(HttpExchange ex) {
        String u = ex.getRequestHeaders().getFirst("X-User");
        String qs = ex.getRequestURI().getQuery();
        if (u == null && qs != null && qs.startsWith("user=")) u = qs.substring(5);
        return (u == null ? "guest" : u).replaceAll("[^\\w-]", "");
    }

    public static void main(String[] args) throws Exception {
        Files.createDirectories(DB.getParent());
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        HttpServer s = HttpServer.create(new InetSocketAddress(port), 0);
        s.createContext("/", ex -> send(ex, 200, "text/html", Files.readString(Path.of("public/index.html"))));
        s.createContext("/api/analyze", ex -> {
            try {
                String code = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String lang = Optional.ofNullable(ex.getRequestHeaders().getFirst("X-Lang")).orElse("java");
                List<Issue> is = analyze(code, lang);
                StringBuilder sb = new StringBuilder("{\"issues\":[");
                for (int i = 0; i < is.size(); i++) {
                    Issue x = is.get(i);
                    String why = x.explain();
                    if (i == 0) { String g = ai(code, x.message()); if (g != null) why = g; }
                    sb.append(i > 0 ? "," : "").append("{\"line\":").append(x.line()).append(",\"category\":").append(q(x.category()))
                      .append(",\"message\":").append(q(x.message())).append(",\"explain\":").append(q(why)).append("}");
                }
                log(user(ex), is.isEmpty() ? List.of("Clean") : is.stream().map(Issue::category).toList());
                send(ex, 200, "application/json", sb.append("]}").toString());
            } catch (Exception e) { send(ex, 500, "application/json", "{\"error\":" + q(String.valueOf(e)) + "}"); }
        });
        s.createContext("/api/profile", ex -> send(ex, 200, "application/json", profile(user(ex))));
        s.start();
        System.out.println("BugDNA running on http://localhost:" + port);
    }
}

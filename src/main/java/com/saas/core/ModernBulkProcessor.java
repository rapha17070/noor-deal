package com.saas.core;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Semaphore;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CalibratedTrendEngine — pure trend scanner, no persistence, no GDELT.
 * Compiles with zero dependencies:  javac com/saas/core/ModernBulkProcessor.java
 * Run:                              java com.saas.core.ModernBulkProcessor
 * Debug raw suggestions:            java -Ddebug=true com.saas.core.ModernBulkProcessor
 */
public class ModernBulkProcessor {

    // -------------------- calibration knobs --------------------
    static final int   MAX_IN_FLIGHT              =2;
    static final long   REQUEST_SPACING_MS         = 1200;
    static final int    HARVEST_LETTERS            = 6;    // base + " a".." f" -> ~60-70 signals/sector
    static final int    MIN_SIGNALS_FOR_CONFIDENCE = 30;
    static final double SATURATION_WEIGHT          = 0.5;
    static final double BREAKTHROUGH_THRESHOLD     = 20.0;
    static final boolean DEBUG_DUMP                = Boolean.getBoolean("debug");

    // A diverse selection of modern browser fingerprints to break up tracking signature
    static final String[] USER_AGENTS = {
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/129.0.0.0 Safari/537.36",
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
    };

   static  HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))           
            .build();

    static final Semaphore PERMITS = new Semaphore(MAX_IN_FLIGHT);

    static final ExecutorService IO = Executors.newScheduledThreadPool(MAX_IN_FLIGHT, r -> {
        Thread t = new Thread(r);
        t.setDaemon(true); 
        t.setName("MiniTrend(Thread) Worker");
        return t;
    });

    // Intent = action/research verbs ONLY (never marketplace names).
    static final String[] INTENT_MODIFIERS = {
        // Transactional & Research
        "vs", "alternative to", "review", "where to buy", "best", "shipping", "wholesale",
        "buy online", "buy now", "purchase", "order", "discount","buy",
        "köpa", "test", "bästa", "kaufen", "preis", "testbericht", "arvostelu", "kjøpe", "billigst",
        "acheter", "ou acheter", "comparatif", "avis", "comprar", "compra online", "mejor", "opiniones",
        "comprare", "migliore", "recensioni", "kopen", "koop", "goedkoopste", "beste", "vergelijking",
        "bäst i test", "billigast", "halvin", "testi",
        // FEATURE-BASED INTENT (Crucial for E-commerce)
        "wireless", "mechanical", "bluetooth", "winter ",  "slim", 
        "portable", "fast charging", "Good ", "eco friendly", "sustainable"
    };

    // Overload = marketplaces + price-trap words ONLY (never verbs).
    static final String[] OVERLOAD_FLAGS = {
        "amazon", "walmart", "aliexpress", "temu", "shein", "ebay", "etsy",
        "fyndiq", "cdon", "tradera", "blocket", "kleinanzeigen", "otto", "idealo",
        "cdiscount", "fnac", "darty", "mediamarkt", "saturn",
        "el corte ingles", "pccomponentes", "unieuro", "eprice",
        "bol.com", "coolblue", "amazon.",
        "cheap", "cheapest", "billig", "billigt", "billiga",
        "goedkoop", "halvin", "barato", "baratos", "pas cher", "moins cher"
    };

    // Curated native keywords per market.
    static final Map<String, Map<String, String>> CURATED = Map.ofEntries(
        Map.entry("de", Map.of(
            "rechargeable hand warmer",    "wiederaufladbarer handwärmer",
            "usb heated desk mat",         "usb beheizte schreibtischunterlage",
            "desk humidifier for dry air", "schreibtisch luftbefeuchter",
            "sunrise alarm clock",         "tageslichtwecker",
            "rechargeable heated insoles", "wiederaufladbare beheizbare einlegesohlen")),
        Map.entry("fr", Map.of(
            "rechargeable hand warmer",    "chauffe-main rechargeable",
            "usb heated desk mat",         "sous-main chauffant usb",
            "desk humidifier for dry air", "humidificateur de bureau air sec",
            "sunrise alarm clock",         "réveil simulateur d'aube",
            "rechargeable heated insoles", "semelles chauffantes rechargeables")),
        Map.entry("es", Map.of(
            "rechargeable hand warmer",    "calentador de manos recargable",
            "usb heated desk mat",         "alfombrilla de escritorio calefactable usb",
            "desk humidifier for dry air", "humidificador de escritorio",
            "sunrise alarm clock",         "despertador amanecer",
            "rechargeable heated insoles", "plantillas térmicas recargables")),
        Map.entry("it", Map.of(
            "rechargeable hand warmer",    "scaldamani ricaricabile",
            "usb heated desk mat",         "sottomano riscaldato usb",
            "desk humidifier for dry air", "umidificatore da scrivania",
            "sunrise alarm clock",         "sveglia con luce all'alba",
            "rechargeable heated insoles", "solette riscaldate ricaricabili")),
        Map.entry("nl", Map.of(
            "rechargeable hand warmer",    "oplaadbare handwarmer",
            "usb heated desk mat",         "usb verwarmde bureauonderlegger",
            "desk humidifier for dry air", "bureau luchtbevochtiger",
            "sunrise alarm clock",         "lichtwekker",
            "rechargeable heated insoles", "oplaadbare verwarmde inlegzolen")),
        Map.entry("sv", Map.of(
            "rechargeable hand warmer",    "laddningsbar handvärmare",
            "usb heated desk mat",         "usb uppvärmd skrivbordsunderlägg",
            "desk humidifier for dry air", "skrivbords luftfuktare",
            "sunrise alarm clock",         "väckarklocka med soluppgång",
            "rechargeable heated insoles", "laddningsbara uppvärmda innersulor")),
        Map.entry("no", Map.of(
            "rechargeable hand warmer",    "oppladbar håndvarmer",
            "usb heated desk mat",         "usb oppvarmet skrivebordsunderlag",
            "desk humidifier for dry air", "skrivebord luftfukter",
            "sunrise alarm clock",         "soloppgang vekkerklokke",
            "rechargeable heated insoles", "oppladbare oppvarmede innleggssåler")),
        Map.entry("fi", Map.of(
            "rechargeable hand warmer",    "ladattava kädenlämmitin",
            "usb heated desk mat",         "usb lämmitetty pöytäalusta",
            "desk humidifier for dry air", "pöytä ilmankostutin",
            "sunrise alarm clock",         "sarastusvalo herätyskello",
            "rechargeable heated insoles", "ladattavat lämmitettävät pohjalliset")),
        Map.entry("da", Map.of(
            "rechargeable hand warmer",    "genopladelig håndvarmer",
            "usb heated desk mat",         "usb opvarmet skrivebordsunderlag",
            "desk humidifier for dry air", "skrivebord luftfugter",
            "sunrise alarm clock",         "solopgang vækkeur",
            "rechargeable heated insoles", "genopladelige opvarmede indlægssåler")),
        Map.entry("pl", Map.of(
            "rechargeable hand warmer",    "podgrzewacz do rąk ładowalny",
            "usb heated desk mat",         "podkładka na biurko podgrzewana usb",
            "desk humidifier for dry air", "nawilżacz powietrza na biurko",
            "sunrise alarm clock",         "budzik świetlny",
            "rechargeable heated insoles", "podgrzewane wkłady do butów ładowalne"))
    );

    static final Map<String, String> TRANSLATION_CACHE = new ConcurrentHashMap<>();

    static final String[][] MARKETS = {
        {"us", "en", "United States", "us"},
        {"uk", "en", "United Kingdom", "uk"},
        {"ca", "en", "Canada", "ca"},
        {"de", "de", "Germany", "de"},
        {"fr", "fr", "France", "fr"},
        {"es", "es", "Spain", "es"},
        {"it", "it", "Italy", "it"},
        {"nl", "nl", "Netherlands", "nl"},
        {"se", "sv", "Sweden", "sv"},
        {"no", "no", "Norway", "no"},
        {"fi", "fi", "Finland", "fi"},
        {"dk", "da", "Denmark", "da"},
        {"pl", "pl", "Poland", "pl"}
    };

    static final String[] PRODUCTS = {
        "rechargeable hand warmer",
        "usb heated desk mat",
        "desk humidifier for dry air",
        "sunrise alarm clock",
        "rechargeable heated insoles"
    };

    record SectorReport(String marketName, String cc, String product, String query,
                        int signals, int intentHits, int overloadHits, int longTailHits,
                        double velocity, double saturation, double longTailRatio,
                        double noi, String status, List<String> painPoints,
                        List<String> features, List<String> useCases) {}

    public static void main(String[] args) {
        System.out.println("[CALIBRATED ENGINE] scanning " + PRODUCTS.length + " products x "
                + MARKETS.length + " markets...\n");
        if (DEBUG_DUMP) System.out.println("[debug] raw suggestion dump ON\n");

        Map<Integer, Optional<SectorReport>> reports = new ConcurrentHashMap<>();
        List<CompletableFuture<Void>> tasks = new ArrayList<>();

        for (int m = 0; m < MARKETS.length; m++) {
            String[] market = MARKETS[m];
            for (int p = 0; p < PRODUCTS.length; p++) {
                String product = PRODUCTS[p];
                final int slot = m * 100 + p;
                tasks.add(analyzeSector(product, market)
                        .thenAccept(r -> reports.put(slot, r))
                        .exceptionally(ex -> {
                            reports.put(slot, Optional.empty());
                            return null;
                        }));
            }
        }

        CompletableFuture.allOf(tasks.toArray(new CompletableFuture[0])).join();
        IO.shutdown();

        // deterministic output: always in matrix order, no interleaving
        StringBuilder console = new StringBuilder();
        List<SectorReport> activeReports = new ArrayList<>();
        for (int m = 0; m < MARKETS.length; m++) {
            for (int p = 0; p < PRODUCTS.length; p++) {
                Optional<SectorReport> r = reports.getOrDefault(m * 100 + p, Optional.empty());
                if (r.isEmpty()) {
                    continue;
                }
                console.append(render(r.get()));
                activeReports.add(r.get());
            }
        }
        System.out.print(console);
        
        // Save batch snapshots to database
        if (!activeReports.isEmpty()) {
            SectorRepository.saveBatchSnapshots(activeReports);
        }
        
        System.out.println("\n[SYSTEM END] Done.");
    }

    static  CompletableFuture<Optional<SectorReport>> analyzeSector(String product, String[] market) {
        String cc = market[0], hl = market[1], marketName = market[2], locale = market[3];
        String query = nativeQuery(product, locale);
        return harvestSignals(query, hl, cc)
                .thenApply(signals -> Optional.ofNullable(score(product, query, signals, cc, marketName)));
    }

    static String nativeQuery(String product, String locale) {
        if (product == null) return "";
        
        // 1. Check curated dictionary first (supports de, fr, es, it, nl, sv, no, fi, da, pl, us, uk, ca)
        Map<String, String> marketMap = CURATED.get(locale);
        if (marketMap != null) {
            String curated = marketMap.get(product);
            if (curated != null) return curated;
        }
        
        // 2. If it's any English locale (en, us, uk, ca), do not translate via API
        if ("en".equals(locale) || "us".equals(locale) || "uk".equals(locale) || "ca".equals(locale)) {
            return product;
        }
        
        // 3. Otherwise, translate via MyMemory API for non-English locales
        return TRANSLATION_CACHE.computeIfAbsent(locale + "|" + product, k -> {
            try {
                return myMemoryTranslate(product, locale);
            } catch (Exception e) {
                if (DEBUG_DUMP) {
                    System.err.println(" translation failed for '" + product + "' [" + locale +
                            "] — falling back to EN (" + e.getMessage() + ")");
                }
                return product;
            }
        });
    }

    static final Pattern TRANSLATED_TEXT = Pattern.compile(
            "\\\"translatedText\\\"\\s*:\\s*\\\"((?:[^\\\"\\\\]|\\\\.)*)\\\"");

    static String myMemoryTranslate(String text, String targetLang) throws IOException, InterruptedException {
        String url = "https://api.mymemory.translated.net/get?q=" +
                URLEncoder.encode(text, StandardCharsets.UTF_8) + "&langpair=en|" + targetLang;
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10)).GET().build();
        String body = CLIENT.send(req, HttpResponse.BodyHandlers.ofString()).body();
        Matcher mm = TRANSLATED_TEXT.matcher(body);
        if (!mm.find()) throw new IOException("no translatedText in response");
        return unescapeJson(mm.group(1));
    }

    static String unescapeJson(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                switch (n) {
                    case 'n' -> sb.append('\n');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (i + 4 < s.length()) {
                            sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                        }
                    }
                    default -> sb.append(n);
                }
            } else sb.append(c);
        }
        return sb.toString();
    }

   static CompletableFuture<List<String>> harvestSignals(String query, String hl, String gl) {
    List<CompletableFuture<List<String>>> probes = new ArrayList<>();
    
    // 1. Fetch the standard query base
    probes.add(fetchSuggestions(query, hl, gl));
    
    // 2. Inject intent wildcards to scrape complete user phrases natively
    if (gl.equalsIgnoreCase("no")) {
        // Localized Norwegian intent injections
        probes.add(fetchSuggestions("* " + query, hl, gl));                  // Front verbs (e.g., "beste magnetisk powerbank")
        probes.add(fetchSuggestions(query + " til *", hl, gl));              // Device target (e.g., "magnetisk powerbank til iphone")
        probes.add(fetchSuggestions(query + " med *", hl, gl));              // Feature target (e.g., "magnetisk powerbank med stativ")
        probes.add(fetchSuggestions("hvorfor lader ikke " + query, hl, gl)); // Problem target
    } else {
        // Universal English fallback wildcards for US/UK/CA
        probes.add(fetchSuggestions("* " + query, hl, gl));
        probes.add(fetchSuggestions(query + " for *", hl, gl));
        probes.add(fetchSuggestions(query + " with *", hl, gl));
        probes.add(fetchSuggestions("not working*"+query, hl, gl));
        probes.add(fetchSuggestions("why is  my*"+query, hl, gl));
        probes.add(fetchSuggestions("how to fix* " + query, hl, gl));
    }

    return CompletableFuture.allOf(probes.toArray(new CompletableFuture[0]))
            .thenApply(v -> {
                Set<String> deduped = new LinkedHashSet<>();
                for (CompletableFuture<List<String>> f : probes) {
                    List<String> part = f.join();
                    if (part != null) deduped.addAll(part);
                }
                return new ArrayList<>(deduped);
            });
}


    static CompletableFuture<List<String>> fetchSuggestions(String q, String hl, String gl) {
        CompletableFuture<List<String>> result = new CompletableFuture<>();
        
        CompletableFuture.runAsync(() -> {
            int attempts = 0;
            int maxAttempts = 3;
            long currentWait = REQUEST_SPACING_MS;

            while (attempts < maxAttempts) {
                try {
                    PERMITS.acquire();
                    try {
                        // 1. Pick a random User-Agent fingerprint
                        String randomUA = USER_AGENTS[(int)(Math.random() * USER_AGENTS.length)];

                        // 2. Add randomized human jitter (adds/subtracts up to 600ms unpredictably)
                        long jitter = currentWait + (long)(Math.random() * 1200) - 600;
                        Thread.sleep(Math.max(500, jitter)); // protect against negative values

                        // 3. Build the request with clean, organic headers
                        String url = "https://suggestqueries.google.com/complete/search?client=firefox&hl=" +
                                hl + "&gl=" + gl + "&q=" + URLEncoder.encode(q, StandardCharsets.UTF_8);

                        // Dynamic Mapping Layer: Build the exact Accept-Language string natively
                        String acceptLangString;
                        switch (gl.toLowerCase()) {
                            case "se" -> acceptLangString = "sv-SE,sv;q=0.9,en-US;q=0.8,en;q=0.7";
                            case "de" -> acceptLangString = "de-DE,de;q=0.9,en-US;q=0.8,en;q=0.7";
                            case "fr" -> acceptLangString = "fr-FR,fr;q=0.9,en-US;q=0.8,en;q=0.7";
                            case "es" -> acceptLangString = "es-ES,es;q=0.9,en-US;q=0.8,en;q=0.7";
                            case "it" -> acceptLangString = "it-IT,it;q=0.9,en-US;q=0.8,en;q=0.7";
                            case "nl" -> acceptLangString = "nl-NL,nl;q=0.9,en-US;q=0.8,en;q=0.7";
                            case "no" -> acceptLangString = "no-NO,no;q=0.9,en-US;q=0.8,en;q=0.7";
                            case "dk" -> acceptLangString = "da-DK,da;q=0.9,en-US;q=0.8,en;q=0.7";
                            case "fi" -> acceptLangString = "fi-FI,fi;q=0.9,en-US;q=0.8,en;q=0.7";
                            case "pl" -> acceptLangString = "pl-PL,pl;q=0.9,en-US;q=0.8,en;q=0.7";
                            case "uk" -> acceptLangString = "en-GB,en;q=0.9";
                            case "ca" -> acceptLangString = "en-CA,en;q=0.9";
                            default   -> acceptLangString = "en-US,en;q=0.9";
                        }
                                
                        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                                .header("User-Agent", randomUA)
                                .header("Accept", "*/*")
                                .header("Accept-Language", acceptLangString)
                                .timeout(Duration.ofSeconds(10))
                                .GET()
                                .build();

                        HttpResponse<String> resp = CLIENT.send(request, HttpResponse.BodyHandlers.ofString(java.nio.charset.StandardCharsets.UTF_8

                        ));
                        
                        // 4. Handle Rate Limiting / Anti-Bot blocks gracefully
                        if (resp.statusCode() == 403 || resp.statusCode() == 429) {
                            attempts++;
                            currentWait *= 3; // Triple the wait time for this thread (Exponential back-off)
                            System.err.printf("  [WARNING] Hit status %d on %s market. Backing off for %d ms (Attempt %d/%d)%n", 
                                resp.statusCode(), gl, currentWait, attempts, maxAttempts);
                            continue; 
                        }

                        if (resp.statusCode() != 200) {
                            System.err.printf("  [DEBUG] [%s] HTTP %d for \"%s\"%n", gl, resp.statusCode(), q);
                            result.complete(List.of());
                            return;
                        }

                        result.complete(parseAutocompleteJson(resp.body()));
                        return; // Success! Exit loop

                    } finally {
                        PERMITS.release();
                    }
                } catch (Exception e) {
                    System.err.println("  [FETCH ERROR] " + e.getMessage());
                    result.complete(List.of());
                    return;
                }
            }
            // If all retries fail, return empty list to protect engine continuity
            result.complete(List.of());
        }, IO);
        
        return result;
    }

    static List<String> parseAutocompleteJson(String raw) {
        List<String> results = new ArrayList<>();
        if (raw == null || raw.isBlank()) return results;
        String trimmed = raw.trim();
        if (!trimmed.startsWith("[")) {
            System.err.println("  non-JSON response (HTML/CAPTCHA?): " +
                    trimmed.substring(0, Math.min(80, trimmed.length())));
            return results;
        }
        int depth = 0, arraysSeen = 0, blockStart = -1, blockEnd = -1;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c == '[') {
                depth++;
                if (depth == 2) {
                    arraysSeen++;
                    if (arraysSeen == 1) blockStart = i + 1;
                }
            } else if (c == ']') {
                if (depth == 2 && arraysSeen == 1 && blockEnd == -1) blockEnd = i;
                depth--;
            }
        }
        if (blockStart == -1 || blockEnd == -1 || blockStart >= blockEnd) return results;

        String block = trimmed.substring(blockStart, blockEnd);
        List<String> rawItems = new ArrayList<>();
        int itemDepth = 0;
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < block.length(); i++) {
            char c = block.charAt(i);
            if (c == '"' && (i == 0 || block.charAt(i - 1) != '\\')) {
                inQuotes = !inQuotes;
                cur.append(c);
                continue;
            }
            if (!inQuotes) {
                if (c == '[') itemDepth++;
                if (c == ']') itemDepth--;
                if (c == ',' && itemDepth == 0) {
                    rawItems.add(cur.toString());
                    cur.setLength(0);
                    continue;
                }
            }
            cur.append(c);
        }
        if (cur.length() > 0) rawItems.add(cur.toString());

        for (String item : rawItems) {
            String cleaned = item.trim();
            if (cleaned.length() >= 2 && cleaned.startsWith("\"") && cleaned.endsWith("\"")) {
                cleaned = cleaned.substring(1, cleaned.length() - 1);
            }
            cleaned = cleaned.replace("\\\"", "\"").trim().toLowerCase();
            if (!cleaned.isEmpty()) results.add(cleaned);
        }
        return results;
    }

    static List<String> extractActivePainPoints(List<String> signals, String cc) {
        List<String> painPoints = new ArrayList<>();
        // Strict problem triggers: focuses ONLY on defects, failures, and frustrations
        String[] triggers = {
            // German
            "überhitzung", "lädt nicht", "funktioniert nicht", "kaputt", "undicht", "fehler", "schlecht",
            // English
            "overheating", "not charging", "won't charge", "broken", "leaks", "leaking", 
            "doesn't work", "not working", "fails", "failure", "defect", "cheap", "flimsy", 
            "hard to clean", "spills", "dead battery", "stopped working",
            // Norwegian / Nordic
            "lader ikke", "funker ikke", "virker ikke", "ødelagt", "overoppheting", "lekker", "dårlig"
        };
        
        for (String s : signals) {
            for (String trig : triggers) {
                if (s.toLowerCase().contains(trig)) {
                    painPoints.add(s);
                    break;
                }
            }
        }
        return painPoints;
    }

    static List<String> extractDesiredFeatures(List<String> signals) {
        List<String> features = new ArrayList<>();
        String[] featureTriggers = {
            "wireless", "bluetooth", "magsafe", "usb-c", "mechanical", "rgb", 
            "waterproof", "silent", "fast charging", "magnetic", "portable", "slim", "leather"
        };
        for (String s : signals) {
            for (String trig : featureTriggers) {
                if (s.toLowerCase().contains(trig)) {
                    features.add(s);
                    break;
                }
            }
        }
        return features;
    }

    static List<String> extractUseCases(List<String> signals) {
        List<String> useCases = new ArrayList<>();
        String[] useCaseTriggers = {
            "for travel", "for office", "for gaming", "for work", "commute", "home",
            "home office", "desk", "sleep", "car", "small space", "for mac", "for iphone"
        };
        for (String s : signals) {
            for (String trig : useCaseTriggers) {
                if (s.toLowerCase().contains(trig)) {
                    useCases.add(s);
                    break;
                }
            }
        }
        return useCases;
    }

    static SectorReport score(String product, String query, List<String> signals, String cc, String marketName) {
        int n = signals.size();
        if (n == 0) {
            return new SectorReport(marketName, cc, product, query, 0, 0, 0, 0,
                0.0, 0.0, 0.0, 0.0, "NO SIGNALS (n=0)", List.of(), List.of(), List.of());
        }

        if (DEBUG_DUMP) {
            System.out.println("  [debug] " + cc + "/" + query + " (" + n + "): " + signals);
        }

        int intent = 0, overload = 0, longTail = 0;
        for (String s : signals) {
            for (String mod : INTENT_MODIFIERS) {
                if (s.contains(mod)) { intent++; break; }
            }
            for (String flag : OVERLOAD_FLAGS) {
                if (s.contains(flag)) { overload++; break; }
            }
            if (s.startsWith(query) && s.length() > query.length() + 1) longTail++;
        }

        List<String> painPoints = extractActivePainPoints(signals, cc);
        List<String> features = extractDesiredFeatures(signals);
        List<String> useCases = extractUseCases(signals);

        double velocity = 100.0 * intent / n;               
        double saturation = 100.0 * overload / n;
        double longTailRatio = 100.0 * longTail / n;
        double noi = (velocity * 0.6) + (longTailRatio * 0.4) - (saturation * SATURATION_WEIGHT);
double finalNoi = Math.max(0.0, Math.min(100.0, noi));
        String status;
        if (n < MIN_SIGNALS_FOR_CONFIDENCE) {

            status = "LOW CONFIDENCE (n=" + n + ")";
        } else if (noi > BREAKTHROUGH_THRESHOLD) {
            status = "BREAKTHROUGH OPPORTUNITY";
        } else if (noi >= 0) {
            status = "STABLE SECTOR";
        } else {
            status = "OVERLOADED NOISE";
        }
        return new SectorReport(marketName, cc, product, query, n, intent, overload, longTail,
            velocity, saturation, longTailRatio, noi, status, painPoints, features, useCases);
    }

    static String render(SectorReport r) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("""
                =======================================================================
                 ITEM SECTOR: "%s" (%s) [%s]
                  - Native Query Run : "%s"
                  - Signals Evaluated: %d   (intent %d | overload %d | long-tail %d)
                  - Velocity Density : %.2f%%
                  - Saturation Index : %.2f%%
                  - Long-Tail Depth  : %.2f%%
                    NET OPPORTUNITY INDEX: %.2f
                  - STATUS: %s
                """,
                r.product().toUpperCase(), r.marketName(), r.cc().toUpperCase(),
                r.query(), r.signals(), r.intentHits(), r.overloadHits(), r.longTailHits(),
                r.velocity(), r.saturation(), r.longTailRatio(), r.noi(), r.status()));

        if (!r.painPoints().isEmpty()) {
            sb.append("  - DISCOVERED PAIN POINTS:\n");
            for (String pp : r.painPoints()) {
                sb.append("     * ").append(pp).append("\n");
            }
        }
        if (!r.features().isEmpty()) {
            sb.append("  - DESIRED FEATURES:\n");
            for (String f : r.features()) {
                sb.append("     * ").append(f).append("\n");
            }
        }
        if (!r.useCases().isEmpty()) {
            sb.append("  - USE-CASES & ECOSYSTEM:\n");
            for (String u : r.useCases()) {
                sb.append("     * ").append(u).append("\n");
            }
        }
        sb.append("=======================================================================\n%n");
        return sb.toString();
    }
}
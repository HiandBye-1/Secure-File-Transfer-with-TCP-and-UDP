package util;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.imageio.ImageIO;

/**
 * Zero-dependency analyzer for StructuredLogger JSONL + iperf3 competing TCP CSV.
 * Outputs summary_stats.csv, summary_table.md, and PNG comparison charts.
 */
public class ExperimentAnalyzer {

    private static final List<String> TEST_CASE_ORDER = Arrays.asList(
            "TC1_FAST",
            "TC2_WIFI",
            "TC3_CELLULAR",
            "TC4_OUTAGE_3S",
            "TC5_COMPETING_TCP",
            "TC7_BW_CHANGE",
            "TC6_SECURITY_ISOLATED"
    );

    private static final List<String> PROTOCOL_ORDER = Arrays.asList("UDP", "TCP");

    private static class Stats {
        final List<Double> values = new ArrayList<>();

        void add(double v) {
            values.add(v);
        }

        int count() {
            return values.size();
        }

        double mean() {
            if (values.isEmpty()) return 0.0;
            double sum = 0.0;
            for (double v : values) sum += v;
            return sum / values.size();
        }

        double stdDev() {
            if (values.size() < 2) return 0.0;
            double m = mean();
            double sumSq = 0.0;
            for (double v : values) {
                double d = v - m;
                sumSq += d * d;
            }
            return Math.sqrt(sumSq / (values.size() - 1));
        }

        double min() {
            if (values.isEmpty()) return 0.0;
            double min = Double.POSITIVE_INFINITY;
            for (double v : values) if (v < min) min = v;
            return min;
        }

        double max() {
            if (values.isEmpty()) return 0.0;
            double max = Double.NEGATIVE_INFINITY;
            for (double v : values) if (v > max) max = v;
            return max;
        }

        double sum() {
            double s = 0.0;
            for (double v : values) s += v;
            return s;
        }

        String meanSd(String fmt) {
            if (values.isEmpty()) return "—";
            return String.format(Locale.US, fmt + " ± " + fmt, mean(), stdDev());
        }
    }

    private static class GroupBucket {
        final String testCase;
        final String protocol;
        String networkProfile = "";

        int clientRuns = 0;
        int clientSuccess = 0;
        int hashMatches = 0;

        final Stats transferTimeMs = new Stats();
        final Stats goodputMbps = new Stats();
        final Stats overheadPct = new Stats();
        final Stats extraBytes = new Stats();
        final Stats retransmissions = new Stats();
        final Stats recoveryMs = new Stats();

        final Stats serverDuplicates = new Stats();
        long serverTamperedRejected = 0;
        long serverReplayedRejected = 0;

        GroupBucket(String testCase, String protocol) {
            this.testCase = testCase;
            this.protocol = protocol;
        }

        double failureRatePct() {
            if (clientRuns == 0) return 0.0;
            return ((clientRuns - clientSuccess) * 100.0) / clientRuns;
        }
    }

    private static class CompetingBucket {
        final String testCase;
        final String protocol;
        final Stats mbps = new Stats();
        final Stats bytes = new Stats();

        CompetingBucket(String testCase, String protocol) {
            this.testCase = testCase;
            this.protocol = protocol;
        }
    }

    public static void main(String[] args) throws IOException {
        Path jsonlPath = Paths.get(args.length > 0 ? args[0] : "results/experiments/experiments.jsonl");
        Path competingPath = Paths.get(args.length > 1 ? args[1] : "results/experiments/competing_tcp.csv");
        Path outDir = Paths.get(args.length > 2 ? args[2] : "results/experiments/analysis");

        if (!Files.exists(jsonlPath)) {
            System.err.println("ERROR: JSONL file not found: " + jsonlPath);
            System.exit(1);
        }
        Files.createDirectories(outDir);

        Map<String, GroupBucket> groups = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> securityEvents = new TreeMap<>();
        Set<String> protocolsSeen = new LinkedHashSet<>();
        Set<String> testCasesSeen = new LinkedHashSet<>();

        List<String> lines = Files.readAllLines(jsonlPath, StandardCharsets.UTF_8);
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;

            Map<String, String> rec = parseFlatJson(line);
            String recordType = rec.getOrDefault("record_type", "");
            String protocol = rec.getOrDefault("protocol", "UNKNOWN");

            if ("TRANSFER_SUMMARY".equals(recordType)) {
                String testCase = rec.getOrDefault("test_case", "UNKNOWN");
                String role = rec.getOrDefault("role", "");
                if ("TC6_SECURITY_ISOLATED".equals(testCase)) {
                    if ("CLIENT".equalsIgnoreCase(role) && !"SUCCESS".equalsIgnoreCase(rec.getOrDefault("status", ""))) {
                        securityEvents
                                .computeIfAbsent(protocol, p -> new TreeMap<>())
                                .merge("UNTRUSTED_CERT_OR_TRANSFER_REJECTED", 1, Integer::sum);
                    }
                    continue;
                }
                String key = testCase + "|" + protocol;

                GroupBucket b = groups.computeIfAbsent(key, k -> new GroupBucket(testCase, protocol));
                if (b.networkProfile.isEmpty()) {
                    b.networkProfile = rec.getOrDefault("network_profile", "");
                }
                protocolsSeen.add(protocol);
                testCasesSeen.add(testCase);

                if ("CLIENT".equalsIgnoreCase(role)) {
                    b.clientRuns++;
                    boolean ok = "SUCCESS".equalsIgnoreCase(rec.getOrDefault("status", ""));
                    if (ok) {
                        b.clientSuccess++;
                        if ("true".equalsIgnoreCase(rec.getOrDefault("hash_match", "false"))) {
                            b.hashMatches++;
                        }
                        b.transferTimeMs.add(parseDouble(rec.get("transfer_time_ms")));
                        b.goodputMbps.add(parseDouble(rec.get("useful_data_rate_mbps")));
                        b.overheadPct.add(parseDouble(rec.get("overhead_percent")));
                        b.extraBytes.add(parseDouble(rec.get("extra_traffic_bytes")));
                        b.retransmissions.add(parseDouble(rec.get("packets_retransmitted")));
                        b.recoveryMs.add(parseDouble(rec.get("recovery_time_ms")));
                    }
                } else if ("SERVER".equalsIgnoreCase(role)) {
                    b.serverDuplicates.add(parseDouble(rec.get("duplicate_packets")));
                    b.serverTamperedRejected += parseLong(rec.get("tampered_rejected"));
                    b.serverReplayedRejected += parseLong(rec.get("replayed_rejected"));
                }
            }  else if ("EVENT".equals(recordType)) {
                String eventType = rec.getOrDefault("event_type", "UNKNOWN_EVENT");
                if (!"DUPLICATE_PACKET_IGNORED".equals(eventType)) {
                    securityEvents
                    .computeIfAbsent(protocol, p -> new TreeMap<>())
                    .merge(eventType, 1, Integer::sum);
                }
            }
        }

        Map<String, CompetingBucket> competing = parseCompetingCsv(competingPath);

        List<String> orderedTestCases = sortByReference(testCasesSeen, TEST_CASE_ORDER);
        List<String> orderedProtocols = sortByReference(protocolsSeen, PROTOCOL_ORDER);

        List<GroupBucket> orderedBuckets = new ArrayList<>();
        for (String tc : orderedTestCases) {
            for (String proto : orderedProtocols) {
                GroupBucket b = groups.get(tc + "|" + proto);
                if (b != null) orderedBuckets.add(b);
            }
        }

        Path csvOut = outDir.resolve("summary_stats.csv");
        Path mdOut = outDir.resolve("summary_table.md");
        writeSummaryCsv(csvOut, orderedBuckets, competing);
        String markdown = buildMarkdown(orderedBuckets, orderedTestCases, orderedProtocols, groups, competing, securityEvents);
        Files.writeString(mdOut, markdown, StandardCharsets.UTF_8);

        // Render 4 publication-ready PNG comparison charts
        renderGroupedBarChart(
                outDir.resolve("chart_transfer_time_ms.png"),
                "Mean Transfer Time by Test Case (Lower is Better)",
                "Transfer Time (ms)",
                orderedTestCases,
                orderedProtocols,
                groups,
                b -> b.transferTimeMs,
                "%.0f"
        );
        renderGroupedBarChart(
                outDir.resolve("chart_goodput_mbps.png"),
                "Mean Useful Data Rate / Goodput (Higher is Better)",
                "Goodput (Mbps)",
                orderedTestCases,
                orderedProtocols,
                groups,
                b -> b.goodputMbps,
                "%.3f"
        );
        renderGroupedBarChart(
                outDir.resolve("chart_overhead_pct.png"),
                "Mean Protocol Overhead (% Extra Wire Bytes)",
                "Overhead (%)",
                orderedTestCases,
                orderedProtocols,
                groups,
                b -> b.overheadPct,
                "%.1f"
        );
        renderGroupedBarChart(
                outDir.resolve("chart_retransmissions.png"),
                "Mean Packet Retransmissions by Test Case",
                "Retransmissions (packets)",
                orderedTestCases,
                orderedProtocols,
                groups,
                b -> b.retransmissions,
                "%.1f"
        );

        System.out.println(markdown);
        System.out.println("Generated outputs in: " + outDir.toAbsolutePath());
        System.out.println("  - " + csvOut);
        System.out.println("  - " + mdOut);
        System.out.println("  - " + outDir.resolve("chart_transfer_time_ms.png"));
        System.out.println("  - " + outDir.resolve("chart_goodput_mbps.png"));
        System.out.println("  - " + outDir.resolve("chart_overhead_pct.png"));
        System.out.println("  - " + outDir.resolve("chart_retransmissions.png"));
    }

    private interface MetricExtractor {
        Stats extract(GroupBucket bucket);
    }

    private static void writeSummaryCsv(
            Path outPath,
            List<GroupBucket> buckets,
            Map<String, CompetingBucket> competing
    ) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("test_case,network_profile,protocol,runs_total,runs_success,hash_verified,failure_rate_pct,")
          .append("time_mean_ms,time_sd_ms,time_min_ms,time_max_ms,")
          .append("goodput_mean_mbps,goodput_sd_mbps,")
          .append("overhead_mean_pct,overhead_sd_pct,")
          .append("retrans_mean,retrans_sd,retrans_min,retrans_max,")
          .append("recovery_mean_ms,recovery_sd_ms,")
          .append("server_dupes_mean,competing_tcp_mean_mbps,competing_tcp_sd_mbps\n");

        for (GroupBucket b : buckets) {
            CompetingBucket cb = competing.get(b.testCase + "|" + b.protocol);
            double compMean = (cb != null) ? cb.mbps.mean() : 0.0;
            double compSd = (cb != null) ? cb.mbps.stdDev() : 0.0;

            sb.append(String.format(Locale.US,
                    "%s,%s,%s,%d,%d,%d,%.2f,%.2f,%.2f,%.0f,%.0f,%.4f,%.4f,%.2f,%.2f,%.2f,%.2f,%.0f,%.0f,%.2f,%.2f,%.2f,%.4f,%.4f\n",
                    b.testCase, b.networkProfile, b.protocol,
                    b.clientRuns, b.clientSuccess, b.hashMatches, b.failureRatePct(),
                    b.transferTimeMs.mean(), b.transferTimeMs.stdDev(), b.transferTimeMs.min(), b.transferTimeMs.max(),
                    b.goodputMbps.mean(), b.goodputMbps.stdDev(),
                    b.overheadPct.mean(), b.overheadPct.stdDev(),
                    b.retransmissions.mean(), b.retransmissions.stdDev(), b.retransmissions.min(), b.retransmissions.max(),
                    b.recoveryMs.mean(), b.recoveryMs.stdDev(),
                    b.serverDuplicates.mean(), compMean, compSd));
        }
        Files.writeString(outPath, sb.toString(), StandardCharsets.UTF_8);
    }

    private static String buildMarkdown(
            List<GroupBucket> buckets,
            List<String> testCases,
            List<String> protocols,
            Map<String, GroupBucket> groups,
            Map<String, CompetingBucket> competing,
            Map<String, Map<String, Integer>> securityEvents
    ) {
        StringBuilder md = new StringBuilder();
        md.append("# Experiment Summary Report\n\n");

        md.append("## 1. Transfer Performance Summary (Mean ± SD)\n\n");
        md.append("| Test Case | Protocol | Success | Failure % | Transfer Time (ms) | Goodput (Mbps) | Overhead (%) | Retransmissions | Recovery (ms) | Server Dupes |\n");
        md.append("| :--- | :---: | :---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |\n");

        for (GroupBucket b : buckets) {
            md.append(String.format(Locale.US,
                    "| %s | %s | %d/%d | %.1f%% | %s | %s | %s | %s | %s | %.1f |\n",
                    b.testCase,
                    b.protocol,
                    b.clientSuccess, b.clientRuns,
                    b.failureRatePct(),
                    b.transferTimeMs.meanSd("%.1f"),
                    b.goodputMbps.meanSd("%.4f"),
                    b.overheadPct.meanSd("%.2f"),
                    b.retransmissions.meanSd("%.1f"),
                    b.recoveryMs.mean() > 0 ? b.recoveryMs.meanSd("%.1f") : "0.0",
                    b.serverDuplicates.mean()));
        }

        // Automatic UDP vs TCP delta table when both protocols exist
        if (protocols.contains("UDP") && protocols.contains("TCP")) {
            md.append("\n## 2. Protocol Comparison (UDP vs. TCP)\n\n");
            md.append("| Test Case | UDP Time (ms) | TCP Time (ms) | Speedup (UDP vs TCP) | UDP Goodput (Mbps) | TCP Goodput (Mbps) | UDP Overhead (%) | TCP Overhead (%) |\n");
            md.append("| :--- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |\n");
            for (String tc : testCases) {
                GroupBucket udp = groups.get(tc + "|UDP");
                GroupBucket tcp = groups.get(tc + "|TCP");
                if (udp != null && tcp != null && udp.transferTimeMs.count() > 0 && tcp.transferTimeMs.count() > 0) {
                    double ratio = tcp.transferTimeMs.mean() / Math.max(1e-9, udp.transferTimeMs.mean());
                    String speedup = ratio >= 1.0
                            ? String.format(Locale.US, "UDP %.2fx faster", ratio)
                            : String.format(Locale.US, "TCP %.2fx faster", 1.0 / ratio);
                    md.append(String.format(Locale.US,
                            "| %s | %.1f | %.1f | %s | %.4f | %.4f | %.2f%% | %.2f%% |\n",
                            tc,
                            udp.transferTimeMs.mean(), tcp.transferTimeMs.mean(),
                            speedup,
                            udp.goodputMbps.mean(), tcp.goodputMbps.mean(),
                            udp.overheadPct.mean(), tcp.overheadPct.mean()));
                }
            }
        }

        if (!competing.isEmpty()) {
            md.append("\n## Competing TCP Flow Coexistence (TC5)\n\n");
            md.append("| Test Case | Active Protocol | Runs | Competing TCP Throughput (Mbps) | Range (Mbps) | Mean Competing Bytes |\n");
            md.append("| :--- | :---: | :---: | ---: | :---: | ---: |\n");
            for (CompetingBucket cb : competing.values()) {
                md.append(String.format(Locale.US,
                        "| %s | %s | %d | %s | %.2f – %.2f | %,.0f |\n",
                        cb.testCase, cb.protocol, cb.mbps.count(),
                        cb.mbps.meanSd("%.2f"),
                        cb.mbps.min(), cb.mbps.max(),
                        cb.bytes.mean()));
            }
        }

        if (!securityEvents.isEmpty()) {
            md.append("\n## Security Event Verification (TC6)\n\n");
            md.append("| Protocol | Event Type | Rejected Count |\n");
            md.append("| :---: | :--- | ---: |\n");
            for (Map.Entry<String, Map<String, Integer>> pe : securityEvents.entrySet()) {
                for (Map.Entry<String, Integer> ee : pe.getValue().entrySet()) {
                    md.append(String.format(Locale.US, "| %s | `%s` | %d |\n",
                            pe.getKey(), ee.getKey(), ee.getValue()));
                }
            }
        }

        return md.toString();
    }

    private static void renderGroupedBarChart(
            Path outFile,
            String title,
            String yLabel,
            List<String> testCases,
            List<String> protocols,
            Map<String, GroupBucket> groups,
            MetricExtractor extractor,
            String valueFormat
    ) throws IOException {
        int width = 1000;
        int height = 600;
        int left = 105;
        int right = 45;
        int top = 85;
        int bottom = 105;
        int plotW = width - left - right;
        int plotH = height - top - bottom;

        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        // Background
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, width, height);

        // Compute Y scale including +1 SD headroom
        double maxVal = 0.0;
        for (String tc : testCases) {
            for (String proto : protocols) {
                GroupBucket b = groups.get(tc + "|" + proto);
                if (b != null) {
                    Stats s = extractor.extract(b);
                    if (s.count() > 0) {
                        maxVal = Math.max(maxVal, s.mean() + s.stdDev());
                    }
                }
            }
        }
        double yMax = niceCeiling(maxVal <= 0.0 ? 1.0 : maxVal * 1.18);

        // Title
        g.setColor(new Color(15, 23, 42));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        FontMetrics titleFm = g.getFontMetrics();
        g.drawString(title, (width - titleFm.stringWidth(title)) / 2, 36);

        // Legend (top-right)
        g.setFont(new Font("SansSerif", Font.BOLD, 13));
        int legendX = width - right - protocols.size() * 90;
        for (int p = 0; p < protocols.size(); p++) {
            String proto = protocols.get(p);
            g.setColor(protocolColor(proto, p));
            g.fillRoundRect(legendX + p * 90, 52, 14, 14, 4, 4);
            g.setColor(new Color(30, 41, 59));
            g.drawString(proto, legendX + p * 90 + 20, 64);
        }

        // Gridlines & Y-axis ticks
        int ticks = 5;
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        FontMetrics tickFm = g.getFontMetrics();
        for (int i = 0; i <= ticks; i++) {
            double val = (yMax * i) / ticks;
            int y = top + plotH - (int) Math.round((plotH * i) / (double) ticks);

            g.setColor(new Color(226, 232, 240));
            g.setStroke(new BasicStroke(1f));
            g.drawLine(left, y, left + plotW, y);

            String label = formatTick(val, yMax);
            g.setColor(new Color(71, 85, 105));
            g.drawString(label, left - tickFm.stringWidth(label) - 10, y + 4);
        }

        // Axes
        g.setColor(new Color(51, 65, 85));
        g.setStroke(new BasicStroke(1.5f));
        g.drawLine(left, top, left, top + plotH);
        g.drawLine(left, top + plotH, left + plotW, top + plotH);

        // Y-axis label (rotated)
        Graphics2D gRot = (Graphics2D) g.create();
        gRot.setFont(new Font("SansSerif", Font.BOLD, 14));
        gRot.setColor(new Color(30, 41, 59));
        FontMetrics yFm = gRot.getFontMetrics();
        gRot.rotate(-Math.PI / 2.0);
        gRot.drawString(yLabel, -(top + plotH / 2 + yFm.stringWidth(yLabel) / 2), 28);
        gRot.dispose();

        // Grouped bars
        int numGroups = Math.max(1, testCases.size());
        int numProtos = Math.max(1, protocols.size());
        double groupW = plotW / (double) numGroups;
        double usableGroupW = groupW * 0.66;
        double barW = Math.min(72.0, usableGroupW / numProtos);
        double totalBarsW = barW * numProtos + (numProtos - 1) * 6.0;

        for (int i = 0; i < testCases.size(); i++) {
            String tc = testCases.get(i);
            double groupCenter = left + groupW * (i + 0.5);
            double startX = groupCenter - totalBarsW / 2.0;

            for (int p = 0; p < protocols.size(); p++) {
                String proto = protocols.get(p);
                GroupBucket b = groups.get(tc + "|" + proto);
                if (b == null) continue;
                Stats s = extractor.extract(b);
                if (s.count() == 0) continue;

                double mean = s.mean();
                double sd = s.stdDev();
                int x = (int) Math.round(startX + p * (barW + 6.0));
                int w = (int) Math.round(barW);
                int barH = (int) Math.round((mean / yMax) * plotH);
                int y = top + plotH - barH;

                g.setColor(protocolColor(proto, p));
                g.fillRect(x, y, w, barH);
                g.setColor(protocolColor(proto, p).darker());
                g.setStroke(new BasicStroke(1f));
                g.drawRect(x, y, w, barH);

                // Error bar (±1 SD)
                int errTopY = y;
                if (sd > 0.0) {
                    int yHigh = top + plotH - (int) Math.round((Math.min(yMax, mean + sd) / yMax) * plotH);
                    int yLow = top + plotH - (int) Math.round((Math.max(0.0, mean - sd) / yMax) * plotH);
                    int cx = x + w / 2;
                    g.setColor(new Color(15, 23, 42));
                    g.setStroke(new BasicStroke(1.6f));
                    g.drawLine(cx, yHigh, cx, yLow);
                    g.drawLine(cx - 5, yHigh, cx + 5, yHigh);
                    g.drawLine(cx - 5, yLow, cx + 5, yLow);
                    errTopY = yHigh;
                }

                // Value label above bar/error bar
                String valText = String.format(Locale.US, valueFormat, mean);
                g.setFont(new Font("SansSerif", Font.BOLD, 11));
                FontMetrics valFm = g.getFontMetrics();
                g.setColor(new Color(15, 23, 42));
                g.drawString(valText, x + (w - valFm.stringWidth(valText)) / 2, Math.max(top + 12, errTopY - 6));
            }

            // X-axis label
            String tcLabel = prettyTestCase(tc);
            g.setFont(new Font("SansSerif", Font.BOLD, 12));
            FontMetrics xFm = g.getFontMetrics();
            g.setColor(new Color(30, 41, 59));
            g.drawString(tcLabel, (int) Math.round(groupCenter - xFm.stringWidth(tcLabel) / 2.0), top + plotH + 26);
        }

        // Footer note
        g.setFont(new Font("SansSerif", Font.ITALIC, 11));
        g.setColor(new Color(100, 116, 139));
        g.drawString("Error bars indicate ±1 sample standard deviation across repetitions (128 KiB deterministic payload).",
                left, height - 22);

        g.dispose();
        ImageIO.write(img, "png", outFile.toFile());
    }

    private static Color protocolColor(String proto, int idx) {
        if ("UDP".equalsIgnoreCase(proto)) return new Color(37, 99, 235);  // Blue
        if ("TCP".equalsIgnoreCase(proto)) return new Color(5, 150, 105);  // Emerald
        return idx % 2 == 0 ? new Color(100, 116, 139) : new Color(217, 119, 6);
    }

    private static String prettyTestCase(String tc) {
        switch (tc) {
            case "TC1_FAST": return "TC1: Fast";
            case "TC2_WIFI": return "TC2: WiFi";
            case "TC3_CELLULAR": return "TC3: Cellular";
            case "TC4_OUTAGE_3S": return "TC4: 3s Outage";
            case "TC5_COMPETING_TCP": return "TC5: +TCP Flow";
            case "TC7_BW_CHANGE": return "TC7: BW Drop";
            default: return tc;
        }
    }

    private static double niceCeiling(double val) {
        double exp = Math.floor(Math.log10(val));
        double base = Math.pow(10, exp);
        double frac = val / base;
        double nice;
        if (frac <= 1.0) nice = 1.0;
        else if (frac <= 2.0) nice = 2.0;
        else if (frac <= 2.5) nice = 2.5;
        else if (frac <= 5.0) nice = 5.0;
        else nice = 10.0;
        return nice * base;
    }

    private static String formatTick(double val, double yMax) {
        if (yMax >= 100.0) return String.format(Locale.US, "%,.0f", val);
        if (yMax >= 10.0) return String.format(Locale.US, "%.1f", val);
        return String.format(Locale.US, "%.2f", val);
    }

    private static Map<String, CompetingBucket> parseCompetingCsv(Path csvPath) throws IOException {
        Map<String, CompetingBucket> map = new LinkedHashMap<>();
        if (!Files.exists(csvPath)) return map;
        List<String> lines = Files.readAllLines(csvPath, StandardCharsets.UTF_8);
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty()) continue;
            String[] parts = line.split(",");
            if (parts.length < 6) continue;
            String tc = parts[1].trim();
            String proto = parts[3].trim();
            double mbps = parseDouble(parts[4].trim());
            double bytes = parseDouble(parts[5].trim());
            CompetingBucket cb = map.computeIfAbsent(tc + "|" + proto, k -> new CompetingBucket(tc, proto));
            cb.mbps.add(mbps);
            cb.bytes.add(bytes);
        }
        return map;
    }

    private static List<String> sortByReference(Set<String> items, List<String> order) {
        List<String> list = new ArrayList<>(items);
        list.sort(Comparator.comparingInt((String s) -> {
            int idx = order.indexOf(s);
            return idx >= 0 ? idx : Integer.MAX_VALUE;
        }).thenComparing(Comparator.naturalOrder()));
        return list;
    }

    private static double parseDouble(String s) {
        if (s == null || s.isEmpty()) return 0.0;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    private static long parseLong(String s) {
        if (s == null || s.isEmpty()) return 0L;
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /**
     * Parses a single-line flat JSON object written by StructuredLogger without external libraries.
     */
    private static Map<String, String> parseFlatJson(String json) {
        Map<String, String> map = new LinkedHashMap<>();
        int n = json.length();
        int i = 0;
        while (i < n && json.charAt(i) != '{') i++;
        if (i >= n) return map;
        i++; // skip '{'

        while (i < n) {
            while (i < n && (Character.isWhitespace(json.charAt(i)) || json.charAt(i) == ',')) i++;
            if (i >= n || json.charAt(i) == '}') break;

            if (json.charAt(i) != '"') break;
            int[] next = new int[1];
            String key = readJsonString(json, i, next);
            i = next[0];

            while (i < n && (Character.isWhitespace(json.charAt(i)) || json.charAt(i) == ':')) i++;
            if (i >= n) break;

            String val;
            if (json.charAt(i) == '"') {
                val = readJsonString(json, i, next);
                i = next[0];
            } else {
                int start = i;
                while (i < n && json.charAt(i) != ',' && json.charAt(i) != '}') i++;
                val = json.substring(start, i).trim();
            }
            map.put(key, val);
        }
        return map;
    }

    private static String readJsonString(String s, int startQuote, int[] nextPos) {
        StringBuilder sb = new StringBuilder();
        int i = startQuote + 1;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < n) {
                char esc = s.charAt(i + 1);
                switch (esc) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    default: sb.append(esc); break;
                }
                i += 2;
            } else if (c == '"') {
                nextPos[0] = i + 1;
                return sb.toString();
            } else {
                sb.append(c);
                i++;
            }
        }
        nextPos[0] = n;
        return sb.toString();
    }
}
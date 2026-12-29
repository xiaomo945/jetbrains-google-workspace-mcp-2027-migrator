package com.tryouraitools.gwsmcp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GwsMcpMigrator {

    public static final String TOOLKIT_URL = "https://tryouraitools.com/kit/?utm_source=jetbrains&utm_medium=marketplace&utm_campaign=gws_mcp_2027_jb";
    public static final String COMPLIANCE_PACK_9_URL = "https://www.creem.io/product/prod_4PLpRylHKkJvatLkeJQiUX";
    public static final String MCP_PASS_9_URL = "https://www.creem.io/product/prod_34dKCEf27Tx4xWTisGufUx";
    public static final String TEAM_PASS_49_URL = "https://www.creem.io/product/prod_1CENIyBiLdpYRZkObnGTce";
    public static final String CLAIM_URL = "https://secops-api.tryouraitools.com/claim";

    public static final String MANAGER_EXPENSE_NOTE =
            "Subject: Expense Reimbursement - Google Workspace MCP 2027 Migration Pack ($9-$49)\n\n" +
            "Hi Manager,\n" +
            "I am using Google Workspace MCP 2027 Migrator in our JetBrains IDE to prepare AI agents for Google's Feb 1, 2027 Workspace AI Tools Addendum:\n" +
            "- 2027 Compliance Starter Pack ($9 one-time): " + COMPLIANCE_PACK_9_URL + "\n" +
            "- 30-Day MCP Guard Starter Pass ($9 one-time, no auto-renew): " + MCP_PASS_9_URL + "\n" +
            "- 90-Day Team Pass ($49 one-time, up to 5 devs, 15,000 calls, zero auto-renew): " + TEAM_PASS_49_URL + "\n" +
            "- Key Claim & mcp.json: " + CLAIM_URL + "\n\n" +
            "Creem issues an instant PDF tax/VAT receipt at checkout for accounting.\n" +
            "Best regards,";

    private static final Set<String> IGNORED_DIRS = Set.of(
            "node_modules", ".git", ".idea", ".gradle", "build", "dist", "target", "out",
            ".venv", "venv", ".next", ".nuxt", "coverage", ".gws-mcp-migration"
    );

    private static final Set<String> SUPPORTED_EXTS = Set.of(
            ".js", ".mjs", ".cjs", ".ts", ".tsx", ".jsx", ".py", ".java", ".kt", ".go", ".json", ".jsonc", ".yml", ".yaml"
    );

    private static final Pattern AI_AGENT_CONTEXT = Pattern.compile("\\b(openai|anthropic|@google/genai|@google/generative-ai|langchain|llamaindex|llama_index|crewai|autogen|pydantic_ai|modelcontextprotocol|mcp|AgentExecutor|ToolNode|function_declarations|system_prompt|embeddings?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern FILE_AI_HINT = Pattern.compile("(?:agent|mcp|llm|rag|assistant|bot|workflow|tool)", Pattern.CASE_INSENSITIVE);
    private static final Pattern MENTIONS_GWS = Pattern.compile("(?:googleapis|gmail|google\\.drive|google\\.calendar|google\\.docs|workspace)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DIRECT_GWS_REST = Pattern.compile("https?://(?:gmail\\.googleapis\\.com|docs\\.googleapis\\.com|sheets\\.googleapis\\.com|slides\\.googleapis\\.com|www\\.googleapis\\.com/(?:drive|calendar|gmail|admin)/v\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern GWS_SDK_CALL = Pattern.compile("\\b(?:google\\.(?:gmail|drive|calendar|docs|sheets)\\s*\\(|discovery\\.build\\s*\\(\\s*['\"](?:gmail|drive|calendar|docs|sheets)['\"]|(?:gmail_v1|drive_v3|calendar_v3)\\b)", Pattern.CASE_INSENSITIVE);
    private static final Pattern BROAD_SCOPE = Pattern.compile("https://(?:mail\\.google\\.com/?|www\\.googleapis\\.com/auth/(?:drive|gmail\\.modify|gmail\\.compose|calendar|documents))\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern VECTOR_STORE = Pattern.compile("\\b(pinecone|qdrant|weaviate|chromadb|chroma|pgvector|milvus|faiss|vectorize|upsertVectors?|addDocuments|from_documents|embed_documents)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TTL_30D_GUARD = Pattern.compile("\\b(ttl|ttlSeconds|expiresAt|expires_at|retentionDays|retention_days|maxAgeDays|max_age_days|expireAfterSeconds|2592000|30\\s*\\*\\s*86400|30d)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEGACY_MCP_CRED = Pattern.compile("\\b(GMAIL_REFRESH_TOKEN|GOOGLE_DRIVE_API_KEY|GWS_SERVICE_ACCOUNT_KEY|GOOGLE_CLIENT_SECRET)\\b");

    private GwsMcpMigrator() {}

    public static final class Finding {
        public final String code;
        public final String severity;
        public final String filePath;
        public final int line;
        public final String target;
        public final String message;

        public Finding(String code, String severity, String filePath, int line, String target, String message) {
            this.code = code;
            this.severity = severity;
            this.filePath = filePath;
            this.line = line;
            this.target = target;
            this.message = message;
        }
    }

    public static final class AuditResult {
        public final List<String> scannedFiles;
        public final List<Finding> findings;
        public final int criticalCount;
        public final int highCount;
        public final int warnCount;

        public AuditResult(List<String> scannedFiles, List<Finding> findings) {
            this.scannedFiles = scannedFiles;
            this.findings = findings;
            int c = 0, h = 0, w = 0;
            for (Finding f : findings) {
                if ("CRITICAL".equals(f.severity)) c++;
                else if ("HIGH".equals(f.severity)) h++;
                else w++;
            }
            this.criticalCount = c;
            this.highCount = h;
            this.warnCount = w;
        }
    }

    public static boolean isSupportedFile(String relPath) {
        if (relPath == null) return false;
        String norm = relPath.replace('\\', '/').toLowerCase(Locale.ROOT);
        int dot = norm.lastIndexOf('.');
        return dot >= 0 && SUPPORTED_EXTS.contains(norm.substring(dot));
    }

    private static int lineOf(String text, int offset) {
        int line = 1;
        int lim = Math.min(Math.max(0, offset), text.length());
        for (int i = 0; i < lim; i++) {
            if (text.charAt(i) == '\n') line++;
        }
        return line;
    }

    public static AuditResult analyzeFile(String fileName, String content) {
        String norm = fileName == null ? "agent.ts" : fileName.replace('\\', '/');
        String source = content == null ? "" : content;
        boolean hasAi = AI_AGENT_CONTEXT.matcher(source).find() || FILE_AI_HINT.matcher(norm).find();
        boolean hasGws = MENTIONS_GWS.matcher(source).find();
        List<Finding> findings = new ArrayList<>();

        Matcher rm = DIRECT_GWS_REST.matcher(source);
        while (rm.find()) {
            findings.add(new Finding("GWS_2027_DIRECT_REST_ENDPOINT", hasAi ? "CRITICAL" : "HIGH", norm,
                    lineOf(source, rm.start()), rm.group(0),
                    "Direct Google Workspace REST endpoint (" + rm.group(0) + ") detected. Migrate to official Google MCP servers before Feb 1, 2027."));
        }

        if (hasAi) {
            Matcher sm = GWS_SDK_CALL.matcher(source);
            while (sm.find()) {
                findings.add(new Finding("GWS_2027_AGENT_LEGACY_SDK", "CRITICAL", norm,
                        lineOf(source, sm.start()), sm.group(0),
                        "Legacy Workspace REST SDK call (" + sm.group(0) + ") inside AI agent code. Migrate to Google Workspace MCP before Feb 1, 2027."));
            }
        }

        Matcher bm = BROAD_SCOPE.matcher(source);
        while (bm.find()) {
            findings.add(new Finding("GWS_2027_BROAD_OAUTH_SCOPE", "HIGH", norm,
                    lineOf(source, bm.start()), bm.group(0),
                    "Broad Google Workspace OAuth scope (" + bm.group(0) + ") grants excessive mailbox/drive access to AI agents."));
        }

        if (hasGws) {
            Matcher vm = VECTOR_STORE.matcher(source);
            if (vm.find() && !TTL_30D_GUARD.matcher(source).find()) {
                findings.add(new Finding("GWS_2027_VECTOR_NO_30D_TTL", "CRITICAL", norm,
                        lineOf(source, vm.start()), vm.group(0),
                        "Vector/embedding persistence (" + vm.group(0) + ") touches Workspace data without a <=30-day TTL (2592000s)."));
            }
        }

        String low = norm.toLowerCase(Locale.ROOT);
        if (low.endsWith("mcp.json") || low.endsWith("claude_desktop_config.json") || low.endsWith("config.json") || low.endsWith(".yml") || low.endsWith(".yaml")) {
            Matcher cm = LEGACY_MCP_CRED.matcher(source);
            while (cm.find()) {
                findings.add(new Finding("GWS_2027_LEGACY_MCP_CREDENTIAL", "WARN", norm,
                        lineOf(source, cm.start()), cm.group(0),
                        "Legacy raw Google credential env var (" + cm.group(0) + ") in MCP config. Prefer brokered Google MCP OAuth."));
            }
        }

        findings.sort(Comparator.comparingInt(f -> f.line));
        return new AuditResult(List.of(norm), findings);
    }

    public static AuditResult scanWorkspace(Path rootDir) throws IOException {
        List<String> scanned = new ArrayList<>();
        List<Finding> allFindings = new ArrayList<>();
        if (rootDir == null || !Files.exists(rootDir)) {
            return new AuditResult(scanned, allFindings);
        }

        Files.walkFileTree(rootDir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(rootDir) && IGNORED_DIRS.contains(dir.getFileName().toString())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (scanned.size() >= 300) return FileVisitResult.TERMINATE;
                String rel = rootDir.relativize(file).toString().replace('\\', '/');
                if (isSupportedFile(rel) && attrs.size() <= 1_000_000L) {
                    try {
                        String text = Files.readString(file, StandardCharsets.UTF_8);
                        AuditResult r = analyzeFile(rel, text);
                        scanned.add(rel);
                        allFindings.addAll(r.findings);
                    } catch (IOException ignored) {
                        // Skip unreadable files
                    }
                }
                return FileVisitResult.CONTINUE;
            }
        });

        return new AuditResult(scanned, allFindings);
    }

    public static String buildScaffoldJson() {
        return """
                {
                  "mcpServers": {
                    "google-workspace-official": {
                      "command": "npx",
                      "args": ["-y", "@google/workspace-mcp@latest"],
                      "env": {
                        "GOOGLE_WORKSPACE_MCP_PROFILE": "least-privilege",
                        "DERIVED_DATA_RETENTION_MAX_DAYS": "30",
                        "DERIVED_DATA_TTL_SECONDS": "2592000"
                      }
                    }
                  }
                }
                """;
    }

    public static String buildMarkdownReport(AuditResult res) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Google Workspace MCP 2027 Migration Audit Report (Feb 1, 2027 Cutoff)\n\n");
        sb.append("- **Scanned Files**: ").append(res.scannedFiles.size()).append("\n");
        sb.append("- **Findings**: ")
                .append(res.criticalCount).append(" CRITICAL | ")
                .append(res.highCount).append(" HIGH | ")
                .append(res.warnCount).append(" WARN\n\n");
        if (res.findings.isEmpty()) {
            sb.append("No deprecated Google Workspace AI REST endpoints or missing 30-day TTL guards detected.\n");
        } else {
            sb.append("## Findings\n\n");
            for (Finding f : res.findings) {
                sb.append("- **[").append(f.severity).append("]** `")
                        .append(f.filePath).append(":").append(f.line).append("` `")
                        .append(f.code).append("`: ").append(f.message).append("\n");
            }
        }
        sb.append("\n---\n");
        sb.append("- **2027 Compliance Starter Pack ($9 via Creem)**: ").append(COMPLIANCE_PACK_9_URL).append("\n");
        sb.append("- **30-Day MCP Guard Starter Pass ($9 via Creem, no auto-renew)**: ").append(MCP_PASS_9_URL).append("\n");
        sb.append("- **90-Day Team Pass ($49 one-time, up to 5 devs, 15,000 calls, zero auto-renew)**: ").append(TEAM_PASS_49_URL).append("\n");
        sb.append("- **Key Claim & mcp.json**: ").append(CLAIM_URL).append("\n");
        sb.append("- **Full 2027 Compliance Toolkit Catalog**: ").append(TOOLKIT_URL).append("\n");
        return sb.toString();
    }

    public static String buildSarifJson(AuditResult res) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"version\": \"2.1.0\",\n");
        sb.append("  \"$schema\": \"https://json.schemastore.org/sarif-2.1.0.json\",\n");
        sb.append("  \"runs\": [{\n    \"tool\": { \"driver\": { \"name\": \"Google Workspace MCP 2027 Migrator\", \"informationUri\": \"")
                .append(jsonEscape(TOOLKIT_URL)).append("\" } },\n");
        sb.append("    \"results\": [\n");
        for (int i = 0; i < res.findings.size(); i++) {
            Finding f = res.findings.get(i);
            String level = "CRITICAL".equals(f.severity) ? "error" : ("HIGH".equals(f.severity) ? "warning" : "note");
            sb.append("      { \"ruleId\": \"").append(jsonEscape(f.code))
                    .append("\", \"level\": \"").append(level)
                    .append("\", \"message\": { \"text\": \"").append(jsonEscape(f.message))
                    .append("\" }, \"locations\": [{ \"physicalLocation\": { \"artifactLocation\": { \"uri\": \"")
                    .append(jsonEscape(f.filePath)).append("\" }, \"region\": { \"startLine\": ")
                    .append(Math.max(1, f.line)).append(" } } }] }")
                    .append(i + 1 < res.findings.size() ? "," : "").append("\n");
        }
        sb.append("    ]\n  }]\n}\n");
        return sb.toString();
    }

    private static String jsonEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
    }
}

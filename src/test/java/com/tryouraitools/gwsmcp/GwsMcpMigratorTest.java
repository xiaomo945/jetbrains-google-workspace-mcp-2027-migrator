package com.tryouraitools.gwsmcp;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GwsMcpMigratorTest {

    @Test
    void catchesAllFeb2027CutoffRules() {
        String code = """
                import OpenAI from 'openai';
                const scope = 'https://mail.google.com/';
                await fetch('https://gmail.googleapis.com/gmail/v1/users/me/messages');
                const client = google.drive('v3');
                await pinecone.upsertVectors(docs);
                """;
        GwsMcpMigrator.AuditResult res = GwsMcpMigrator.analyzeFile("src/agent.ts", code);
        assertTrue(res.findings.stream().anyMatch(f -> "GWS_2027_DIRECT_REST_ENDPOINT".equals(f.code)));
        assertTrue(res.findings.stream().anyMatch(f -> "GWS_2027_AGENT_LEGACY_SDK".equals(f.code)));
        assertTrue(res.findings.stream().anyMatch(f -> "GWS_2027_BROAD_OAUTH_SCOPE".equals(f.code)));
        assertTrue(res.findings.stream().anyMatch(f -> "GWS_2027_VECTOR_NO_30D_TTL".equals(f.code)));
        assertTrue(res.criticalCount >= 3);

        String md = GwsMcpMigrator.buildMarkdownReport(res);
        assertTrue(md.contains("prod_4PLpRylHKkJvatLkeJQiUX"));
        assertFalse(md.contains("useaitools.me"));
        assertFalse(md.contains("\u2014"));
        assertTrue(GwsMcpMigrator.buildScaffoldJson().contains("2592000"));
    }
}

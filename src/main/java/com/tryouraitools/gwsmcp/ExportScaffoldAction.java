package com.tryouraitools.gwsmcp;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ExportScaffoldAction extends AnAction implements DumbAware {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null || project.getBasePath() == null) return;
        Path root = Path.of(project.getBasePath());

        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Exporting Google Workspace MCP scaffold & SARIF", false) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                try {
                    GwsMcpMigrator.AuditResult res = GwsMcpMigrator.scanWorkspace(root);
                    Path outDir = root.resolve(".gws-mcp-migration");
                    Files.createDirectories(outDir);
                    String scaffold = GwsMcpMigrator.buildScaffoldJson();
                    String md = GwsMcpMigrator.buildMarkdownReport(res);
                    String sarif = GwsMcpMigrator.buildSarifJson(res);
                    Files.writeString(outDir.resolve("google-workspace-mcp-scaffold.json"), scaffold, StandardCharsets.UTF_8);
                    Files.writeString(outDir.resolve("migration-audit-report.md"), md, StandardCharsets.UTF_8);
                    Files.writeString(outDir.resolve("migration-audit.sarif.json"), sarif, StandardCharsets.UTF_8);
                    ApplicationManager.getApplication().invokeLater(() ->
                            GwsMcpToolWindowFactory.updateResults(
                                    project,
                                    "Exported .gws-mcp-migration/ scaffold, report & SARIF",
                                    md + "\n\n```json\n" + scaffold + "```"
                            ));
                } catch (Exception ex) {
                    ApplicationManager.getApplication().invokeLater(() ->
                            GwsMcpToolWindowFactory.updateResults(project, "Export error: " + ex.getMessage(), ex.toString()));
                }
            }
        });
    }
}

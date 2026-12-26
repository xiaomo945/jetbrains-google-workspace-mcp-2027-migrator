package com.tryouraitools.gwsmcp;

import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.ActionPlaces;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.actionSystem.ex.ActionUtil;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBPanel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import com.intellij.util.ui.JBUI;
import org.jetbrains.annotations.NotNull;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class GwsMcpToolWindowFactory implements ToolWindowFactory, DumbAware {

    private static final Map<Project, JTextArea> OUTPUT_BY_PROJECT = new ConcurrentHashMap<>();
    private static final Map<Project, JBLabel> STATUS_BY_PROJECT = new ConcurrentHashMap<>();

    public static void updateResults(Project project, String statusLine, String body) {
        if (project == null) return;
        JBLabel lbl = STATUS_BY_PROJECT.get(project);
        if (lbl != null) lbl.setText(statusLine);
        JTextArea area = OUTPUT_BY_PROJECT.get(project);
        if (area != null) {
            area.setText(body);
            area.setCaretPosition(0);
        }
    }

    @Override
    public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        JBPanel<?> root = new JBPanel<>(new BorderLayout(0, 8));
        root.setBorder(JBUI.Borders.empty(10));

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));

        JBLabel title = new JBLabel("Google Workspace MCP 2027 Migrator (Feb 1 Cutoff)");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
        top.add(title);
        top.add(Box.createVerticalStrut(4));

        JBLabel status = new JBLabel("Ready. Zero-upload Feb 1, 2027 REST, OAuth scope & 30d TTL scanner.");
        STATUS_BY_PROJECT.put(project, status);
        top.add(status);
        top.add(Box.createVerticalStrut(8));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        buttons.add(makeActionButton(project, "Audit Workspace", "com.tryouraitools.gwsmcp.ScanWorkspace"));
        buttons.add(makeActionButton(project, "Export Scaffold & SARIF", "com.tryouraitools.gwsmcp.ExportScaffold"));
        buttons.add(makeActionButton(project, "Toolkit Hub", "com.tryouraitools.gwsmcp.OpenToolkit"));
        buttons.add(makeActionButton(project, "Copy Expense Note", "com.tryouraitools.gwsmcp.CopyExpenseNote"));

        JButton packBtn = new JButton("Get $9 Compliance Pack");
        packBtn.addActionListener(e -> BrowserUtil.browse(GwsMcpMigrator.COMPLIANCE_PACK_9_URL));
        buttons.add(packBtn);

        top.add(buttons);
        root.add(top, BorderLayout.NORTH);

        JTextArea output = new JTextArea();
        output.setEditable(false);
        output.setLineWrap(true);
        output.setWrapStyleWord(true);
        output.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        output.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        output.setText(
                "Zero-upload Google Workspace MCP 2027 Migrator ready.\n\n" +
                "Checks (Feb 1, 2027 Addendum):\n" +
                "  - Direct gmail.googleapis.com / drive/v3 / calendar/v3 REST endpoints\n" +
                "  - Legacy googleapis / googleapiclient SDK calls in AI agent code\n" +
                "  - Broad mail.google.com & auth/drive OAuth scopes\n" +
                "  - Vector DB ingestion missing <=30-day TTL (2592000s)"
        );
        OUTPUT_BY_PROJECT.put(project, output);

        root.add(new JBScrollPane(output), BorderLayout.CENTER);
        Content content = ContentFactory.getInstance().createContent(root, "", false);
        toolWindow.getContentManager().addContent(content);
    }

    private static JButton makeActionButton(Project project, String label, String actionId) {
        JButton btn = new JButton(label);
        btn.addActionListener(e -> {
            AnAction action = ActionManager.getInstance().getAction(actionId);
            if (action != null) {
                DataContext ctx = dataId -> CommonDataKeys.PROJECT.is(dataId) ? project : null;
                ActionUtil.invokeAction(action, ctx, ActionPlaces.TOOLWINDOW_CONTENT, null, null);
            }
        });
        return btn;
    }
}

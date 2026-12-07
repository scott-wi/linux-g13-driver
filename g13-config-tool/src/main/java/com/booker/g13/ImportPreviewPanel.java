package com.booker.g13;

import java.awt.*;
import java.util.*;
import java.util.function.IntFunction;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;

/** Scrollable per-profile results with bounded, plain-text details on selection. */
final class ImportPreviewPanel extends JPanel {
    final JComboBox<ProfileBatchImporter.Duplicates> duplicates = new JComboBox<>(ProfileBatchImporter.Duplicates.values());
    final JTable table;
    final JTextArea details = new JTextArea(10, 72);

    ImportPreviewPanel(ProfileBatchImporter.Plan plan, Set<String> existingGuids) {
        this(plan.entries(), statuses(plan, existingGuids), index -> plan.entries().get(index).details());
        JPanel policy = new JPanel(new BorderLayout(8, 8));
        policy.add(new JLabel("Reimport policy"), BorderLayout.WEST);
        policy.add(duplicates, BorderLayout.CENTER);
        policy.add(new JLabel("Copies receive unique names. Existing profiles are never overwritten."), BorderLayout.SOUTH);
        add(policy, BorderLayout.NORTH);
    }

    ImportPreviewPanel(ProfileBatchImporter.Report report) {
        this(report.outcomes().stream().map(ProfileBatchImporter.Outcome::entry).toList(),
                index -> report.outcomes().get(index).status().toString(),
                index -> ProfileBatchImporter.shortText(report.outcomes().get(index).message(), 2048)
                        + "\n\n" + report.outcomes().get(index).entry().details());
    }

    private ImportPreviewPanel(java.util.List<ProfileBatchImporter.Entry> entries,
                               IntFunction<String> status, IntFunction<String> detail) {
        super(new BorderLayout(8, 8));
        table = new JTable(new AbstractTableModel() {
            private final String[] columns = {"File", "Profile", "Status"};
            @Override public int getRowCount() { return entries.size(); }
            @Override public int getColumnCount() { return columns.length; }
            @Override public String getColumnName(int column) { return columns[column]; }
            @Override public Object getValueAt(int row, int column) {
                var entry = entries.get(row);
                return switch (column) {
                    case 0 -> ProfileBatchImporter.shortText(entry.source().getFileName().toString(), 160);
                    case 1 -> ProfileBatchImporter.shortText(entry.name(), 80);
                    default -> status.apply(row);
                };
            }
        });
        var renderer = new javax.swing.table.DefaultTableCellRenderer();
        renderer.putClientProperty("html.disable", true);
        table.setDefaultRenderer(Object.class, renderer);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        details.setEditable(false); details.setLineWrap(true); details.setWrapStyleWord(true);
        table.getSelectionModel().addListSelectionListener(event -> {
            int row = table.getSelectedRow();
            details.setText(row < 0 ? "" : detail.apply(row)); details.setCaretPosition(0);
        });
        JScrollPane rows = new JScrollPane(table);
        rows.setColumnHeaderView(table.getTableHeader());
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, rows, new JScrollPane(details));
        split.setResizeWeight(0.5); split.setPreferredSize(new Dimension(760, 480));
        add(split, BorderLayout.CENTER);
        if (!entries.isEmpty()) table.setRowSelectionInterval(0, 0);
    }

    ProfileBatchImporter.Duplicates policy() { return (ProfileBatchImporter.Duplicates) duplicates.getSelectedItem(); }

    private static IntFunction<String> statuses(ProfileBatchImporter.Plan plan, Set<String> existingGuids) {
        Set<String> seen = new HashSet<>(existingGuids);
        java.util.List<String> statuses = new ArrayList<>();
        for (var entry : plan.entries()) statuses.add(!entry.ready() ? "Cannot import"
                : !entry.guid().isBlank() && !seen.add(entry.guid()) ? "Repeated Windows profile" : "Ready");
        return statuses::get;
    }
}

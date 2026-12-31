package com.booker.g13;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FlowLayout;
import com.booker.g13.EditorButton.Glyph;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.GridLayout;
import java.awt.GraphicsEnvironment;
import java.awt.datatransfer.Transferable;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Properties;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * A JPanel for creating, editing, and managing macros.
 * It provides a UI to select a macro, view/edit its sequence of key presses,
 * and record new sequences.
 */
public class MacroEditorPanel extends JPanel {
    private boolean draftMode;
    private final java.util.Set<Integer> recordedHeld = new java.util.LinkedHashSet<>();
    public void editDraft(Properties draft) {
        draftMode = true;
        setMacros(new Properties[]{draft});
        remove(header);
        add(macroType, BorderLayout.NORTH);
        setBorder(null);
        saveTextButton.getParent().remove(saveTextButton);
    }
    public void commitDraft() {
        if (captureMode) throw new IllegalArgumentException("Stop recording before saving the command.");
        if (!finishDelay()) throw new IllegalArgumentException("Enter a delay from 0 to 60000 ms.");
        Properties draft = (Properties) macroSelectionBox.getSelectedItem();
        if (isTextMacro()) {
            try { characterDelay.commitEdit(); }
            catch (java.text.ParseException error) { throw new IllegalArgumentException("Enter a valid character delay."); }
            int delay = (Integer) characterDelay.getValue();
            draft.setProperty("text", textEditor.getText());
            draft.setProperty("characterDelay", "" + delay);
            draft.setProperty("sequence", TextMacroCodec.sequence(textEditor.getText(), delay));
        } else {
            draft.setProperty("sequence", java.util.Collections.list(listModel.elements()).stream().collect(java.util.stream.Collectors.joining(",")));
        }
    }
    private void persistMacro(int id, Properties macro) throws java.io.IOException {
        if (!draftMode) Configs.saveMacro(id, macro);
    }


	private static final long serialVersionUID = 1L;

    private final JPanel header = new JPanel(new BorderLayout(0, 8));

	// --- UI Components ---
	private final JComboBox<Properties> macroSelectionBox = new JComboBox<>();
	private final DefaultListModel<String> listModel = new DefaultListModel<>();
	private final JList<String> macroList = new JList<>(listModel);
    private final MacroStepCellRenderer stepRenderer = new MacroStepCellRenderer();
    private final JTextField delayValue = new JTextField(6);
    private static final String DELAY_ERROR = "Enter 0–60000 ms";
    private final JLabel delayUnit = new JLabel("ms");
    private final JPanel delayEditor = new JPanel(new BorderLayout(6, 0));
    private int editingDelay = -1;
    private int[] selectionBeforeInsert;

	private final JTextField nameText = new JTextField();
	final JComboBox<String> macroType = new JComboBox<>(new String[]{"Keystrokes", "Text"});
	private final JTextArea textEditor = new JTextArea();
	private final JSpinner characterDelay = new JSpinner(new SpinnerNumberModel(0, 0, 60000, 1));
	private final JButton saveTextButton = new JButton("Save text");
	private final JPanel editorCards = new JPanel(new CardLayout());
	private final JPanel controlCards = new JPanel(new CardLayout());
	private final JButton addEventButton = new EditorButton("Add event…", Glyph.ADD);
	private final JButton addDelayButton = EditorButton.tool(Glyph.DELAY, "Add delay");
	private final JCheckBox captureDelays = new JCheckBox("Record delays", true);
	private final JButton editButton = EditorButton.tool(Glyph.EDIT, "Edit delay");
	private final JButton deleteButton = EditorButton.tool(Glyph.DELETE, "Delete step");
	private final JButton recordButton = new EditorButton("Clear and record", Glyph.RECORD);
	
	// --- State Variables ---
	private volatile boolean loadingData = false; // Flag to prevent listeners firing during data load.
	private volatile boolean captureMode = false; // Flag to indicate if we are currently recording a macro.
	private long lastCapture = 0; // Timestamp of the last key event for calculating delays.

	/**
	 * Constructs the MacroEditorPanel, setting up its UI and listeners.
	 */
	public MacroEditorPanel(){
		setLayout(new BorderLayout(0, 10));
		setBorder(UiTheme.sectionBorder("Macro editor"));
		
		setupUI();
        attachListeners();

        // Initially disable components until a macro is selected.
        setComponentStates(false);
	}
    
    /**
     * Creates and arranges all UI components within the panel.
     */
    private void setupUI() {
		header.add(macroSelectionBox, BorderLayout.NORTH);

		final JPanel metadata = new JPanel(new GridLayout(0, 1, 0, 8));
		final JPanel namePanel = new JPanel(new BorderLayout(10, 0));
		namePanel.add(new JLabel("Name"), BorderLayout.WEST);
		namePanel.add(nameText, BorderLayout.CENTER);
		metadata.add(namePanel);
		final JPanel typePanel = new JPanel(new BorderLayout(10, 0));
		typePanel.add(new JLabel("Macro type"), BorderLayout.WEST);
		typePanel.add(macroType, BorderLayout.CENTER);
		metadata.add(typePanel);
		header.add(metadata, BorderLayout.SOUTH);

		add(header, BorderLayout.NORTH);
		macroList.setFixedCellHeight(Math.max(30, macroList.getFontMetrics(macroList.getFont()).getHeight() + 10));
        macroList.setVisibleRowCount(10);
        editorCards.add(editorScroll(macroList), "keys");
        textEditor.setLineWrap(true);
        textEditor.setWrapStyleWord(true);
        textEditor.setMargin(new java.awt.Insets(10, 12, 10, 12));
        textEditor.setToolTipText("Text is typed as US-keyboard input; newline sends Enter");
        editorCards.add(editorScroll(textEditor), "text");

        JPanel events = new JPanel(new FlowLayout(FlowLayout.LEADING, 2, 0));
        events.add(addEventButton);
        events.add(addDelayButton);
        events.add(editButton);
        events.add(deleteButton);
        macroList.getAccessibleContext().setAccessibleName("Macro events");
        editButton.setToolTipText("Edit selected delay (F2)");
        deleteButton.setToolTipText("Delete selected steps (Delete)");
        recordButton.setToolTipText("Clear all steps and start recording");
        JPanel recording = new JPanel(new BorderLayout(8, 0));
        recording.add(captureDelays, BorderLayout.WEST);
        recording.add(recordButton, BorderLayout.EAST);
        JPanel toolbar = new JPanel(new BorderLayout(8, 0));
        toolbar.add(events, BorderLayout.WEST);
        toolbar.add(recording, BorderLayout.EAST);
        controlCards.add(toolbar, "keys");

        JPanel textControls = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        textControls.add(new JLabel("Character delay (ms)"));
        EditorStyle.field(characterDelay);
        textControls.add(characterDelay);
        textControls.add(saveTextButton);
        controlCards.add(textControls, "text");
        JPanel body = new JPanel(new BorderLayout(0, 8));
        body.add(controlCards, BorderLayout.NORTH);
        body.add(editorCards, BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);
    }

    private static JScrollPane editorScroll(JComponent editor) {
        JScrollPane scroll = new JScrollPane(editor);
        EditorStyle.verticalScroll(scroll);
        scroll.setBorder(BorderFactory.createLineBorder(UIManager.getColor("Separator.foreground")));
        scroll.getViewport().setBackground(editor.getBackground());
        return scroll;
    }

    /**
     * Attaches all necessary event listeners to the UI components.
     */
    private void attachListeners() {
        editButton.addActionListener(e -> edit());
        deleteButton.addActionListener(e -> delete());
        addEventButton.addActionListener(e -> {
            int afterStep = macroList.getMaxSelectionIndex() + 1;
            insertSteps(MacroEventPanel.showDialog(this, afterStep));
        });
        addDelayButton.addActionListener(e -> addDelay());
        recordButton.addActionListener(e -> startStopRecording());
		saveTextButton.addActionListener(e -> saveTextMacro());
		macroType.addActionListener(e -> changeMacroType());

        macroSelectionBox.addActionListener(e -> selectMacro());
        macroList.setCellRenderer(stepRenderer);
        macroList.setDropMode(DropMode.INSERT);
        macroList.setTransferHandler(new StepTransferHandler());
        setupDelayEditor();
        macroList.registerKeyboardAction(e -> deleteButton.doClick(0), KeyStroke.getKeyStroke("DELETE"), WHEN_FOCUSED);
        macroList.registerKeyboardAction(e -> editButton.doClick(0), KeyStroke.getKeyStroke("F2"), WHEN_FOCUSED);

        macroList.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e) || !editButton.isEnabled() || e.isShiftDown() || e.isControlDown()) return;
                int row = macroList.getSelectedIndex();
                var bounds = macroList.getCellBounds(row, row);
                if (bounds == null || !bounds.contains(e.getPoint())) return;
                int x = e.getX() - bounds.x - stepRenderer.valueOffset();
                if (e.getClickCount() == 2 || (x >= 0 && x < delayValue.getPreferredSize().width)) edit();
            }
        });

        // Update button states based on list selection.
        macroList.getSelectionModel().addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) return;
            updateButtonStates();
        });
        
        // Listener to indicate that the macro name has been changed but not saved.
        nameText.getDocument().addDocumentListener(new DocumentListener() {
			@Override public void changedUpdate(DocumentEvent e) { updateNameColor(); }
			@Override public void insertUpdate(DocumentEvent e) { updateNameColor(); }
			@Override public void removeUpdate(DocumentEvent e) { updateNameColor(); }
			private void updateNameColor() {
				// Change text color to red to signify unsaved changes.
				nameText.setForeground(loadingData ? UIManager.getColor("TextField.foreground") : UiTheme.warning());
			}
		});

        // Save the macro name when the user presses Enter.
        nameText.addActionListener(e -> {
			nameText.setForeground(UIManager.getColor("TextField.foreground"));
			saveCurrentMacro();
			macroSelectionBox.repaint(); // Repaint to show the new name in the combo box.
		});

		recordButton.addKeyListener(new KeyAdapter() {
			@Override public void keyPressed(KeyEvent event) { recordKey(event, true); }
			@Override public void keyReleased(KeyEvent event) { recordKey(event, false); }
			@Override public void keyTyped(KeyEvent event) {
				if (captureMode) event.consume();
			}
		});
		recordButton.addFocusListener(new FocusAdapter() {
			@Override public void focusLost(FocusEvent event) {
				if (captureMode) startStopRecording();
			}
		});
    }

	private void recordKey(KeyEvent event, boolean pressed) {
		if (!captureMode) return;
		// Keep Space and dialog shortcuts from activating controls during capture.
		event.consume();
		int code = JavaToLinuxKeymapping.keyEventToCCode(event);
		if (code <= 0) return;
		boolean changed = pressed ? recordedHeld.add(code) : recordedHeld.remove(code);
		if (!changed) return;
		if (lastCapture != 0 && captureDelays.isSelected()) {
			listModel.addElement("d." + (event.getWhen() - lastCapture));
		}
		lastCapture = event.getWhen();
		listModel.addElement((pressed ? "kd." : "ku.") + code);
	}

    /**
     * Updates the enabled state of the 'Edit' and 'Delete' buttons
     * based on the current selection in the macro step list.
     */
    private void updateButtonStates() {
        boolean canModify = canEditSteps();
        int[] selectedIndices = macroList.getSelectedIndices();
        boolean selectionExists = selectedIndices.length > 0;

        deleteButton.setEnabled(selectionExists && canModify);
        
        boolean singleSelection = selectedIndices.length == 1;
        // The 'edit' button only works for delay steps.
        boolean isDelay = singleSelection && listModel.getElementAt(selectedIndices[0]).startsWith("d.");
        editButton.setEnabled(singleSelection && isDelay && canModify);
    }
    
    /**
     * A helper to enable or disable a set of components all at once.
     * @param enabled The desired enabled state.
     */
    private void setComponentStates(boolean enabled) {
		boolean editable = enabled && canModifyMacro();
		boolean text = isTextMacro();
		macroSelectionBox.setEnabled(!captureMode);
		nameText.setEnabled(!captureMode);
		nameText.setEditable(editable);
		macroType.setEnabled(editable);
		macroList.setEnabled(enabled && !text);
        if (!GraphicsEnvironment.isHeadless()) macroList.setDragEnabled(editable && !text);
		addEventButton.setEnabled(editable && !text);
		addDelayButton.setEnabled(editable && !text);
		captureDelays.setEnabled(editable && !text);
		textEditor.setEnabled(enabled && text);
		textEditor.setEditable(editable && text);
		characterDelay.setEnabled(editable && text);
		saveTextButton.setEnabled(editable && text);
		recordButton.setEnabled(captureMode || (editable && !text));
		recordButton.setFocusTraversalKeysEnabled(!captureMode);
		updateButtonStates();
    }

	/**
	 * Checks if the currently selected macro can be modified.
	 * Default macros (first N macros) are read-only.
	 * @return true if the macro is user-definable and can be modified, false otherwise.
	 */
	private boolean canModifyMacro() {
		return draftMode || macroSelectionBox.getSelectedIndex() >= (Configs.getConfigDir().equals(Configs.getRootDir()) ? Configs.DEFAULT_MACROS_COUNT : 0);
	}

	private boolean isTextMacro() {
		Object selected = macroSelectionBox.getSelectedItem();
		return selected instanceof Properties properties && "text".equals(properties.getProperty("type"));
	}

	/**
	 * Toggles the macro recording mode on and off.
	 */
	public void startStopRecording() {
        if (!finishDelay()) return;
		captureMode = !captureMode;
        // Disable most components during recording.
        setComponentStates(!captureMode && canModifyMacro());
		
		if (captureMode) {
			recordButton.setText("Stop recording");
            recordButton.setIcon(Glyph.STOP);
            recordButton.setToolTipText("Stop recording");
			listModel.removeAllElements(); // Clear the previous sequence.
			lastCapture = 0;
            recordedHeld.clear();
			recordButton.requestFocusInWindow();
		} else {
            for (int code : recordedHeld) listModel.addElement("ku." + code);
            recordedHeld.clear();
			recordButton.setText("Clear and record");
            recordButton.setIcon(Glyph.RECORD);
            recordButton.setToolTipText("Clear all steps and start recording");
			saveCurrentMacro();
		}
	}

	/**
	 * Deletes the selected steps from the macro sequence list.
	 */
	public void delete() {
        if (!deleteButton.isEnabled() || !finishDelay()) return;
        int[] indices = macroList.getSelectedIndices();
        if (indices == null || indices.length == 0) return;

        // Iterate backwards when removing items to avoid index shifting issues.
        for (int i = indices.length - 1; i >= 0; i--) {
            listModel.removeElementAt(indices[i]);
        }
		saveCurrentMacro();
    }
	
    private boolean canEditSteps() {
        return !loadingData && !captureMode && !isTextMacro() && canModifyMacro();
    }

    /** Swing handles drag gestures, the insertion line and scrolling. Only the source list accepts its drag. */
    private final class StepTransferHandler extends TransferHandler {
        private boolean dragging;

        StepTransferHandler() {
            super("selectedValuesList");
        }

        @Override public int getSourceActions(JComponent source) {
            return canEditSteps() ? MOVE : NONE;
        }

        @Override public void exportAsDrag(JComponent source, InputEvent event, int action) {
            if (!canEditSteps() || !finishDelay()) return;
            dragging = true;
            super.exportAsDrag(source, event, MOVE);
        }

        @Override public boolean canImport(TransferSupport drop) {
            return dragging && drop.isDrop() && drop.getComponent() == macroList && canEditSteps()
                    && drop.getDropLocation() instanceof JList.DropLocation location && location.isInsert();
        }

        @Override public boolean importData(TransferSupport drop) {
            if (!canImport(drop)) return false;
            return moveSteps(((JList.DropLocation) drop.getDropLocation()).getIndex());
        }

        @Override protected void exportDone(JComponent source, Transferable data, int action) {
            dragging = false;
        }
    }

    boolean moveSteps(int position) {
        if (!canEditSteps() || position < 0 || position > listModel.size() || !finishDelay()) return false;
        int[] rows = macroList.getSelectedIndices();
        if (rows.length == 0) return false;

        // The drop index is measured before removal. Each selected row above it shifts it up by one.
        int target = position;
        var steps = new ArrayList<String>(rows.length);
        for (int row : rows) {
            if (row < position) target--;
            steps.add(listModel.get(row));
        }
        int last = target + rows.length - 1;
        if (rows[0] == target && rows[rows.length - 1] == last) return false;

        macroList.setValueIsAdjusting(true);
        try {
            for (int i = rows.length - 1; i >= 0; i--) listModel.remove(rows[i]);
            listModel.addAll(target, steps);
            macroList.setSelectionInterval(target, last);
        } finally {
            macroList.setValueIsAdjusting(false);
        }
        macroList.ensureIndexIsVisible(target);
        saveCurrentMacro();
        return true;
    }

    private void setupDelayEditor() {
        delayValue.getAccessibleContext().setAccessibleName("Delay in milliseconds");
        delayValue.setFont(macroList.getFont().deriveFont(Font.BOLD));
        delayValue.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.outline()),
                BorderFactory.createEmptyBorder(3, 6, 3, 6)));
        delayEditor.add(delayValue, BorderLayout.WEST);
        delayEditor.add(delayUnit, BorderLayout.CENTER);
        delayUnit.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 8));
        delayEditor.setBackground(macroList.getSelectionBackground());
        delayEditor.setVisible(false);
        // The list owns the editor, so it scrolls with the selected row.
        macroList.add(delayEditor, 0);
        delayValue.addActionListener(event -> {
            if (finishDelay()) macroList.requestFocusInWindow();
        });
        delayValue.registerKeyboardAction(event -> {
            closeDelay(true);
            macroList.requestFocusInWindow();
        }, KeyStroke.getKeyStroke("ESCAPE"), WHEN_FOCUSED);
        delayValue.setInputVerifier(new InputVerifier() {
            @Override public boolean verify(JComponent input) { return delayMillis() >= 0; }
            @Override public boolean shouldYieldFocus(JComponent input, JComponent target) {
                return finishDelay();
            }
        });
    }

    public void edit() {
        if (!editButton.isEnabled() || !finishDelay()) return;
        beginDelay();
    }

    private void beginDelay() {
        editingDelay = macroList.getSelectedIndex();
        delayValue.setText(listModel.get(editingDelay).substring(2));
        delayUnit.setText("ms");
        delayUnit.setForeground(macroList.getSelectionForeground());
        macroList.ensureIndexIsVisible(editingDelay);
        var row = macroList.getCellBounds(editingDelay, editingDelay);
        int offset = stepRenderer.valueOffset();
        int height = delayEditor.getPreferredSize().height;
        int width = delayValue.getPreferredSize().width + delayUnit.getFontMetrics(delayUnit.getFont()).stringWidth(DELAY_ERROR) + 20;
        delayEditor.setBounds(row.x + offset, row.y + (row.height - height) / 2, width, height);
        delayEditor.doLayout();
        delayEditor.setVisible(true);
        delayValue.selectAll();
        SwingUtilities.invokeLater(() -> {
            if (editingDelay >= 0) delayValue.requestFocusInWindow();
        });
    }

    private int delayMillis() {
        try {
            int ms = Integer.parseInt(delayValue.getText().strip());
            return ms >= 0 && ms <= 60000 ? ms : -1;
        } catch (NumberFormatException invalid) {
            return -1;
        }
    }

    boolean finishDelay() {
        if (editingDelay < 0) return true;
        int ms = delayMillis();
        if (ms < 0) {
            delayUnit.setText(DELAY_ERROR);
            delayValue.selectAll();
            delayValue.requestFocusInWindow();
            return false;
        }
        listModel.set(editingDelay, "d." + ms);
        closeDelay(false);
        saveCurrentMacro();
        return true;
    }

    private void closeDelay(boolean cancel) {
        int row = editingDelay;
        editingDelay = -1;
        delayEditor.setVisible(false);
        if (cancel && selectionBeforeInsert != null) {
            listModel.remove(row);
            macroList.setSelectedIndices(selectionBeforeInsert);
        }
        selectionBeforeInsert = null;
    }

	void insertSteps(java.util.List<String> steps) {
		if (steps.isEmpty() || !addEventButton.isEnabled() || !finishDelay()) return;
		int selected = macroList.getMaxSelectionIndex();
		int position = selected < 0 ? listModel.size() : selected + 1;
		listModel.addAll(position, steps);
		int last = position + steps.size() - 1;
		macroList.setSelectedIndex(last);
		macroList.ensureIndexIsVisible(last);
		saveCurrentMacro();
	}

    public void addDelay() {
        if (!addDelayButton.isEnabled() || !finishDelay()) return;
        int selected = macroList.getMaxSelectionIndex();
        int index = selected < 0 ? listModel.size() : selected + 1;
        selectionBeforeInsert = macroList.getSelectedIndices();
        listModel.add(index, "d.100");
        macroList.setSelectedIndex(index);
        beginDelay();
    }

	/**
	 * Populates the macro selection combo box.
	 * @param macros An array of Properties, each representing a macro.
	 */
	public boolean isRecording() { return captureMode; }

	public void setMacros(final Properties[] macros) {
        loadingData = true;
        macroSelectionBox.setRenderer(new MacroListCellRenderer());
		macroSelectionBox.removeAllItems();
		for (final Properties properties : macros) {
			macroSelectionBox.addItem(properties);
		}
        if (macroSelectionBox.getItemCount() > 0) {
		    macroSelectionBox.setSelectedIndex(0);
        }
        loadingData = false;
        selectMacro(); // Load the first macro by default.
	}
	
	/**
	 * Loads the data of the currently selected macro from the combo box into the UI controls.
	 */
	private void selectMacro() {
		if (loadingData || macroSelectionBox.getSelectedItem() == null) return;
        loadingData = true;

        closeDelay(false);
		listModel.clear();
		
		final Properties macro = (Properties)macroSelectionBox.getSelectedItem();
		nameText.setText(macro.getProperty("name", ""));
		boolean text = "text".equals(macro.getProperty("type"));
		macroType.setSelectedIndex(text ? 1 : 0);
		textEditor.setText(macro.getProperty("text", ""));
		try { characterDelay.setValue(Integer.parseInt(macro.getProperty("characterDelay", "0"))); }
		catch (NumberFormatException error) { characterDelay.setValue(0); }
		((CardLayout) editorCards.getLayout()).show(editorCards, text ? "text" : "keys");
		((CardLayout) controlCards.getLayout()).show(controlCards, text ? "text" : "keys");

		
		final String sequence = macro.getProperty("sequence", "");
		if (!sequence.isEmpty()) {
            // Split the sequence string into individual steps and add them to the list.
			for (String token : sequence.split(",")) {
                listModel.addElement(token);
            }
        }
		
		loadingData = false;
        nameText.setForeground(UIManager.getColor("TextField.foreground"));
		setComponentStates(!captureMode);
	}

	private void changeMacroType() {
		if (loadingData || !canModifyMacro()) return;
		Properties macro = (Properties) macroSelectionBox.getSelectedItem();
		if (macroType.getSelectedIndex() == 1) {
			macro.setProperty("type", "text");
			macro.setProperty("text", "");
			macro.setProperty("characterDelay", "0");
			macro.setProperty("sequence", "");
		} else {
			macro.remove("type");
			macro.remove("text");
			macro.remove("characterDelay");
			macro.setProperty("sequence", "");
		}
		try { persistMacro(macroSelectionBox.getSelectedIndex(), macro); }
		catch (Exception error) { showSaveError(error); }
		selectMacro();
	}

	private void saveCurrentMacro() {
		if (isTextMacro()) saveTextMacro();
		else saveMacro();
	}

	private void saveTextMacro() {
		if (loadingData || !canModifyMacro() || !isTextMacro()) return;
		int id = macroSelectionBox.getSelectedIndex();
		Properties macro = (Properties) macroSelectionBox.getSelectedItem();
		try {
			int delay = (Integer) characterDelay.getValue();
			macro.setProperty("name", nameText.getText());
			macro.setProperty("type", "text");
			macro.setProperty("text", textEditor.getText());
			macro.setProperty("characterDelay", Integer.toString(delay));
			macro.setProperty("sequence", TextMacroCodec.sequence(textEditor.getText(), delay));
			persistMacro(id, macro);
            firePropertyChange("macroSaved", false, true);
			nameText.setForeground(UIManager.getColor("TextField.foreground"));
			macroSelectionBox.repaint();
		} catch (Exception error) { showSaveError(error); }
	}
	
	/**
	 * Saves the current state of the macro (name and sequence) to its properties file.
	 */
	private void saveMacro() {
        if (loadingData || !canModifyMacro()) return;
		final int id = macroSelectionBox.getSelectedIndex();
		if (id == -1) return;

		final Properties macro = (Properties)macroSelectionBox.getSelectedItem();
		macro.setProperty("name", nameText.getText());
		
        // Reconstruct the sequence string from the list model.
		final StringBuilder buf = new StringBuilder();
		for (int i = 0; i < listModel.getSize(); i++) {
			if (i > 0) {
				buf.append(",");
			}
			buf.append(listModel.getElementAt(i));
		}
		macro.setProperty("sequence", buf.toString());
		
		// Persist the changes.
		try {
			persistMacro(id, macro);
            firePropertyChange("macroSaved", false, true);
		} catch (Exception e) {
			showSaveError(e);
		}
	}

	private void showSaveError(Exception error) {
		error.printStackTrace();
		JOptionPane.showMessageDialog(this, "Could not save macro: " + error.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
	}
    
    private static final class MacroStepCellRenderer extends JPanel implements ListCellRenderer<String> {
        private final JPanel prefix = new JPanel(new BorderLayout(16, 0));
        private final JLabel number = new JLabel("", SwingConstants.RIGHT);
        private final JLabel kind = new JLabel();
        private final JLabel detail = new JLabel();

        MacroStepCellRenderer() {
            super(new BorderLayout(14, 0));
            prefix.setOpaque(false);
            number.setPreferredSize(new Dimension(number.getFontMetrics(number.getFont()).stringWidth("00000") + 8, 22));
            kind.setIconTextGap(8);
            kind.setPreferredSize(new Dimension(kind.getFontMetrics(kind.getFont()).stringWidth("Release") + 40, 22));
            prefix.add(number, BorderLayout.WEST);
            prefix.add(kind, BorderLayout.CENTER);
            add(prefix, BorderLayout.WEST);
            add(detail, BorderLayout.CENTER);
            detail.setFont(detail.getFont().deriveFont(Font.BOLD));
        }

        int valueOffset() {
            return getInsets().left + prefix.getPreferredSize().width + ((BorderLayout)getLayout()).getHgap();
        }

        @Override public Component getListCellRendererComponent(JList<? extends String> list, String step,
                int index, boolean selected, boolean focused) {
            setBackground(selected ? list.getSelectionBackground() : list.getBackground());
            Color foreground = selected ? list.getSelectionForeground() : list.getForeground();
            number.setForeground(selected ? foreground : UiTheme.muted());
            number.setText(String.valueOf(index + 1));
            detail.setForeground(foreground);
            kind.setForeground(selected ? foreground : UiTheme.accent());
            setBorder(focused ? BorderFactory.createLineBorder(UiTheme.outline()) : BorderFactory.createEmptyBorder(1, 1, 1, 1));
            try {
                String[] parts = step.split("\\.", 2);
                if (parts.length != 2) {
                    event(null, "", step);
                    return this;
                }
                int code = Integer.parseInt(parts[1]);
                switch (parts[0]) {
                    case "kd" -> event(Glyph.PRESS, "Press", JavaToLinuxKeymapping.cKeyCodeToString(code));
                    case "ku" -> event(Glyph.RELEASE, "Release", JavaToLinuxKeymapping.cKeyCodeToString(code));
                    case "d" -> {
                        if (!selected) kind.setForeground(UiTheme.muted());
                        event(Glyph.DELAY, "Delay", code + " ms");
                    }
                    case "wv" -> event(Glyph.SCROLL, "Scroll", code > 0 ? "Up" : "Down");
                    case "wh" -> event(Glyph.SCROLL, "Scroll", code > 0 ? "Right" : "Left");
                    default -> event(null, "", step);
                }
            } catch (NumberFormatException invalid) {
                event(null, "", step);
            }
            getAccessibleContext().setAccessibleName(number.getText() + " " + kind.getText() + " " + detail.getText());
            return this;
        }

        private void event(Glyph icon, String action, String value) {
            kind.setIcon(icon);
            kind.setText(action);
            detail.setText(value);
        }
    }
}

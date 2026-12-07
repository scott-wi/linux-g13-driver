package com.booker.g13;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.GridLayout;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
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
        macroSelectionBox.getParent().remove(macroSelectionBox);
        nameText.getParent().getParent().remove(nameText.getParent());
        saveTextButton.getParent().remove(saveTextButton);
    }
    public void commitDraft() {
        if (captureMode) throw new IllegalArgumentException("Stop recording before saving the command.");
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

	// --- Icons for the macro step list ---
	private static final ImageIcon UP_ICON = ImageIconHelper.loadEmbeddedImage("/com/booker/g13/images/up.png", 16, 16);
	private static final ImageIcon DOWN_ICON = ImageIconHelper.loadEmbeddedImage("/com/booker/g13/images/down.png", 16, 16);
	private static final ImageIcon DELAY_ICON = ImageIconHelper.loadEmbeddedImage("/com/booker/g13/images/pause.png", 16, 16);

	// --- UI Components ---
	private final JComboBox<Properties> macroSelectionBox = new JComboBox<>();
	private final DefaultListModel<String> listModel = new DefaultListModel<>();
	private final JList<String> macroList = new JList<>(listModel);
	private final JTextField nameText = new JTextField();
	private final JComboBox<String> macroType = new JComboBox<>(new String[]{"Keystrokes", "Text"});
	private final JTextArea textEditor = new JTextArea();
	private final JSpinner characterDelay = new JSpinner(new SpinnerNumberModel(0, 0, 60000, 1));
	private final JButton saveTextButton = new JButton("Save text");
	private final JPanel editorCards = new JPanel(new CardLayout());
	private final JPanel controlCards = new JPanel(new CardLayout());
	private final JButton addDelayButton = new JButton("Add delay");
	private final JCheckBox captureDelays = new JCheckBox("Record delays", true);
	private final JButton editButton = new JButton("Edit delay");
	private final JButton deleteButton = new JButton("Delete step");
	private final JButton recordButton = new JButton("Clear and record");
	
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
        final JPanel northPanel = new JPanel(new BorderLayout(0, 8));
		northPanel.add(macroSelectionBox, BorderLayout.NORTH);

		final JPanel metadata = new JPanel(new GridLayout(0, 1, 0, 8));
		final JPanel namePanel = new JPanel(new BorderLayout(10, 0));
		namePanel.add(new JLabel("Name"), BorderLayout.WEST);
		namePanel.add(nameText, BorderLayout.CENTER);
		metadata.add(namePanel);
		final JPanel typePanel = new JPanel(new BorderLayout(10, 0));
		typePanel.add(new JLabel("Macro type"), BorderLayout.WEST);
		typePanel.add(macroType, BorderLayout.CENTER);
		metadata.add(typePanel);
		northPanel.add(metadata, BorderLayout.SOUTH);

		add(northPanel, BorderLayout.NORTH);
		editorCards.add(new JScrollPane(macroList), "keys");
		textEditor.setLineWrap(true);
		textEditor.setWrapStyleWord(true);
		textEditor.setToolTipText("Text is typed as US-keyboard input; newline sends Enter");
		editorCards.add(new JScrollPane(textEditor), "text");
		add(editorCards, BorderLayout.CENTER);

		final JPanel controls = new JPanel(new GridLayout(0, 1, 0, 8));
		controls.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
		final JPanel tmp1 = new JPanel(new GridLayout(1, 2, 8, 0));
		tmp1.add(captureDelays);
		tmp1.add(addDelayButton);
		controls.add(tmp1);

		final JPanel tmp2 = new JPanel(new GridLayout(1, 2, 8, 0));
		tmp2.add(editButton);
		tmp2.add(deleteButton);
		controls.add(tmp2);

		// Disable focus traversal to capture all key events on the button itself.
		recordButton.setFocusTraversalKeysEnabled(false);
		controls.add(recordButton);

		controlCards.add(controls, "keys");
		final JPanel textControls = new JPanel(new BorderLayout());
		final JPanel textControlRow = new JPanel(new BorderLayout(8, 0));
		final JPanel delayPanel = new JPanel(new BorderLayout(8, 0));
		delayPanel.add(new JLabel("Character delay (ms)"), BorderLayout.WEST);
		delayPanel.add(characterDelay, BorderLayout.CENTER);
		textControlRow.add(delayPanel, BorderLayout.CENTER);
		textControlRow.add(saveTextButton, BorderLayout.EAST);
		textControls.add(textControlRow, BorderLayout.NORTH);
		controlCards.add(textControls, "text");
		add(controlCards, BorderLayout.SOUTH);
    }

    /**
     * Attaches all necessary event listeners to the UI components.
     */
    private void attachListeners() {
        editButton.addActionListener(e -> edit());
        deleteButton.addActionListener(e -> delete());
        addDelayButton.addActionListener(e -> addDelay());
        recordButton.addActionListener(e -> startStopRecording());
		saveTextButton.addActionListener(e -> saveTextMacro());
		macroType.addActionListener(e -> changeMacroType());

        macroSelectionBox.addActionListener(e -> selectMacro());
        macroList.setCellRenderer(new MacroStepCellRenderer());

        // Add a listener for double-clicking list items to edit them.
        macroList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() > 1) {
                    edit();
                }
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

        // The master KeyListener for capturing macro events.
        KeyListener keyListener = new KeyListener() {
			@Override
			public void keyPressed(KeyEvent event) {
				if (!captureMode) return;
                if (!recordedHeld.add(JavaToLinuxKeymapping.keyEventToCCode(event))) return;
				// If recording delays, add a delay step before the key down event.
				if (lastCapture != 0 && captureDelays.isSelected()) {
					listModel.addElement("d." + (event.getWhen() - lastCapture));
				}
				lastCapture = event.getWhen();
				listModel.addElement("kd." + JavaToLinuxKeymapping.keyEventToCCode(event));
			}

			@Override
			public void keyReleased(KeyEvent event) {
				if (!captureMode) return;
                if (!recordedHeld.remove(JavaToLinuxKeymapping.keyEventToCCode(event))) return;
				// If recording delays, add a delay step before the key up event.
				if (lastCapture != 0 && captureDelays.isSelected()) {
					listModel.addElement("d." + (event.getWhen() - lastCapture));
				}
				lastCapture = event.getWhen();
				listModel.addElement("ku." + JavaToLinuxKeymapping.keyEventToCCode(event));
			}
			@Override public void keyTyped(KeyEvent e) { /* Not used */ }
        };

        // Add the listener to all components to ensure it captures events globally within the panel.
		final JComponent[] componentsToListen = { this, macroSelectionBox, macroList, nameText, addDelayButton, captureDelays, recordButton, editButton, deleteButton };
		for (final JComponent c : componentsToListen) {
			c.addKeyListener(keyListener);
		}
    }

    /**
     * Updates the enabled state of the 'Edit' and 'Delete' buttons
     * based on the current selection in the macro step list.
     */
    private void updateButtonStates() {
        boolean canModify = canModifyMacro();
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
		addDelayButton.setEnabled(editable && !text);
		captureDelays.setEnabled(editable && !text);
		textEditor.setEnabled(enabled && text);
		textEditor.setEditable(editable && text);
		characterDelay.setEnabled(editable && text);
		saveTextButton.setEnabled(editable && text);
		recordButton.setEnabled(editable && !text);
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
		captureMode = !captureMode;
        // Disable most components during recording.
        setComponentStates(!captureMode && canModifyMacro());
		
		if (captureMode) {
			recordButton.setText("Stop recording");
			listModel.removeAllElements(); // Clear the previous sequence.
			lastCapture = 0;
            recordedHeld.clear();
            nameText.setEnabled(false); // Prevent name changes during recording.
		} else {
            for (int code : recordedHeld) listModel.addElement("ku." + code);
            recordedHeld.clear();
			recordButton.setText("Clear and record");
            nameText.setEnabled(canModifyMacro());
			saveCurrentMacro();
		}
	}

	/**
	 * Deletes the selected steps from the macro sequence list.
	 */
	public void delete() {
        if (!canModifyMacro()) return;
        int[] indices = macroList.getSelectedIndices();
        if (indices == null || indices.length == 0) return;

        // Iterate backwards when removing items to avoid index shifting issues.
        for (int i = indices.length - 1; i >= 0; i--) {
            listModel.removeElementAt(indices[i]);
        }
		saveCurrentMacro();
    }
	
	/**
	 * Edits the value of a selected delay step in the macro sequence.
	 */
	public void edit() {
		if (!canModifyMacro()) return;
		int selectedIndex = macroList.getSelectedIndex();
		if (selectedIndex == -1) return;

		final String str = listModel.getElementAt(selectedIndex);
		if (!str.startsWith("d.")) return; // Only 'delay' steps are editable.

		try {
            int currentDelay = Integer.parseInt(str.substring(2));
            String newDelayStr = JOptionPane.showInputDialog(this, "Enter the delay in milliseconds", currentDelay);
            if (newDelayStr == null) return; // User cancelled.

            int newDelay = Integer.parseInt(newDelayStr);
            listModel.set(selectedIndex, "d." + newDelay);
			saveCurrentMacro();
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Invalid delay value: " + e.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
	}
	
	/**
	 * Adds a delay step to the macro sequence.
	 */
	public void addDelay() {
        if (!canModifyMacro()) return;
        int pos = macroList.getSelectedIndex();
        if (pos == -1) {
            pos = listModel.getSize(); // Add to the end if nothing is selected.
        } else {
            pos++; // Insert after the selected item.
        }

        try {
            String newDelayStr = JOptionPane.showInputDialog(this, "Enter the delay in milliseconds", 100);
            if (newDelayStr == null) return; // User cancelled.
            
            int newDelay = Integer.parseInt(newDelayStr);
            listModel.insertElementAt("d." + newDelay, pos);
			saveCurrentMacro();
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Invalid delay value: " + e.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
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
        if (draftMode) {
            for (java.awt.Component card : controlCards.getComponents()) if (card.isVisible())
                controlCards.setPreferredSize(card.getPreferredSize());
            revalidate();
        }
		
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
    
    /**
     * A custom cell renderer for the JList that displays macro steps.
     * It shows user-friendly text and icons for key down, key up, and delay actions.
     */
    private static class MacroStepCellRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);

            if (value instanceof String val) {
                String[] parts = val.split("\\.");
                if (parts.length == 2) {
                    String type = parts[0];
                    try {
                        int code = Integer.parseInt(parts[1]);
                        switch (type) {
                            case "d": // Delay
                                setText(String.format("%.3f seconds", code / 1000.0));
                                setIcon(DELAY_ICON);
                                break;
                            case "kd": // Key Down
                                setText(JavaToLinuxKeymapping.cKeyCodeToString(code));
                                setIcon(DOWN_ICON);
                                break;
                            case "ku": // Key Up
                                setText(JavaToLinuxKeymapping.cKeyCodeToString(code));
                                setIcon(UP_ICON);
                                break;
                            case "wv":
                                setText(code > 0 ? "Scroll up" : "Scroll down"); setIcon(null);
                                break;
                            case "wh":
                                setText(code > 0 ? "Scroll right" : "Scroll left"); setIcon(null);
                                break;
                            default: // Unknown type
                                setIcon(null);
                        }
                    } catch (NumberFormatException e) {
                        setText(val); // Fallback to raw text if parsing fails.
                        setIcon(null);
                    }
                } else {
                    setText(val);
                    setIcon(null);
                }
            }
            return this;
        }
    }
}
